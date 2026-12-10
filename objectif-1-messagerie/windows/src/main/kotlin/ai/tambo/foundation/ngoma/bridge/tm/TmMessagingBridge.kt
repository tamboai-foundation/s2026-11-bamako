package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.bridge.Conversation
import ai.tambo.foundation.ngoma.bridge.Message
import ai.tambo.foundation.ngoma.bridge.MessagingBridge
import ai.tambo.foundation.ngoma.models.ConversationEntity
import ai.tambo.foundation.ngoma.models.ConversationKind
import ai.tambo.foundation.ngoma.models.MembershipEntity
import ai.tambo.foundation.ngoma.models.MessageEntity
import ai.tambo.foundation.ngoma.models.ReactionEntity
import ai.tambo.foundation.ngoma.models.UserEntity
import ai.tambo.tmodeler.field.operation.*
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Conversations et messages, adossés à `ConversationEntity`, `MembershipEntity`, `MessageEntity` et `ReactionEntity`.
 *
 * Les listes exposées sont des copies à jour de la base : chaque écriture relit la base dans le même bloc de
 * données puis republie. Une règle non respectée (message d'un autre, conversation inconnue, texte vide...) lève
 * [BridgeException] et ne modifie rien.
 */
class TmMessagingBridge internal constructor(private val core: TmCore) : MessagingBridge {

    private val list = MutableStateFlow<List<Conversation>>(emptyList())
    override val conversations: StateFlow<List<Conversation>> = list

    @Volatile
    private var view = MessagingView.EMPTY
    private val flows = ConcurrentHashMap<Long, MutableStateFlow<List<Message>>>()

    context(TmsScope)
    internal fun refresh() {
        val next = Views.messaging(core.me, readUsers(), readConversations(), readMembers(), readMessages(), readReactions())
        view = next
        list.value = next.conversations
        for ((id, flow) in flows) flow.value = next.messages[id].orEmpty()
    }

    override fun messages(conversationId: Long): StateFlow<List<Message>> =
        flows.computeIfAbsent(conversationId) { MutableStateFlow(view.messages[it].orEmpty()) }

    override fun lastMessage(conversationId: Long): Message? = view.last[conversationId]

    override fun send(conversationId: Long, text: String, replyToId: Long?) {
        val me = core.requireMe()
        val body = text.trim()
        if (body.isEmpty()) throw BridgeException("Le message est vide.")
        inData {
            val now = core.clock.now()
            val membership = membershipOf(conversationId, me)
            if (replyToId != null) {
                val quoted = MessageEntity.tms.get(replyToId)
                if (quoted == null || quoted.conversation_._id_ != conversationId) {
                    throw BridgeException("Le message cité est introuvable.")
                }
            }
            // Écrire d'abord les enfants (message, appartenance), la conversation en dernier.
            val author = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
            val conversation = ConversationEntity.tms.get(conversationId) ?: throw BridgeException("Conversation introuvable.")
            if (conversation.kind_ == ConversationKind.DIRECT && recipientGone(conversation, me)) {
                throw BridgeException("Ce compte a été supprimé : vous ne pouvez plus lui écrire.")
            }
            MessageEntity().also {
                it.conversation_ = conversation
                it.author_ = author
                it.text_ = body
                it.createdAt_ = now
                it.replyToId_ = replyToId ?: 0L
                it.save()
            }
            membership.lastReadAt_ = now // envoyer vaut lire
            membership.hidden_ = false // écrire dans une conversation supprimée de ma liste la fait revenir
            membership.update()
            val fresh = ConversationEntity.tms.get(conversationId) ?: throw BridgeException("Conversation introuvable.")
            fresh.lastActivityAt_ = maxOf(fresh.lastActivityAt_, now)
            fresh.update()
            refresh()
        }
    }

    override fun edit(messageId: Long, text: String) {
        val me = core.requireMe()
        val body = text.trim()
        if (body.isEmpty()) throw BridgeException("Le message est vide.")
        inData {
            val message = messageOf(messageId, me)
            if (message.author_._id_ != me) throw BridgeException("Vous ne pouvez modifier que vos messages.")
            if (message.deletedAt_ > 0) throw BridgeException("Ce message a été supprimé.")
            message.text_ = body
            message.editedAt_ = core.clock.now()
            message.update()
            refresh()
        }
    }

    override fun delete(messageId: Long) {
        val me = core.requireMe()
        inData {
            val message = messageOf(messageId, me)
            if (message.author_._id_ != me) throw BridgeException("Vous ne pouvez supprimer que vos messages.")
            if (message.deletedAt_ == 0L) {
                reactionsOf(message).forEach { it.delete() }
                message.text_ = ""
                message.deletedAt_ = core.clock.now()
                message.update()
            }
            refresh()
        }
    }

    /** Réagir avec un emoji ; recommencer avec le même emoji retire la réaction. */
    override fun react(messageId: Long, emoji: String) {
        val me = core.requireMe()
        val symbol = emoji.trim()
        if (symbol.isEmpty()) throw BridgeException("L'emoji est vide.")
        inData {
            val message = messageOf(messageId, me)
            if (message.deletedAt_ > 0) throw BridgeException("Ce message a été supprimé.")
            val key = "$messageId:$me:$symbol"
            val t = ReactionEntity.tms.lambda
            val existing = ReactionEntity.tms.with(t).lazy().filter(t.pairKey eq key).build().firstOrNull()
            if (existing != null) {
                existing.delete()
            } else {
                val reactor = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
                ReactionEntity().also {
                    it.message_ = message
                    it.user_ = reactor
                    it.emoji_ = symbol
                    it.pairKey_ = key
                    it.save()
                }
            }
            refresh()
        }
    }

    override fun markRead(conversationId: Long) {
        val me = core.requireMe()
        if (view.conversations.firstOrNull { it.id == conversationId }?.unread == 0) return
        inData {
            val membership = membershipOf(conversationId, me)
            membership.lastReadAt_ = core.clock.now()
            membership.update()
            refresh()
        }
    }

    override fun setPinned(conversationId: Long, value: Boolean) = setting(conversationId) { it.pinned_ = value }
    override fun setMuted(conversationId: Long, value: Boolean) = setting(conversationId) { it.muted_ = value }
    override fun setArchived(conversationId: Long, value: Boolean) = setting(conversationId) { it.archived_ = value }

    /**
     * Conversation à partir d'un nom, comme l'écran actuel la demande : si le nom est celui d'une autre personne,
     * ouvre (ou crée) la conversation directe avec elle ; sinon crée un groupe de ce nom dont vous êtes le seul membre.
     */
    override fun createConversation(title: String): Long {
        val me = core.requireMe()
        val name = title.trim()
        if (name.isEmpty()) throw BridgeException("Le nom est obligatoire.")
        return inData {
            val person = readUsers()
                .filter { it.id != me && it.deletedAt == 0L && it.name.trim().equals(name, ignoreCase = true) }
                .minByOrNull { it.id }
            val id = if (person != null) directWith(me, person.id) else newConversation(me, ConversationKind.GROUP, name, emptyList())
            refresh()
            id
        }
    }

    /** Ouvre la conversation directe avec [userId] (la crée si besoin) et renvoie son identifiant. */
    override fun openDirect(userId: Int): Long {
        val me = core.requireMe()
        return inData {
            val id = directWith(me, userId.toLong())
            refresh()
            id
        }
    }

    /** Crée un groupe nommé [title] avec vous et [memberIds] ; renvoie son identifiant. */
    override fun createGroup(title: String, memberIds: List<Int>): Long {
        val me = core.requireMe()
        val name = title.trim()
        if (name.isEmpty()) throw BridgeException("Le nom du groupe est obligatoire.")
        return inData {
            val id = newConversation(me, ConversationKind.GROUP, name, memberIds.map { it.toLong() })
            refresh()
            id
        }
    }

    /** Renomme un groupe ; tout membre peut le faire. Une conversation directe n'a pas de nom propre. */
    override fun rename(conversationId: Long, title: String) {
        val me = core.requireMe()
        val name = title.trim()
        if (name.isEmpty()) throw BridgeException("Le nom du groupe est obligatoire.")
        inData {
            membershipOf(conversationId, me)
            val conversation = ConversationEntity.tms.get(conversationId) ?: throw BridgeException("Conversation introuvable.")
            if (conversation.kind_ != ConversationKind.GROUP) throw BridgeException("Une conversation directe ne se renomme pas.")
            conversation.title_ = name
            conversation.update()
            refresh()
        }
    }

    /**
     * Retire la conversation de MA liste et efface MON historique ; les autres membres ne voient rien changer.
     * Quand plus personne ne peut la voir (voir [Views.isAbandoned]), elle est effacée pour de bon.
     */
    override fun deleteConversation(conversationId: Long) {
        val me = core.requireMe()
        inData {
            val membership = membershipOf(conversationId, me)
            membership.hidden_ = true
            membership.clearedAt_ = core.clock.now()
            membership.update()
            purgeIfAbandoned(conversationId)
            refresh()
        }
    }

    /**
     * Après la suppression d'un compte (déjà marquée en base) : efface les conversations de cette personne que plus
     * personne ne peut voir. Appelé dans un bloc de données.
     */
    context(TmsScope)
    internal fun purgeAbandonedOf(userId: Long) {
        readMembers().filter { it.userId == userId }.map { it.convId }.distinct().forEach { purgeIfAbandoned(it) }
    }

    /** Supprime les réactions d'un utilisateur (suppression de son compte). Appelé dans un bloc de données. */
    context(TmsScope)
    internal fun purgeUser(userId: Long) {
        val person = UserEntity.tms.get(userId) ?: return
        val t = ReactionEntity.tms.lambda
        ReactionEntity.tms.with(t).lazy().filter(t.user eq person).build().forEach { it.delete() }
    }

    private fun setting(conversationId: Long, change: (MembershipEntity) -> Unit) {
        val me = core.requireMe()
        inData {
            val membership = membershipOf(conversationId, me)
            change(membership)
            membership.update()
            refresh()
        }
    }

    context(TmsScope)
    private fun membershipOf(conversationId: Long, me: Long): MembershipEntity {
        val t = MembershipEntity.tms.lambda
        return MembershipEntity.tms.with(t).lazy().filter(t.pairKey eq pairKey(conversationId, me)).build().firstOrNull()
            ?: throw BridgeException("Conversation introuvable.")
    }

    /** Le message, à condition que [me] soit membre de sa conversation. */
    context(TmsScope)
    private fun messageOf(messageId: Long, me: Long): MessageEntity {
        val message = MessageEntity.tms.get(messageId) ?: throw BridgeException("Message introuvable.")
        membershipOf(message.conversation_._id_, me)
        return message
    }

    context(TmsScope)
    private fun reactionsOf(message: MessageEntity): List<ReactionEntity> {
        val t = ReactionEntity.tms.lambda
        return ReactionEntity.tms.with(t).lazy().filter(t.message eq message).build().toList()
    }

    context(TmsScope)
    private fun directWith(me: Long, other: Long): Long {
        if (other == me) throw BridgeException("Impossible d'ouvrir une conversation avec vous-même.")
        // Une conversation existante avec un compte supprimé ne se rouvre pas non plus.
        UserEntity.tms.get(other)?.takeIf { it.deletedAt_ == 0L } ?: throw BridgeException("Utilisateur introuvable.")
        Views.directBetween(me, other, readConversations(), readMembers())?.let {
            reveal(it, me)
            return it
        }
        return newConversation(me, ConversationKind.DIRECT, "", listOf(other))
    }

    /** Vrai si l'autre personne d'une conversation directe a supprimé son compte : on ne peut plus lui écrire. */
    context(TmsScope)
    private fun recipientGone(conversation: ConversationEntity, me: Long): Boolean {
        val t = MembershipEntity.tms.lambda
        val other = MembershipEntity.tms.with(t).lazy().filter(t.conversation eq conversation).build().toList()
            .firstOrNull { it.user_._id_ != me } ?: return false
        return (UserEntity.tms.get(other.user_._id_)?.deletedAt_ ?: 1L) > 0L
    }

    /** Remet dans ma liste une conversation que j'avais supprimée (l'historique effacé le reste). */
    context(TmsScope)
    private fun reveal(conversationId: Long, me: Long) {
        val membership = membershipOf(conversationId, me)
        if (membership.hidden_) {
            membership.hidden_ = false
            membership.update()
        }
    }

    /** Efface la conversation, ses messages, leurs réactions et les appartenances si plus personne ne peut la voir. */
    context(TmsScope)
    private fun purgeIfAbandoned(conversationId: Long) {
        val members = readMembers().filter { it.convId == conversationId }
        val msgs = readMessages().filter { it.convId == conversationId }
        val gone = readUsers().filter { it.deletedAt > 0 }.map { it.id }.toSet()
        if (!Views.isAbandoned(members, msgs, gone)) return
        val conversation = ConversationEntity.tms.get(conversationId) ?: return

        val messageTable = MessageEntity.tms.lambda
        MessageEntity.tms.with(messageTable).lazy().filter(messageTable.conversation eq conversation).build().toList()
            .forEach { message ->
                reactionsOf(message).forEach { it.delete() }
                message.delete()
            }
        val memberTable = MembershipEntity.tms.lambda
        MembershipEntity.tms.with(memberTable).lazy().filter(memberTable.conversation eq conversation).build().toList()
            .forEach { it.delete() }
        conversation.delete()
    }

    /** Crée la conversation et l'appartenance de chacun ; tout est vérifié avant la première écriture. */
    context(TmsScope)
    private fun newConversation(me: Long, kind: ConversationKind, title: String, others: List<Long>): Long {
        val owner = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
        val members = (listOf(me) + others).distinct().map { id ->
            UserEntity.tms.get(id)?.takeIf { it.deletedAt_ == 0L } ?: throw BridgeException("Utilisateur introuvable.")
        }
        val now = core.clock.now()
        val conversation = ConversationEntity().also {
            it.kind_ = kind
            it.title_ = title
            it.createdBy_ = owner
            it.createdAt_ = now
            it.lastActivityAt_ = now
            it.save()
        }
        for (member in members) {
            MembershipEntity().also {
                it.user_ = member
                it.conversation_ = conversation
                it.pairKey_ = pairKey(conversation._id_, member._id_)
                it.joinedAt_ = now
                it.lastReadAt_ = now
                it.save()
            }
        }
        return conversation._id_
    }

    private fun pairKey(conversationId: Long, userId: Long) = "$conversationId:$userId"
}
