package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.User
import ai.tambo.foundation.ngoma.bridge.tm.BridgeException
import ai.tambo.foundation.ngoma.bridge.tm.TmBridges
import ai.tambo.foundation.ngoma.bridge.tm.inData
import ai.tambo.foundation.ngoma.models.ConversationEntity
import ai.tambo.foundation.ngoma.models.MembershipEntity
import ai.tambo.foundation.ngoma.models.MessageEntity
import ai.tambo.foundation.ngoma.support.NGomaTest
import ai.tambo.foundation.ngoma.support.PWD
import ai.tambo.foundation.ngoma.support.sync
import ai.tambo.tmodeler.ms.ext.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * « Qui peut quoi » : les règles métier des trois modules, vérifiées sur les ponts (c'est là qu'elles s'appliquent,
 * les écrans ne font que masquer les boutons). Chaque test change de compte comme le ferait l'application :
 * déconnexion puis connexion.
 */
class BusinessRulesTest : NGomaTest() {

    /** Trois comptes sur la même base. La session ouverte à la fin de la préparation est celle de Kofi. */
    private class Trio(val app: TmBridges, val awa: User, val kofi: User, val moussa: User) {
        fun loginAs(user: User) {
            sync { app.account.logout() }
            sync { app.account.login(mail(user), PWD) }
        }

        private fun mail(user: User) = when (user) {
            awa -> "awa@mail.com"
            kofi -> "kofi@mail.com"
            else -> "moussa@mail.com"
        }
    }

    private fun trio(): Trio {
        val app = bridges()
        val awa = sync { app.account.register("Awa Traoré", "awa@mail.com", PWD) }
        sync { app.account.logout() }
        val moussa = sync { app.account.register("Moussa Keita", "moussa@mail.com", PWD) }
        sync { app.account.logout() }
        val kofi = sync { app.account.register("Kofi Mensah", "kofi@mail.com", PWD) }
        return Trio(app, awa, kofi, moussa)
    }

    private fun rowCounts(): Triple<Int, Int, Int> = inData {
        Triple(ConversationEntity.tms.size(), MembershipEntity.tms.size(), MessageEntity.tms.size())
    }

    // ---------------------------------------------------------------- Messagerie

    @Test
    fun `un etranger a la conversation ne la voit pas et ne peut rien y faire`() {
        val t = trio()
        val chat = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(chat, "Salut Awa")
        val message = t.app.messaging.messages(chat).value.single()
        val team = t.app.messaging.createGroup("Équipe", listOf(t.awa.id))

        t.loginAs(t.moussa)
        val m = t.app.messaging
        assertTrue(m.conversations.value.isEmpty())
        assertTrue(m.messages(chat).value.isEmpty())
        assertNull(m.lastMessage(chat))

        val attempts: Map<String, () -> Unit> = mapOf(
            "envoyer" to { m.send(chat, "intrus") },
            "répondre" to { m.send(chat, "intrus", replyToId = message.id) },
            "modifier" to { m.edit(message.id, "piraté") },
            "supprimer un message" to { m.delete(message.id) },
            "réagir" to { m.react(message.id, "👍") },
            "marquer comme lu" to { m.markRead(chat) },
            "épingler" to { m.setPinned(chat, true) },
            "mettre en sourdine" to { m.setMuted(chat, true) },
            "archiver" to { m.setArchived(chat, true) },
            "renommer le groupe" to { m.rename(team, "Piraté") },
            "supprimer la conversation" to { m.deleteConversation(chat) },
        )
        attempts.forEach { (name, call) -> assertFailsWith<BridgeException>("« $name » doit être refusé à un étranger") { call() } }

        // Rien n'a changé pour les membres.
        t.loginAs(t.kofi)
        val conversation = m.conversations.value.first { it.id == chat }
        assertEquals("Salut Awa", m.messages(chat).value.single().text)
        assertFalse(m.messages(chat).value.single().edited)
        assertFalse(conversation.pinned || conversation.muted || conversation.archived)
        assertEquals("Équipe", m.conversations.value.first { it.id == team }.title)
    }

    @Test
    fun `un membre reagit au message d'un autre mais ne le modifie ni ne le supprime`() {
        val t = trio()
        val chat = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(chat, "Bonjour Awa")
        val message = t.app.messaging.messages(chat).value.single()

        t.loginAs(t.awa)
        val m = t.app.messaging
        m.react(message.id, "👍")
        assertEquals(mapOf("👍" to 1), m.messages(chat).value.single().reactions)
        assertFailsWith<BridgeException> { m.edit(message.id, "Piraté") }
        assertFailsWith<BridgeException> { m.delete(message.id) }
        assertEquals("Bonjour Awa", m.messages(chat).value.single().text)
        assertFalse(m.messages(chat).value.single().deleted)
    }

    @Test
    fun `tout membre d'un groupe le renomme, personne d'autre`() {
        val t = trio()
        val group = t.app.messaging.createGroup("Projet", listOf(t.awa.id))
        t.loginAs(t.awa)
        t.app.messaging.rename(group, "Projet NGoma")
        assertEquals("Projet NGoma", t.app.messaging.conversations.value.single().title)
        t.loginAs(t.moussa)
        assertFailsWith<BridgeException> { t.app.messaging.rename(group, "Autre") }
        t.loginAs(t.kofi)
        assertEquals("Projet NGoma", t.app.messaging.conversations.value.single().title)
    }

    @Test
    fun `creer un groupe avec une personne inconnue ou supprimee ne laisse rien derriere`() {
        val t = trio()
        val before = rowCounts()
        assertFailsWith<BridgeException> { t.app.messaging.createGroup("Fantômes", listOf(t.awa.id, 999_999)) }
        assertFailsWith<BridgeException> { t.app.messaging.createGroup("   ", listOf(t.awa.id)) }
        assertEquals(before, rowCounts())
        assertTrue(t.app.messaging.conversations.value.isEmpty())

        t.loginAs(t.awa)
        sync { t.app.account.deleteAccount() }
        t.loginAs(t.kofi)
        assertFailsWith<BridgeException> { t.app.messaging.createGroup("Avec une disparue", listOf(t.awa.id, t.moussa.id)) }
        assertEquals(before, rowCounts())
    }

    // ---------------------------------------------------------------- Vidéos

    @Test
    fun `seul l'auteur modifie ou supprime sa publication, tous peuvent l'aimer et la commenter`() {
        val t = trio()
        val post = t.app.video.publish("Ma première vidéo", null)

        t.loginAs(t.awa)
        val v = t.app.video
        assertFailsWith<BridgeException> { v.editPost(post.id, "Piraté") }
        assertFailsWith<BridgeException> { v.removePost(post.id) }
        assertEquals("Ma première vidéo", v.posts.value.single().caption)
        assertFalse(v.posts.value.single().edited)

        v.toggleLike(post.id)
        v.addComment(post.id, "Bravo !")
        assertEquals(setOf(t.awa.id), v.posts.value.single().likes)
        assertEquals(listOf("Bravo !"), v.comments(post.id).value.map { it.text })

        t.loginAs(t.kofi)
        v.editPost(post.id, "Ma première vidéo (modifiée)")
        assertTrue(v.posts.value.single().edited)
        v.removePost(post.id)
        assertTrue(v.posts.value.isEmpty())
    }

    @Test
    fun `seul l'auteur modifie ou supprime son commentaire, meme l'auteur de la publication`() {
        val t = trio()
        val post = t.app.video.publish("Ma vidéo", null)
        t.loginAs(t.awa)
        t.app.video.addComment(post.id, "Super !")
        val comment = t.app.video.comments(post.id).value.single()

        t.loginAs(t.kofi)   // l'auteur de la publication ne modère pas les commentaires des autres
        val v = t.app.video
        assertFailsWith<BridgeException> { v.editComment(comment.id, "Piraté") }
        assertFailsWith<BridgeException> { v.removeComment(comment.id) }
        v.toggleCommentLike(comment.id)   // mais il peut l'aimer
        val shown = v.comments(post.id).value.single()
        assertEquals("Super !", shown.text)
        assertEquals(setOf(t.kofi.id), shown.likes)
        assertFalse(shown.deleted || shown.edited)

        t.loginAs(t.awa)
        v.editComment(comment.id, "Vraiment super !")
        v.removeComment(comment.id)
        assertTrue(v.comments(post.id).value.single().deleted)
        assertFailsWith<BridgeException> { v.toggleCommentLike(comment.id) }
    }

    // ---------------------------------------------------------------- Comptes supprimés

    @Test
    fun `on ne peut plus ecrire a un compte supprime ni rouvrir une conversation avec lui`() {
        val t = trio()
        val chat = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(chat, "Avant la suppression")
        t.loginAs(t.awa)
        sync { t.app.account.deleteAccount() }

        t.loginAs(t.kofi)
        val m = t.app.messaging
        assertEquals("Utilisateur supprimé", m.conversations.value.single().title)
        val error = assertFailsWith<BridgeException> { m.send(chat, "Tu es là ?") }
        assertEquals("Ce compte a été supprimé : vous ne pouvez plus lui écrire.", error.message)
        assertFailsWith<BridgeException> { m.openDirect(t.awa.id) }
        assertEquals(listOf("Avant la suppression"), m.messages(chat).value.map { it.text })

        // Ses propres messages restent modifiables et supprimables.
        val mine = m.messages(chat).value.single()
        m.edit(mine.id, "Avant la suppression (corrigé)")
        assertEquals("Avant la suppression (corrigé)", m.messages(chat).value.single().text)
        m.delete(mine.id)
        assertTrue(m.messages(chat).value.single().deleted)
    }

    @Test
    fun `supprimer son compte efface les conversations que plus personne ne peut voir`() {
        val t = trio()
        val chat = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(chat, "Salut")
        val alone = t.app.messaging.createConversation("Mes notes")   // groupe dont Kofi est le seul membre
        t.app.messaging.send(alone, "Pense-bête")
        t.app.messaging.deleteConversation(chat)     // Kofi retire la conversation de sa liste
        assertEquals(2, inData { ConversationEntity.tms.size() })

        t.loginAs(t.awa)
        sync { t.app.account.deleteAccount() }       // plus personne ne voit « chat »
        assertEquals(1, inData { ConversationEntity.tms.size() })

        t.loginAs(t.kofi)
        assertEquals(listOf(alone), t.app.messaging.conversations.value.map { it.id })
        sync { t.app.account.deleteAccount() }       // « Mes notes » n'a plus aucun compte actif
        assertEquals(Triple(0, 0, 0), rowCounts())
    }

    @Test
    fun `supprimer son compte garde la conversation de ceux qui la voient encore`() {
        val t = trio()
        val chat = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(chat, "Salut")
        t.loginAs(t.awa)
        sync { t.app.account.deleteAccount() }
        assertEquals(1, inData { ConversationEntity.tms.size() })
        t.loginAs(t.kofi)
        assertEquals(listOf("Salut"), t.app.messaging.messages(chat).value.map { it.text })
    }
}
