package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.User
import ai.tambo.foundation.ngoma.bridge.tm.BridgeException
import ai.tambo.foundation.ngoma.bridge.tm.TmBridges
import ai.tambo.foundation.ngoma.bridge.tm.inData
import ai.tambo.foundation.ngoma.models.CommentLikeEntity
import ai.tambo.foundation.ngoma.models.MediaEntity
import ai.tambo.foundation.ngoma.models.MediaKind
import ai.tambo.foundation.ngoma.models.PostCommentEntity
import ai.tambo.foundation.ngoma.models.PostEntity
import ai.tambo.foundation.ngoma.models.PostLikeEntity
import ai.tambo.foundation.ngoma.support.NGomaTest
import ai.tambo.foundation.ngoma.support.PWD
import ai.tambo.foundation.ngoma.support.sync
import ai.tambo.tmodeler.ms.ext.*
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoBridgeTest : NGomaTest() {

    private class Duo(val app: TmBridges, val awa: User, val kofi: User) {
        fun loginAs(user: User) {
            sync { app.account.logout() }
            sync { app.account.login(if (user == awa) "awa@mail.com" else "kofi@mail.com", PWD) }
        }
    }

    /** Deux comptes ; la session ouverte à la fin est celle de Kofi. */
    private fun duo(): Duo {
        val app = bridges()
        val awa = sync { app.account.register("Awa Traoré", "awa@mail.com", PWD) }
        sync { app.account.logout() }
        val kofi = sync { app.account.register("Kofi Mensah", "kofi@mail.com", PWD) }
        return Duo(app, awa, kofi)
    }

    @Test
    fun `publier une legende seule`() {
        val d = duo()
        val post = d.app.video.publish("  Bienvenue sur NGoma  ", null)
        assertEquals("Bienvenue sur NGoma", post.caption)
        assertEquals("", post.mediaPath)
        assertEquals(d.kofi.id, post.authorId)
        assertFalse(post.edited)
        assertEquals(emptySet(), post.likes)
        assertEquals(listOf(post), d.app.video.posts.value)
    }

    @Test
    fun `publier une photo la copie dans le dossier media`() {
        val d = duo()
        val original = userFile("photo.PNG", byteArrayOf(9, 8, 7))
        val post = d.app.video.publish("Ma photo", original.path)

        val stored = File(post.mediaPath)
        assertTrue(stored.isFile)
        assertEquals(mediaDir.canonicalFile, stored.canonicalFile.parentFile)
        assertEquals("png", stored.extension)
        assertContentEquals(byteArrayOf(9, 8, 7), stored.readBytes())
        assertTrue(original.isFile)   // l'original n'est ni déplacé ni supprimé
        assertEquals(MediaKind.PHOTO, inData { MediaEntity.tms.all().single().kind_ })
    }

    @Test
    fun `publier une video sans legende`() {
        val d = duo()
        val post = d.app.video.publish("", userFile("clip.mp4").path)
        assertEquals("", post.caption)
        assertTrue(File(post.mediaPath).isFile)
        assertEquals(MediaKind.VIDEO, inData { MediaEntity.tms.all().single().kind_ })
    }

    @Test
    fun `une publication invalide ne laisse rien derriere elle`() {
        val d = duo()
        assertFailsWith<BridgeException> { d.app.video.publish("  ", null) }
        assertFailsWith<BridgeException> { d.app.video.publish("Texte", userFile("notes.txt").path) }
        assertFailsWith<BridgeException> { d.app.video.publish("Texte", File(mediaDir, "absent.png").path) }
        assertEquals(emptyList(), d.app.video.posts.value)
        assertEquals(0, inData { PostEntity.tms.size() })
        assertEquals(0, inData { MediaEntity.tms.size() })
        assertEquals(0, mediaDir.listFiles()!!.size)
    }

    @Test
    fun `le fil est trie du plus recent au plus ancien`() {
        val d = duo()
        val first = d.app.video.publish("Un", null)
        val second = d.app.video.publish("Deux", null)
        assertEquals(listOf(second.id, first.id), d.app.video.posts.value.map { it.id })
    }

    @Test
    fun `modifier sa legende`() {
        val d = duo()
        val post = d.app.video.publish("Brouillon", null)
        d.app.video.editPost(post.id, "  Version finale ")
        val edited = d.app.video.posts.value.single()
        assertEquals("Version finale", edited.caption)
        assertTrue(edited.edited)
        assertFailsWith<BridgeException> { d.app.video.editPost(post.id, " ") }   // sans média, la légende est requise

        d.loginAs(d.awa)
        assertFailsWith<BridgeException> { d.app.video.editPost(post.id, "Piraté") }
        assertFailsWith<BridgeException> { d.app.video.removePost(post.id) }
        assertEquals("Version finale", d.app.video.posts.value.single().caption)
    }

    @Test
    fun `aimer une publication bascule et se compte par personne`() {
        val d = duo()
        val post = d.app.video.publish("À aimer", null)
        d.app.video.toggleLike(post.id)
        assertEquals(setOf(d.kofi.id), d.app.video.posts.value.single().likes)
        d.loginAs(d.awa)
        d.app.video.toggleLike(post.id)
        assertEquals(setOf(d.kofi.id, d.awa.id), d.app.video.posts.value.single().likes)
        d.app.video.toggleLike(post.id)
        assertEquals(setOf(d.kofi.id), d.app.video.posts.value.single().likes)
        assertFailsWith<BridgeException> { d.app.video.toggleLike(99_999) }
    }

    @Test
    fun `commenter, repondre et garder un seul niveau de reponses`() {
        val d = duo()
        val post = d.app.video.publish("Sujet", null)
        val feed = d.app.video.comments(post.id)
        d.app.video.addComment(post.id, "  Premier ! ")
        val root = feed.value.single()
        assertEquals("Premier !", root.text)
        assertEquals(null, root.parentId)

        d.loginAs(d.awa)
        d.app.video.addComment(post.id, "Merci", parentId = root.id)
        val reply = feed.value.last()
        assertEquals(root.id, reply.parentId)
        d.app.video.addComment(post.id, "Réponse à la réponse", parentId = reply.id)   // rattachée à la racine
        assertEquals(listOf(null, root.id, root.id), feed.value.map { it.parentId })

        assertFailsWith<BridgeException> { d.app.video.addComment(post.id, "  ") }
        assertFailsWith<BridgeException> { d.app.video.addComment(post.id, "Orphelin", parentId = 99_999) }
        assertFailsWith<BridgeException> { d.app.video.addComment(99_999, "Sans publication") }
    }

    @Test
    fun `une reponse doit viser un commentaire de la meme publication`() {
        val d = duo()
        val a = d.app.video.publish("A", null)
        val b = d.app.video.publish("B", null)
        d.app.video.addComment(a.id, "Sous A")
        val onA = d.app.video.comments(a.id).value.single()
        assertFailsWith<BridgeException> { d.app.video.addComment(b.id, "Mauvais parent", parentId = onA.id) }
        assertEquals(emptyList(), d.app.video.comments(b.id).value)
    }

    @Test
    fun `modifier, aimer et supprimer un commentaire`() {
        val d = duo()
        val post = d.app.video.publish("Sujet", null)
        d.app.video.addComment(post.id, "Mon avis")
        val feed = d.app.video.comments(post.id)
        val id = feed.value.single().id

        d.app.video.editComment(id, "Mon avis corrigé")
        assertEquals("Mon avis corrigé", feed.value.single().text)
        assertTrue(feed.value.single().edited)

        d.app.video.toggleCommentLike(id)
        assertEquals(setOf(d.kofi.id), feed.value.single().likes)
        d.app.video.toggleCommentLike(id)
        assertEquals(emptySet(), feed.value.single().likes)
        d.app.video.toggleCommentLike(id)

        d.loginAs(d.awa)
        assertFailsWith<BridgeException> { d.app.video.editComment(id, "Piraté") }
        assertFailsWith<BridgeException> { d.app.video.removeComment(id) }

        d.loginAs(d.kofi)
        d.app.video.removeComment(id)
        val gone = feed.value.single()
        assertTrue(gone.deleted)
        assertEquals("", gone.text)
        assertEquals(emptySet(), gone.likes)   // les j'aime d'un commentaire supprimé disparaissent
        assertEquals(0, inData { CommentLikeEntity.tms.size() })
        assertFailsWith<BridgeException> { d.app.video.editComment(id, "Revenir") }
        assertFailsWith<BridgeException> { d.app.video.toggleCommentLike(id) }
        d.app.video.removeComment(id)   // supprimer deux fois ne casse rien
    }

    @Test
    fun `supprimer une publication supprime tout ce qui en depend`() {
        val d = duo()
        val post = d.app.video.publish("Avec média", userFile("photo.jpg").path)
        val stored = File(post.mediaPath)
        d.app.video.toggleLike(post.id)
        d.app.video.addComment(post.id, "Commentaire")
        val comment = d.app.video.comments(post.id).value.single()
        d.app.video.toggleCommentLike(comment.id)
        d.loginAs(d.awa)
        d.app.video.addComment(post.id, "Réponse", parentId = comment.id)
        d.loginAs(d.kofi)
        val other = d.app.video.publish("Autre", null)

        d.app.video.removePost(post.id)
        assertEquals(listOf(other.id), d.app.video.posts.value.map { it.id })
        assertEquals(emptyList(), d.app.video.comments(post.id).value)
        assertEquals(0, inData { PostCommentEntity.tms.size() })
        assertEquals(0, inData { CommentLikeEntity.tms.size() })
        assertEquals(0, inData { PostLikeEntity.tms.size() })
        assertEquals(0, inData { MediaEntity.tms.size() })
        assertFalse(stored.exists())
        assertFailsWith<BridgeException> { d.app.video.removePost(post.id) }
    }

    @Test
    fun `supprimer une publication ne touche pas au fichier de l'utilisateur`() {
        val d = duo()
        val original = userFile("souvenir.jpg")
        val post = d.app.video.publish("Souvenir", original.path)
        d.app.video.removePost(post.id)
        assertTrue(original.isFile)
    }

    @Test
    fun `les publications et commentaires survivent a un redemarrage`() {
        val d = duo()
        val post = d.app.video.publish("Persistante", userFile("photo.png").path)
        d.app.video.toggleLike(post.id)
        d.app.video.addComment(post.id, "Commentaire persistant")

        val restarted = bridges()
        sync { restarted.account.restoreSession() }
        assertEquals(listOf(post.copy(likes = setOf(d.kofi.id))), restarted.video.posts.value)
        assertEquals(listOf("Commentaire persistant"), restarted.video.comments(post.id).value.map { it.text })
    }

    @Test
    fun `sans utilisateur connecte le fil est vide`() {
        val d = duo()
        d.app.video.publish("Visible", null)
        sync { d.app.account.logout() }
        assertEquals(emptyList(), d.app.video.posts.value)
        assertFailsWith<ai.tambo.foundation.ngoma.bridge.tm.AccountException> { d.app.video.publish("X", null) }
    }
}
