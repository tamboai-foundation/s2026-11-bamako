package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.bridge.Conversation
import ai.tambo.foundation.ngoma.bridge.Message
import ai.tambo.foundation.ngoma.bridge.Post
import ai.tambo.foundation.ngoma.bridge.PostComment
import ai.tambo.foundation.ngoma.bridge.User
import ai.tambo.foundation.ngoma.models.ConversationKind

/** Ce que le pont de messagerie expose pour l'utilisateur connecté. */
internal class MessagingView(
    val conversations: List<Conversation>,
    val messages: Map<Long, List<Message>>,
    /** Dernier message non supprimé de chaque conversation (absent : aucun message). */
    val last: Map<Long, Message>,
) {
    companion object {
        val EMPTY = MessagingView(emptyList(), emptyMap(), emptyMap())
    }
}

/** Ce que le pont des publications expose. */
internal class FeedView(val posts: List<Post>, val comments: Map<Long, List<PostComment>>) {
    companion object {
        val EMPTY = FeedView(emptyList(), emptyMap())
    }
}

/**
 * Transformations pures : des lignes lues en base vers les objets des interfaces `AccountBridge`, `MessagingBridge`
 * et `VideoBridge`. Aucune dépendance à TModeler, donc testables sans base.
 */
internal object Views {
    const val DELETED_USER = "Utilisateur supprimé"
    private const val DEFAULT_GROUP = "Groupe"

    fun displayName(user: UserRow?): String =
        if (user == null || user.deletedAt > 0 || user.name.isBlank()) DELETED_USER else user.name

    fun user(row: UserRow) = User(row.id.toInt(), row.name, row.bio, row.createdAt)

    /** Utilisateurs actifs, par ordre alphabétique ; personne si personne n'est connecté. */
    fun users(me: Long, rows: List<UserRow>): List<User> =
        if (me <= 0) emptyList()
        else rows.filter { it.deletedAt == 0L }
            .sortedWith(compareBy<UserRow>({ it.name.lowercase() }, { it.id }))
            .map(::user)

    fun messaging(
        me: Long,
        users: List<UserRow>,
        convs: List<ConvRow>,
        members: List<MemberRow>,
        msgs: List<MsgRow>,
        reacts: List<ReactRow>,
    ): MessagingView {
        if (me <= 0) return MessagingView.EMPTY
        val usersById = users.associateBy { it.id }
        val convsById = convs.associateBy { it.id }
        val membersByConv = members.groupBy { it.convId }
        val msgsByConv = msgs.groupBy { it.convId }
        val reactsByMsg = reacts.groupBy { it.messageId }

        val mine = members.filter { it.userId == me && it.convId in convsById }
        val messages = HashMap<Long, List<Message>>()
        val last = HashMap<Long, Message>()
        val rows = ArrayList<Pair<ConvRow, Conversation>>()

        for (membership in mine) {
            val conv = convsById.getValue(membership.convId)
            // Ce que cette personne a effacé (`clearedAt`) ne lui est plus montré.
            val raw = msgsByConv[conv.id].orEmpty()
                .filter { it.createdAt > membership.clearedAt }
                .sortedWith(compareBy<MsgRow>({ it.createdAt }, { it.id }))
            // Conversation supprimée de sa liste : elle ne revient que si un message plus récent arrive.
            if (membership.hidden && raw.isEmpty()) continue
            val list = raw.map { m ->
                val counts = reactsByMsg[m.id].orEmpty().sortedBy { it.id }.groupingBy { it.emoji }.eachCount()
                Message(
                    id = m.id,
                    conversationId = m.convId,
                    authorId = m.authorId.toInt(),
                    text = if (m.deletedAt > 0) "" else m.text,
                    time = m.createdAt,
                    replyToId = m.replyToId.takeIf { it > 0 },
                    edited = m.editedAt > 0,
                    deleted = m.deletedAt > 0,
                    reactions = if (m.deletedAt > 0) emptyMap() else counts,
                )
            }
            messages[conv.id] = list
            list.lastOrNull { !it.deleted }?.let { last[conv.id] = it }

            val unread = raw.count { it.authorId != me && it.deletedAt == 0L && it.createdAt > membership.lastReadAt }
            val title = when (conv.kind) {
                ConversationKind.GROUP -> conv.title.ifBlank { DEFAULT_GROUP }
                ConversationKind.DIRECT -> {
                    val other = membersByConv[conv.id].orEmpty().firstOrNull { it.userId != me }
                    other?.let { displayName(usersById[it.userId]) } ?: displayName(usersById[me])
                }
            }
            rows += conv to Conversation(
                conv.id, title, unread, membership.pinned, membership.muted, membership.archived,
                group = conv.kind == ConversationKind.GROUP,
            )
        }
        val conversations = rows
            .sortedWith(compareByDescending<Pair<ConvRow, Conversation>> { it.first.lastActivityAt }.thenByDescending { it.first.id })
            .map { it.second }
        return MessagingView(conversations, messages, last)
    }

    /**
     * Vrai quand plus personne ne peut voir la moindre ligne de la conversation : tous ses membres (hors comptes
     * supprimés, [goneUsers]) l'ont retirée de leur liste, et aucun message n'est postérieur à la plus ancienne de
     * ces suppressions. On peut alors l'effacer pour de bon. Si tous les comptes sont supprimés, elle l'est aussi.
     */
    fun isAbandoned(members: List<MemberRow>, msgs: List<MsgRow>, goneUsers: Set<Long> = emptySet()): Boolean {
        if (members.isEmpty()) return false
        val active = members.filter { it.userId !in goneUsers }
        if (active.isEmpty()) return true // tous les comptes concernés sont supprimés
        if (!active.all { it.hidden }) return false
        val cutoff = active.minOf { it.clearedAt }
        return msgs.all { it.createdAt <= cutoff }
    }

    /** Identifiant de la conversation DIRECT qui réunit exactement [a] et [b], s'il en existe une. */
    fun directBetween(a: Long, b: Long, convs: List<ConvRow>, members: List<MemberRow>): Long? {
        val wanted = setOf(a, b)
        val byConv = members.groupBy { it.convId }
        return convs.filter { it.kind == ConversationKind.DIRECT }
            .firstOrNull { c -> byConv[c.id].orEmpty().map { it.userId }.toSet() == wanted }
            ?.id
    }

    fun feed(
        me: Long,
        posts: List<PostRow>,
        postLikes: List<PostLikeRow>,
        comments: List<CommentRow>,
        commentLikes: List<CommentLikeRow>,
    ): FeedView {
        if (me <= 0) return FeedView.EMPTY
        val likesByPost = postLikes.groupBy({ it.postId }, { it.userId.toInt() })
        val likesByComment = commentLikes.groupBy({ it.commentId }, { it.userId.toInt() })
        val orderedPosts = posts
            .sortedWith(compareByDescending<PostRow> { it.createdAt }.thenByDescending { it.id })
            .map {
                Post(
                    id = it.id, authorId = it.authorId.toInt(), caption = it.caption, mediaPath = it.mediaPath,
                    time = it.createdAt, edited = it.editedAt > 0, likes = likesByPost[it.id].orEmpty().toSet(),
                )
            }
        val byPost = comments
            .sortedWith(compareBy<CommentRow>({ it.createdAt }, { it.id }))
            .map {
                PostComment(
                    id = it.id, postId = it.postId, authorId = it.authorId.toInt(),
                    text = if (it.deletedAt > 0) "" else it.text, time = it.createdAt,
                    parentId = it.parentId.takeIf { p -> p > 0 }, edited = it.editedAt > 0, deleted = it.deletedAt > 0,
                    likes = if (it.deletedAt > 0) emptySet() else likesByComment[it.id].orEmpty().toSet(),
                )
            }
            .groupBy { it.postId }
        return FeedView(orderedPosts, byPost)
    }
}
