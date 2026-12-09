package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.User
import ai.tambo.foundation.ngoma.bridge.tm.BridgeException
import ai.tambo.foundation.ngoma.bridge.tm.TmBridges
import ai.tambo.foundation.ngoma.support.NGomaTest
import ai.tambo.foundation.ngoma.support.PWD
import ai.tambo.foundation.ngoma.support.sync
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MessagingBridgeTest : NGomaTest() {

    /** Trois comptes sur la même base ; la session ouverte à la fin est celle de Moussa. */
    private class Trio(val app: TmBridges, val awa: User, val kofi: User, val moussa: User) {
        fun loginAs(user: User) {
            sync { app.account.logout() }
            sync { app.account.login(mail(user), PWD) }
        }
        private fun mail(user: User) = when (user) { awa -> "awa@mail.com"; kofi -> "kofi@mail.com"; else -> "moussa@mail.com" }
    }

    private fun trio(): Trio {
        val app = bridges()
        val awa = sync { app.account.register("Awa Traoré", "awa@mail.com", PWD) }
        sync { app.account.logout() }
        val kofi = sync { app.account.register("Kofi Mensah", "kofi@mail.com", PWD) }
        sync { app.account.logout() }
        val moussa = sync { app.account.register("Moussa Keita", "moussa@mail.com", PWD) }
        return Trio(app, awa, kofi, moussa)
    }

    @Test
    fun `ecrire a une personne ouvre une conversation directe, la meme a chaque fois`() {
        val t = trio()
        val id = t.app.messaging.createConversation("Awa Traoré")
        assertEquals(listOf("Awa Traoré"), t.app.messaging.conversations.value.map { it.title })
        assertEquals(id, t.app.messaging.createConversation("  awa traoré "))
        assertEquals(id, t.app.messaging.openDirect(t.awa.id))
        assertEquals(1, t.app.messaging.conversations.value.size)

        t.loginAs(t.awa)
        assertEquals(listOf("Moussa Keita"), t.app.messaging.conversations.value.map { it.title })
        assertEquals(id, t.app.messaging.conversations.value.single().id)
    }

    @Test
    fun `un nom inconnu cree un groupe de ce nom`() {
        val t = trio()
        val id = t.app.messaging.createConversation("Équipe NGoma")
        assertEquals("Équipe NGoma", t.app.messaging.conversations.value.single { it.id == id }.title)
        assertFalse(id == t.app.messaging.createConversation("Équipe NGoma"))   // deux groupes distincts
        assertFailsWith<BridgeException> { t.app.messaging.createConversation("   ") }
    }

    @Test
    fun `on ne peut pas ouvrir une conversation avec soi-meme ni avec un inconnu`() {
        val t = trio()
        assertFailsWith<BridgeException> { t.app.messaging.openDirect(t.moussa.id) }
        assertFailsWith<BridgeException> { t.app.messaging.openDirect(9_999) }
        assertEquals(0, t.app.messaging.conversations.value.size)
    }

    @Test
    fun `envoyer, repondre, modifier, supprimer`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        val feed = t.app.messaging.messages(conv)
        assertEquals(emptyList(), feed.value)
        assertNull(t.app.messaging.lastMessage(conv))

        t.app.messaging.send(conv, "  Salut Awa  ")
        val first = feed.value.single()
        assertEquals("Salut Awa", first.text)
        assertEquals(t.moussa.id, first.authorId)
        assertEquals(first, t.app.messaging.lastMessage(conv))

        t.app.messaging.send(conv, "Tu as vu le projet ?", replyToId = first.id)
        assertEquals(listOf("Salut Awa", "Tu as vu le projet ?"), feed.value.map { it.text })
        assertEquals(first.id, feed.value[1].replyToId)

        t.app.messaging.edit(first.id, "Salut Awa !")
        assertEquals("Salut Awa !", feed.value[0].text)
        assertTrue(feed.value[0].edited)

        t.app.messaging.delete(first.id)
        assertTrue(feed.value[0].deleted)
        assertEquals("", feed.value[0].text)
        assertEquals("Tu as vu le projet ?", t.app.messaging.lastMessage(conv)?.text)
    }

    @Test
    fun `les regles d'ecriture sont appliquees`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(conv, "Bonjour")
        val mine = t.app.messaging.messages(conv).value.single()

        assertFailsWith<BridgeException> { t.app.messaging.send(conv, "   ") }
        assertFailsWith<BridgeException> { t.app.messaging.send(conv + 100, "Bonjour") }
        assertFailsWith<BridgeException> { t.app.messaging.send(conv, "Citation", replyToId = 99_999) }
        assertFailsWith<BridgeException> { t.app.messaging.edit(mine.id, "") }

        t.app.messaging.delete(mine.id)
        assertFailsWith<BridgeException> { t.app.messaging.edit(mine.id, "Trop tard") }
        assertFailsWith<BridgeException> { t.app.messaging.react(mine.id, "👍") }
        t.app.messaging.delete(mine.id)   // supprimer deux fois ne casse rien

        // Seul l'auteur modifie ou supprime.
        t.app.messaging.send(conv, "Deuxième")
        val second = t.app.messaging.messages(conv).value.last()
        t.loginAs(t.awa)
        assertFailsWith<BridgeException> { t.app.messaging.edit(second.id, "Piraté") }
        assertFailsWith<BridgeException> { t.app.messaging.delete(second.id) }
        assertEquals("Deuxième", t.app.messaging.messages(conv).value.last().text)
    }

    @Test
    fun `une citation doit venir de la meme conversation`() {
        val t = trio()
        val withAwa = t.app.messaging.openDirect(t.awa.id)
        val withKofi = t.app.messaging.openDirect(t.kofi.id)
        t.app.messaging.send(withAwa, "Pour Awa")
        val quoted = t.app.messaging.messages(withAwa).value.single()
        assertFailsWith<BridgeException> { t.app.messaging.send(withKofi, "Citation", replyToId = quoted.id) }
        assertEquals(emptyList(), t.app.messaging.messages(withKofi).value)
    }

    @Test
    fun `les messages non lus se comptent par personne`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(conv, "Un")
        t.app.messaging.send(conv, "Deux")
        assertEquals(0, t.app.messaging.conversations.value.single().unread)   // ses propres messages ne comptent pas

        t.loginAs(t.awa)
        assertEquals(2, t.app.messaging.conversations.value.single().unread)
        t.app.messaging.markRead(conv)
        assertEquals(0, t.app.messaging.conversations.value.single().unread)
        t.app.messaging.send(conv, "Réponse d'Awa")   // envoyer vaut lire
        assertEquals(0, t.app.messaging.conversations.value.single().unread)

        t.loginAs(t.moussa)
        assertEquals(1, t.app.messaging.conversations.value.single().unread)
        val awaMessage = t.app.messaging.messages(conv).value.last()
        t.loginAs(t.awa)
        t.app.messaging.delete(awaMessage.id)   // un message supprimé n'est plus « non lu »
        t.loginAs(t.moussa)
        assertEquals(0, t.app.messaging.conversations.value.single().unread)
    }

    @Test
    fun `reagir bascule la reaction et se compte par emoji`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(conv, "Bravo")
        val id = t.app.messaging.messages(conv).value.single().id

        t.app.messaging.react(id, "👍")
        assertEquals(mapOf("👍" to 1), t.app.messaging.messages(conv).value.single().reactions)
        t.app.messaging.react(id, "👍")   // même emoji : la réaction est retirée
        assertEquals(emptyMap(), t.app.messaging.messages(conv).value.single().reactions)

        t.app.messaging.react(id, "👍")
        t.loginAs(t.awa)
        t.app.messaging.react(id, "👍")
        t.app.messaging.react(id, "❤️")
        assertEquals(mapOf("👍" to 2, "❤️" to 1), t.app.messaging.messages(conv).value.single().reactions)
        assertFailsWith<BridgeException> { t.app.messaging.react(id, " ") }
    }

    @Test
    fun `supprimer un message retire ses reactions`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(conv, "À supprimer")
        val id = t.app.messaging.messages(conv).value.single().id
        t.app.messaging.react(id, "😂")
        t.app.messaging.delete(id)
        assertEquals(emptyMap(), t.app.messaging.messages(conv).value.single().reactions)
    }

    @Test
    fun `epingler, sourdine et archivage sont propres a chaque personne`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.setPinned(conv, true)
        t.app.messaging.setMuted(conv, true)
        t.app.messaging.setArchived(conv, true)
        val mine = t.app.messaging.conversations.value.single()
        assertTrue(mine.pinned && mine.muted && mine.archived)

        t.loginAs(t.awa)
        val hers = t.app.messaging.conversations.value.single()
        assertFalse(hers.pinned || hers.muted || hers.archived)

        t.loginAs(t.moussa)
        t.app.messaging.setPinned(conv, false)
        assertFalse(t.app.messaging.conversations.value.single().pinned)
        assertTrue(t.app.messaging.conversations.value.single().muted)
    }

    @Test
    fun `les conversations sont triees de la plus recente a la plus ancienne`() {
        val t = trio()
        val withAwa = t.app.messaging.openDirect(t.awa.id)
        val withKofi = t.app.messaging.openDirect(t.kofi.id)
        assertEquals(listOf(withKofi, withAwa), t.app.messaging.conversations.value.map { it.id })
        t.app.messaging.send(withAwa, "Salut")
        assertEquals(listOf(withAwa, withKofi), t.app.messaging.conversations.value.map { it.id })
    }

    @Test
    fun `un groupe reunit plusieurs membres et reste prive aux autres`() {
        val t = trio()
        val group = t.app.messaging.createGroup("Projet NGoma", listOf(t.awa.id, t.kofi.id))
        t.app.messaging.send(group, "Bienvenue")
        assertEquals("Projet NGoma", t.app.messaging.conversations.value.single().title)

        t.loginAs(t.kofi)
        assertEquals("Projet NGoma", t.app.messaging.conversations.value.single().title)
        assertEquals(1, t.app.messaging.conversations.value.single().unread)
        t.app.messaging.send(group, "Merci !")

        // Un groupe sans Awa : elle ne le voit pas et ne peut pas y écrire.
        val privateGroup = t.app.messaging.createGroup("Entre nous", emptyList())
        t.loginAs(t.awa)
        assertEquals(listOf("Projet NGoma"), t.app.messaging.conversations.value.map { it.title })
        assertEquals(emptyList(), t.app.messaging.messages(privateGroup).value)
        assertFailsWith<BridgeException> { t.app.messaging.send(privateGroup, "Je peux ?") }
        assertFailsWith<BridgeException> { t.app.messaging.setPinned(privateGroup, true) }
        assertFailsWith<BridgeException> { t.app.messaging.createGroup("Fantôme", listOf(9_999)) }
        assertEquals(1, t.app.messaging.conversations.value.size)
    }

    @Test
    fun `la liste de messages observee se met a jour toute seule`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        val feed = t.app.messaging.messages(conv)
        assertTrue(feed === t.app.messaging.messages(conv))   // même flux à chaque appel
        t.app.messaging.send(conv, "A")
        t.app.messaging.send(conv, "B")
        assertEquals(listOf("A", "B"), feed.value.map { it.text })
    }

    @Test
    fun `les conversations survivent a un redemarrage`() {
        val t = trio()
        val conv = t.app.messaging.openDirect(t.awa.id)
        t.app.messaging.send(conv, "Persistant")
        t.app.messaging.react(t.app.messaging.messages(conv).value.single().id, "❤️")
        t.app.messaging.setPinned(conv, true)

        val restarted = bridges()
        sync { restarted.account.restoreSession() }
        val list = restarted.messaging.conversations.value.single()
        assertEquals("Awa Traoré", list.title)
        assertTrue(list.pinned)
        val message = restarted.messaging.messages(conv).value.single()
        assertEquals("Persistant", message.text)
        assertEquals(mapOf("❤️" to 1), message.reactions)
    }

    @Test
    fun `changer de nom met a jour le titre des conversations directes`() {
        val t = trio()
        t.app.messaging.openDirect(t.awa.id)
        t.loginAs(t.awa)
        t.app.account.updateProfile("Awa Diallo", "")
        t.loginAs(t.moussa)
        assertEquals(listOf("Awa Diallo"), t.app.messaging.conversations.value.map { it.title })
    }

    @Test
    fun `sans utilisateur connecte rien n'est expose ni modifiable`() {
        val t = trio()
        t.app.messaging.openDirect(t.awa.id)
        sync { t.app.account.logout() }
        assertEquals(emptyList(), t.app.messaging.conversations.value)
        assertFailsWith<ai.tambo.foundation.ngoma.bridge.tm.AccountException> { t.app.messaging.send(1, "X") }
    }
}
