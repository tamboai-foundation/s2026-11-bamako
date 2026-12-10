package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.tm.AccountException
import ai.tambo.foundation.ngoma.bridge.tm.inData
import ai.tambo.foundation.ngoma.models.UserEntity
import ai.tambo.foundation.ngoma.support.NGomaTest
import ai.tambo.foundation.ngoma.support.PWD
import ai.tambo.foundation.ngoma.support.sync
import ai.tambo.tmodeler.ms.ext.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountBridgeTest : NGomaTest() {

    @Test
    fun `s'inscrire ouvre la session et expose l'utilisateur`() {
        val app = bridges()
        val awa = sync { app.account.register("  Awa Traoré ", "awa@mail.com", PWD) }
        assertTrue(awa.id > 0)
        assertEquals("Awa Traoré", awa.name)
        assertEquals(awa, app.account.user.value)
        assertEquals(listOf(awa), app.account.users.value)
    }

    @Test
    fun `l'inscription refuse les saisies invalides`() {
        val app = bridges()
        assertFailsWith<AccountException> { sync { app.account.register("  ", "a@mail.com", PWD) } }
        assertFailsWith<AccountException> { sync { app.account.register("Awa", "   ", PWD) } }
        assertFailsWith<AccountException> { sync { app.account.register("Awa", "a@mail.com", "123") } }
        assertNull(app.account.user.value)
        assertEquals(0, inData { UserEntity.tms.size() })
    }

    @Test
    fun `un identifiant ne s'utilise qu'une fois, quelle que soit la casse`() {
        val app = bridges()
        sync { app.account.register("Awa", "Awa@Mail.com", PWD) }
        sync { app.account.logout() }
        val error = assertFailsWith<AccountException> { sync { app.account.register("Autre", " awa@mail.COM ", PWD) } }
        assertEquals("Cet identifiant est déjà utilisé.", error.message)
        assertEquals(1, inData { UserEntity.tms.size() })
    }

    @Test
    fun `le mot de passe n'est jamais stocke en clair`() {
        val app = bridges()
        sync { app.account.register("Awa", "awa@mail.com", PWD) }
        val stored = inData { UserEntity.tms.all().map { it.passwordHash_ } }.single()
        assertTrue(stored.startsWith("pbkdf2\$sha256\$"))
        assertFalse(stored.contains(PWD))
    }

    @Test
    fun `se connecter apres s'etre deconnecte`() {
        val app = bridges()
        val awa = sync { app.account.register("Awa", "awa@mail.com", PWD) }
        sync { app.account.logout() }
        assertNull(app.account.user.value)
        assertEquals(emptyList(), app.account.users.value)

        val back = sync { app.account.login(" AWA@mail.com", PWD) }
        assertEquals(awa, back)
        assertEquals(awa, app.account.user.value)
    }

    @Test
    fun `un mauvais mot de passe et un identifiant inconnu donnent le meme message`() {
        val app = bridges()
        sync { app.account.register("Awa", "awa@mail.com", PWD) }
        sync { app.account.logout() }
        val wrong = assertFailsWith<AccountException> { sync { app.account.login("awa@mail.com", "mauvais-mdp") } }
        val unknown = assertFailsWith<AccountException> { sync { app.account.login("inconnu@mail.com", PWD) } }
        assertEquals("Identifiant ou mot de passe incorrect.", wrong.message)
        assertEquals(wrong.message, unknown.message)
        assertNull(app.account.user.value)
    }

    @Test
    fun `la session survit a un redemarrage jusqu'a la deconnexion`() {
        val first = bridges()
        val awa = sync { first.account.register("Awa", "awa@mail.com", PWD) }

        val restarted = bridges()
        assertNull(restarted.account.user.value)
        assertEquals(awa, sync { restarted.account.restoreSession() })
        assertEquals(awa, restarted.account.user.value)

        sync { restarted.account.logout() }
        assertNull(sync { bridges().account.restoreSession() })
    }

    @Test
    fun `restoreSession sans session renvoie null`() {
        assertNull(sync { bridges().account.restoreSession() })
    }

    @Test
    fun `modifier son profil`() {
        val app = bridges()
        sync { app.account.register("Awa", "awa@mail.com", PWD) }
        app.account.updateProfile("  Awa Traoré ", " Développeuse mobile ")
        assertEquals("Awa Traoré", app.account.user.value?.name)
        assertEquals("Développeuse mobile", app.account.user.value?.bio)
        assertEquals("Awa Traoré", app.account.users.value.single().name)

        app.account.updateProfile("   ", "Nouvelle description")   // un nom vide ne remplace pas le nom
        assertEquals("Awa Traoré", app.account.user.value?.name)
        assertEquals("Nouvelle description", app.account.user.value?.bio)
    }

    @Test
    fun `la liste des utilisateurs est alphabetique et visible une fois connecte`() {
        val app = bridges()
        sync { app.account.register("Moussa", "m@mail.com", PWD) }
        sync { app.account.logout() }
        sync { app.account.register("awa", "a@mail.com", PWD) }
        sync { app.account.logout() }
        sync { app.account.register("Kofi", "k@mail.com", PWD) }
        assertEquals(listOf("awa", "Kofi", "Moussa"), app.account.users.value.map { it.name })
    }

    @Test
    fun `supprimer son compte est definitif et libere l'identifiant`() {
        val app = bridges()
        sync { app.account.register("Awa", "awa@mail.com", PWD) }
        sync { app.account.deleteAccount() }
        assertNull(app.account.user.value)
        assertNull(sync { bridges().account.restoreSession() })
        assertFailsWith<AccountException> { sync { app.account.login("awa@mail.com", PWD) } }

        val again = sync { app.account.register("Awa 2", "awa@mail.com", PWD) }   // l'identifiant est libre
        assertEquals("Awa 2", again.name)
        assertEquals(listOf("Awa 2"), app.account.users.value.map { it.name })
    }

    @Test
    fun `sans utilisateur connecte les operations refusent`() {
        val app = bridges()
        assertFailsWith<AccountException> { app.account.updateProfile("X", "Y") }
        assertFailsWith<AccountException> { sync { app.account.deleteAccount() } }
        assertNotNull(app.account.users.value)
    }
}
