package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.tm.AccountException
import ai.tambo.foundation.ngoma.bridge.tm.inData
import ai.tambo.foundation.ngoma.models.MembershipEntity
import ai.tambo.foundation.ngoma.models.PostEntity
import ai.tambo.foundation.ngoma.support.NGomaTest
import ai.tambo.foundation.ngoma.support.PWD
import ai.tambo.foundation.ngoma.support.sync
import ai.tambo.tmodeler.ms.ext.*
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Une journée complète sur un poste, sans interface : seuls les ponts sont utilisés. */
class EndToEndTest : NGomaTest() {

    @Test
    fun `de l'inscription a la suppression du compte`() {
        val app = bridges()

        // 1. Deux personnes créent un compte sur le même poste.
        val awa = sync { app.account.register("Awa Traoré", "awa@mail.com", PWD) }
        app.account.updateProfile("Awa Traoré", "Développeuse mobile, Bamako.")
        sync { app.account.logout() }
        val kofi = sync { app.account.register("Kofi Mensah", "kofi@mail.com", PWD) }
        assertEquals(listOf("Awa Traoré", "Kofi Mensah"), app.account.users.value.map { it.name })

        // 2. Kofi écrit à Awa, publie une photo et un texte.
        val chat = app.messaging.createConversation("Awa Traoré")
        app.messaging.send(chat, "Salut Awa, tu as vu le nouveau projet ?")
        val photo = app.video.publish("Les coulisses de l'équipe", userFile("equipe.jpg").path)
        val text = app.video.publish("Astuce : tester chaque étape.", null)
        sync { app.account.logout() }

        // 3. Awa se connecte : un message non lu, un fil de deux publications.
        sync { app.account.login("awa@mail.com", PWD) }
        assertEquals(1, app.messaging.conversations.value.single().unread)
        assertEquals("Kofi Mensah", app.messaging.conversations.value.single().title)
        assertEquals(listOf(text.id, photo.id), app.video.posts.value.map { it.id })
        app.messaging.markRead(chat)
        app.messaging.send(chat, "Oui, on commence demain !", replyToId = app.messaging.messages(chat).value.single().id)
        app.messaging.react(app.messaging.messages(chat).value.first().id, "👍")
        app.video.toggleLike(photo.id)
        app.video.addComment(photo.id, "Bravo l'équipe")
        val awaComment = app.video.comments(photo.id).value.single()
        sync { app.account.logout() }

        // 4. Kofi répond au commentaire, puis l'application est redémarrée.
        sync { app.account.login("kofi@mail.com", PWD) }
        app.video.addComment(photo.id, "Merci Awa !", parentId = awaComment.id)
        val restarted = bridges()
        assertEquals(kofi, sync { restarted.account.restoreSession() })

        // 5. Tout est là après redémarrage.
        val messages = restarted.messaging.messages(chat).value
        assertEquals(listOf("Salut Awa, tu as vu le nouveau projet ?", "Oui, on commence demain !"), messages.map { it.text })
        assertEquals(messages[0].id, messages[1].replyToId)
        assertEquals(mapOf("👍" to 1), messages[0].reactions)
        assertEquals(1, restarted.messaging.conversations.value.single().unread)
        assertEquals(setOf(awa.id), restarted.video.posts.value.single { it.id == photo.id }.likes)
        assertEquals(listOf("Bravo l'équipe", "Merci Awa !"), restarted.video.comments(photo.id).value.map { it.text })
        assertTrue(File(restarted.video.posts.value.single { it.id == photo.id }.mediaPath).isFile)

        // 6. Awa supprime son compte : ses traces publiques disparaissent, la conversation reste lisible.
        sync { restarted.account.logout() }
        sync { restarted.account.login("awa@mail.com", PWD) }
        sync { restarted.account.deleteAccount() }
        assertNull(restarted.account.user.value)
        assertFailsWith<AccountException> { sync { restarted.account.login("awa@mail.com", PWD) } }

        sync { restarted.account.login("kofi@mail.com", PWD) }
        assertEquals(listOf("Kofi Mensah"), restarted.account.users.value.map { it.name })
        assertEquals("Utilisateur supprimé", restarted.messaging.conversations.value.single().title)
        assertEquals(2, restarted.messaging.messages(chat).value.size)
        assertEquals(emptySet(), restarted.video.posts.value.single { it.id == photo.id }.likes)
        val comments = restarted.video.comments(photo.id).value
        assertTrue(comments.first().deleted)
        assertFalse(comments.last().deleted)   // la réponse de Kofi reste, sous un commentaire « supprimé »
        assertEquals(2, inData { PostEntity.tms.size() })
        assertEquals(2, inData { MembershipEntity.tms.size() })
    }
}
