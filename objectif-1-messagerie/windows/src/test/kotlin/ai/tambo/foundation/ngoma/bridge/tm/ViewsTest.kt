package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.models.ConversationKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Transformations pures des lignes de la base vers les objets des interfaces : sans base, sans TModeler. */
class ViewsTest {
    private val me = 1L
    private val other = 2L

    private val users = listOf(
        UserRow(me, "Kofi Mensah", "", 0, 0),
        UserRow(other, "Awa Traoré", "", 0, 0),
    )
    private val convs = listOf(
        ConvRow(10, ConversationKind.DIRECT, "", 100),
        ConvRow(11, ConversationKind.GROUP, "Équipe", 100),
    )

    private fun member(id: Long, conv: Long, user: Long, hidden: Boolean = false, clearedAt: Long = 0) =
        MemberRow(id, conv, user, 0, false, false, false, hidden, clearedAt)

    private fun msg(id: Long, conv: Long, author: Long, at: Long, text: String = "m$id") =
        MsgRow(id, conv, author, text, at, 0, 0, 0)

    private val members = listOf(
        member(1, 10, me), member(2, 10, other), member(3, 11, me), member(4, 11, other),
    )

    private fun view(members: List<MemberRow>, msgs: List<MsgRow>) =
        Views.messaging(me, users, convs, members, msgs, emptyList())

    @Test
    fun `conversation directe titrée du nom de l'autre, groupe marqué comme groupe`() {
        val v = view(members, emptyList())
        val direct = v.conversations.first { it.id == 10L }
        val group = v.conversations.first { it.id == 11L }
        assertEquals("Awa Traoré", direct.title)
        assertFalse(direct.group)
        assertEquals("Équipe", group.title)
        assertTrue(group.group)
    }

    @Test
    fun `une conversation supprimée sans message plus récent n'est plus listée`() {
        val mine = members.map { if (it.id == 1L) it.copy(hidden = true, clearedAt = 50) else it }
        val v = view(mine, listOf(msg(1, 10, other, 40)))
        assertNull(v.conversations.firstOrNull { it.id == 10L })
        assertNull(v.messages[10L])
        // l'autre membre ne voit rien changer : sa vue contient toujours le message
        val theirs = Views.messaging(other, users, convs, mine, listOf(msg(1, 10, other, 40)), emptyList())
        assertEquals(listOf("m1"), theirs.messages.getValue(10L).map { it.text })
    }

    @Test
    fun `un message plus récent fait revenir la conversation sans l'ancien historique`() {
        val mine = members.map { if (it.id == 1L) it.copy(hidden = true, clearedAt = 50) else it }
        val v = view(mine, listOf(msg(1, 10, other, 40), msg(2, 10, other, 60)))
        assertEquals(listOf("m2"), v.messages.getValue(10L).map { it.text })
        assertEquals(1, v.conversations.first { it.id == 10L }.unread)
        assertEquals("m2", v.last.getValue(10L).text)
    }

    @Test
    fun `l'historique effacé n'est pas montré même si la conversation n'est plus marquée supprimée`() {
        val mine = members.map { if (it.id == 1L) it.copy(hidden = false, clearedAt = 50) else it }
        val v = view(mine, listOf(msg(1, 10, other, 40), msg(2, 10, other, 60)))
        assertEquals(listOf("m2"), v.messages.getValue(10L).map { it.text })
    }

    @Test
    fun `abandonnée seulement quand tous les membres l'ont supprimée et que rien n'est plus récent`() {
        val msgs = listOf(msg(1, 10, other, 40))
        val both = listOf(member(1, 10, me, true, 50), member(2, 10, other, true, 70))
        assertTrue(Views.isAbandoned(both, msgs))

        val onlyMe = listOf(member(1, 10, me, true, 50), member(2, 10, other))
        assertFalse(Views.isAbandoned(onlyMe, msgs))

        // un message postérieur à la plus ancienne suppression : quelqu'un peut encore le voir
        val newer = msgs + msg(2, 10, other, 60)
        assertFalse(Views.isAbandoned(both, newer))

        assertFalse(Views.isAbandoned(emptyList(), msgs))
    }

    @Test
    fun `un compte supprimé ne retient pas la conversation`() {
        val msgs = listOf(msg(1, 10, other, 40))
        val members = listOf(member(1, 10, me, true, 50), member(2, 10, other))
        assertFalse(Views.isAbandoned(members, msgs))
        assertTrue(Views.isAbandoned(members, msgs, goneUsers = setOf(other)))
    }

    @Test
    fun `abandonnée quand tous ses comptes sont supprimés, même si personne ne l'avait retirée`() {
        val msgs = listOf(msg(1, 10, other, 40))
        val members = listOf(member(1, 10, me), member(2, 10, other))
        assertTrue(Views.isAbandoned(members, msgs, goneUsers = setOf(me, other)))
        assertFalse(Views.isAbandoned(members, msgs, goneUsers = setOf(other)))
    }
}
