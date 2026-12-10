package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.TestEnv
import ai.tambo.foundation.ngoma.bridge.User
import ai.tambo.foundation.ngoma.models.ConversationEntity
import ai.tambo.foundation.ngoma.models.MembershipEntity
import ai.tambo.foundation.ngoma.models.MessageEntity
import ai.tambo.tmodeler.ms.ext.*
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Messagerie : créer (direct, groupe), lire, renommer, supprimer une conversation — sans interface. */
class ConversationCrudTest {

    /** Deux comptes sur le même poste ; la session est celle de Kofi à la fin de la préparation. */
    private class Duo {
        val bridges = TestEnv.bridges()
        private val awaLogin = TestEnv.login("awa")
        private val kofiLogin = TestEnv.login("kofi")
        val awa: User
        val kofi: User

        init {
            awa = runBlocking { bridges.account.register("Awa Traoré", awaLogin, "secret123") }
            runBlocking { bridges.account.logout() }
            kofi = runBlocking { bridges.account.register("Kofi Mensah", kofiLogin, "secret123") }
        }

        val messaging get() = bridges.messaging
        fun asAwa() { runBlocking { bridges.account.logout(); bridges.account.login(awaLogin, "secret123") } }
        fun asKofi() { runBlocking { bridges.account.logout(); bridges.account.login(kofiLogin, "secret123") } }
        fun titles() = messaging.conversations.value.map { it.title }
    }

    @Test
    fun `openDirect crée la conversation une fois puis la retrouve`() {
        val d = Duo()
        val first = d.messaging.openDirect(d.awa.id)
        val again = d.messaging.openDirect(d.awa.id)
        assertEquals(first, again)
        val list = d.messaging.conversations.value
        assertEquals(1, list.size)
        assertEquals("Awa Traoré", list.single().title)
        assertFalse(list.single().group)
        d.asAwa()
        assertEquals(listOf("Kofi Mensah"), d.titles())
    }

    @Test
    fun `openDirect avec soi-même ou un inconnu est refusé`() {
        val d = Duo()
        assertFailsWith<BridgeException> { d.messaging.openDirect(d.kofi.id) }
        assertFailsWith<BridgeException> { d.messaging.openDirect(999_999) }
        assertTrue(d.messaging.conversations.value.isEmpty())
    }

    @Test
    fun `createGroup crée un groupe visible de ses membres et rename le renomme`() {
        val d = Duo()
        val id = d.messaging.createGroup("Équipe", listOf(d.awa.id))
        val group = d.messaging.conversations.value.single { it.id == id }
        assertTrue(group.group)
        assertEquals("Équipe", group.title)

        d.messaging.rename(id, "  Équipe NGoma ")
        assertEquals("Équipe NGoma", d.messaging.conversations.value.single { it.id == id }.title)
        d.asAwa()
        assertEquals(listOf("Équipe NGoma"), d.titles())
    }

    @Test
    fun `rename refuse une conversation directe, un nom vide et une conversation inconnue`() {
        val d = Duo()
        val direct = d.messaging.openDirect(d.awa.id)
        assertFailsWith<BridgeException> { d.messaging.rename(direct, "Autre") }
        val group = d.messaging.createGroup("Équipe", listOf(d.awa.id))
        assertFailsWith<BridgeException> { d.messaging.rename(group, "   ") }
        assertFailsWith<BridgeException> { d.messaging.rename(999_999, "Nom") }
        assertEquals("Équipe", d.messaging.conversations.value.single { it.id == group }.title)
    }

    @Test
    fun `supprimer une conversation la retire de ma liste seulement`() {
        val d = Duo()
        val id = d.messaging.openDirect(d.awa.id)
        d.messaging.send(id, "Salut Awa")

        d.messaging.deleteConversation(id)
        assertTrue(d.messaging.conversations.value.isEmpty())
        assertTrue(d.messaging.messages(id).value.isEmpty())

        d.asAwa()
        val awaView = d.messaging.conversations.value.single()
        assertEquals("Kofi Mensah", awaView.title)
        assertEquals(listOf("Salut Awa"), d.messaging.messages(awaView.id).value.map { it.text })
    }

    @Test
    fun `un nouveau message fait revenir la conversation sans l'ancien historique`() {
        val d = Duo()
        val id = d.messaging.openDirect(d.awa.id)
        d.messaging.send(id, "ancien")
        d.messaging.deleteConversation(id)

        d.asAwa()
        d.messaging.send(id, "nouveau")

        d.asKofi()
        val back = d.messaging.conversations.value.single()
        assertEquals(id, back.id)
        assertEquals(1, back.unread)
        assertEquals(listOf("nouveau"), d.messaging.messages(id).value.map { it.text })
    }

    @Test
    fun `openDirect remet dans la liste une conversation supprimée, sans son ancien historique`() {
        val d = Duo()
        val id = d.messaging.openDirect(d.awa.id)
        d.messaging.send(id, "ancien")
        d.messaging.deleteConversation(id)
        assertTrue(d.messaging.conversations.value.isEmpty())

        assertEquals(id, d.messaging.openDirect(d.awa.id))
        assertEquals(1, d.messaging.conversations.value.size)
        assertTrue(d.messaging.messages(id).value.isEmpty())

        d.messaging.send(id, "reprise")
        assertEquals(listOf("reprise"), d.messaging.messages(id).value.map { it.text })
    }

    @Test
    fun `quand tous les membres l'ont supprimée la conversation est effacée de la base`() {
        val d = Duo()
        val id = d.messaging.openDirect(d.awa.id)
        d.messaging.send(id, "Salut")
        d.messaging.deleteConversation(id)
        assertEquals(1, rowCounts(id).first) // encore là : Awa la voit

        d.asAwa()
        d.messaging.deleteConversation(id)
        assertTrue(d.messaging.conversations.value.isEmpty())
        assertEquals(Triple(0, 0, 0), rowCounts(id))
    }

    @Test
    fun `un message arrivé après la suppression garde la conversation pour l'autre`() {
        val d = Duo()
        val id = d.messaging.openDirect(d.awa.id)
        d.messaging.deleteConversation(id)      // Kofi supprime (conversation vide)
        d.asAwa()
        d.messaging.send(id, "Tu es là ?")       // Awa écrit après
        d.messaging.deleteConversation(id)      // Awa supprime à son tour
        d.asKofi()
        // le message d'Awa est plus récent que la suppression de Kofi : rien n'est effacé, Kofi le revoit
        assertEquals(listOf("Tu es là ?"), d.messaging.messages(id).value.map { it.text })
        assertTrue(rowCounts(id).first == 1)
    }

    @Test
    fun `supprimer une conversation inconnue ou sans session est refusé`() {
        val d = Duo()
        assertFailsWith<BridgeException> { d.messaging.deleteConversation(999_999) }
        val id = d.messaging.openDirect(d.awa.id)
        runBlocking { d.bridges.account.logout() }
        assertFailsWith<AccountException> { d.messaging.deleteConversation(id) }
        assertNull(d.messaging.lastMessage(id))
    }

    /** (conversations, appartenances, messages) restant en base pour [conversationId]. */
    private fun rowCounts(conversationId: Long): Triple<Int, Int, Int> = inData {
        Triple(
            ConversationEntity.tms.all().count { it._id_ == conversationId },
            MembershipEntity.tms.all().count { it.conversation_._id_ == conversationId },
            MessageEntity.tms.all().count { it.conversation_._id_ == conversationId },
        )
    }
}
