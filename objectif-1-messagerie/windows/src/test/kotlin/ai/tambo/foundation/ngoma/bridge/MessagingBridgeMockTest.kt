package ai.tambo.foundation.ngoma.bridge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Le mock de démonstration suit le même contrat que le pont TModeler (ouvrir, créer un groupe, renommer, supprimer). */
class MessagingBridgeMockTest {
    private val bridge = MessagingBridgeMock()
    private fun titles() = bridge.conversations.value.map { it.title }

    @Test
    fun `openDirect retrouve la conversation existante ou en crée une`() {
        val existing = bridge.openDirect(2) // Awa Traoré, déjà dans les données de démonstration
        assertEquals("Awa Traoré", bridge.conversations.value.first { it.id == existing }.title)
        assertEquals(existing, bridge.openDirect(2))

        val created = bridge.openDirect(5) // Moussa Keita : pas encore de conversation
        assertEquals("Moussa Keita", bridge.conversations.value.first { it.id == created }.title)
        assertFalse(bridge.conversations.value.first { it.id == created }.group)
        assertEquals(created, bridge.openDirect(5))
    }

    @Test
    fun `createGroup crée un groupe et rename ne renomme que les groupes`() {
        val group = bridge.createGroup("  Projet  ", listOf(2, 3))
        assertTrue(bridge.conversations.value.first { it.id == group }.group)
        assertEquals("Projet", bridge.conversations.value.first { it.id == group }.title)

        bridge.rename(group, "Projet NGoma")
        assertTrue("Projet NGoma" in titles())

        val direct = bridge.openDirect(2)
        bridge.rename(direct, "Autre")
        assertTrue("Awa Traoré" in titles())
        assertFalse("Autre" in titles())
    }

    @Test
    fun `deleteConversation retire la conversation et ses messages`() {
        val id = bridge.openDirect(2)
        assertTrue(bridge.messages(id).value.isNotEmpty())
        bridge.deleteConversation(id)
        assertFalse(bridge.conversations.value.any { it.id == id })
        assertTrue(bridge.messages(id).value.isEmpty())
        assertNull(bridge.lastMessage(id))
    }
}
