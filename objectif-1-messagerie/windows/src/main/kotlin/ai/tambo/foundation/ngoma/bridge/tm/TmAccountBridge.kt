package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.bridge.AccountBridge
import ai.tambo.foundation.ngoma.bridge.User
import ai.tambo.foundation.ngoma.models.SessionEntity
import ai.tambo.foundation.ngoma.models.UserEntity
import ai.tambo.tmodeler.field.operation.*
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Comptes et session, adossés à `UserEntity` et `SessionEntity`.
 *
 * Erreurs : `login` et `register` lèvent [AccountException] (message en français, affichable) ; les autres
 * opérations lèvent [AccountException] si personne n'est connecté.
 */
class TmAccountBridge internal constructor(private val core: TmCore) : AccountBridge {

    private val current = MutableStateFlow<User?>(null)
    override val user: StateFlow<User?> = current

    private val everyone = MutableStateFlow<List<User>>(emptyList())
    override val users: StateFlow<List<User>> = everyone

    context(TmsScope)
    internal fun refresh() {
        val rows = readUsers()
        val me = core.me
        current.value = rows.firstOrNull { it.id == me && it.deletedAt == 0L }?.let(Views::user)
        everyone.value = Views.users(me, rows)
    }

    override suspend fun restoreSession(): User? = inDataSuspend {
        val owner = SessionEntity.tms.all().firstOrNull()
            ?.takeIf { it.currentUser.available() }
            ?.currentUser_
        if (owner == null || owner.deletedAt_ > 0) {
            closeSession()
        } else {
            core.me = owner._id_
        }
        core.refreshAll()
        current.value
    }

    override suspend fun login(identifier: String, password: String): User {
        val id = normalize(identifier)
        val found = inDataSuspend {
            findByIdentifier(id)?.takeIf { it.deletedAt_ == 0L }?.let { it._id_ to it.passwordHash_ }
        }
        // Le calcul de l'empreinte se fait hors du verrou des données, et aussi quand l'identifiant n'existe pas.
        val accepted = withContext(Dispatchers.Default) {
            Passwords.verify(password, found?.second ?: Passwords.decoy) && found != null
        }
        if (!accepted) throw AccountException(BAD_CREDENTIALS)
        return inDataSuspend {
            val owner = UserEntity.tms.get(found!!.first)?.takeIf { it.deletedAt_ == 0L }
                ?: throw AccountException(BAD_CREDENTIALS)
            openSession(owner)
            core.refreshAll()
            current.value!!
        }
    }

    override suspend fun register(name: String, identifier: String, password: String): User {
        val cleanName = name.trim()
        val id = normalize(identifier)
        if (cleanName.isEmpty()) throw AccountException("Le nom est obligatoire.")
        if (id.isEmpty()) throw AccountException("L'identifiant est obligatoire.")
        if (password.length < MIN_PASSWORD) {
            throw AccountException("Le mot de passe doit contenir au moins $MIN_PASSWORD caractères.")
        }
        val hash = withContext(Dispatchers.Default) { Passwords.hash(password) }
        return inDataSuspend {
            if (findByIdentifier(id) != null) throw AccountException("Cet identifiant est déjà utilisé.")
            val created = UserEntity().also {
                it.identifier_ = id
                it.name_ = cleanName
                it.bio_ = ""
                it.passwordHash_ = hash
                it.createdAt_ = core.clock.now()
                it.save()
            }
            openSession(created)
            core.refreshAll()
            current.value!!
        }
    }

    override suspend fun logout() {
        inDataSuspend {
            closeSession()
            core.refreshAll()
        }
    }

    override fun updateProfile(name: String, bio: String) {
        val me = core.requireMe()
        inData {
            val owner = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
            val cleanName = name.trim()
            if (cleanName.isNotEmpty()) owner.name_ = cleanName
            owner.bio_ = bio.trim()
            owner.update()
            // Le nom change aussi le titre des conversations directes : on republie tout.
            core.refreshAll()
        }
    }

    /**
     * Suppression définitive : les publications, j'aime et réactions de la personne disparaissent, ses
     * commentaires deviennent « supprimés », ses messages restent (auteur affiché « Utilisateur supprimé »),
     * le compte est anonymisé et son identifiant redevient libre. Les conversations que plus personne ne peut voir
     * sont effacées ; on ne peut plus écrire dans une conversation directe avec ce compte.
     */
    override suspend fun deleteAccount() {
        val me = core.requireMe()
        inDataSuspend {
            val owner = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
            core.video.purgeUser(me)
            core.messaging.purgeUser(me)
            owner.identifier_ = "supprime:$me"
            owner.name_ = ""
            owner.bio_ = ""
            owner.passwordHash_ = ""
            owner.deletedAt_ = core.clock.now()
            owner.update()
            core.messaging.purgeAbandonedOf(me)
            closeSession()
            core.refreshAll()
        }
    }

    context(TmsScope)
    private fun findByIdentifier(id: String): UserEntity? {
        val t = UserEntity.tms.lambda
        return UserEntity.tms.with(t).lazy().filter(t.identifier eq id).build().firstOrNull()
    }

    /** Supprime la ligne de session (ligne à ligne : `clear()` supprimerait puis recréerait toute la table). */
    context(TmsScope)
    private fun closeSession() {
        SessionEntity.tms.all().toList().forEach { it.delete() }
        core.me = 0L
    }

    context(TmsScope)
    private fun openSession(owner: UserEntity) {
        closeSession()
        SessionEntity().also {
            it.currentUser_ = owner
            it.save()
        }
        core.me = owner._id_
    }

    private companion object {
        const val MIN_PASSWORD = 6
        const val BAD_CREDENTIALS = "Identifiant ou mot de passe incorrect."

        /** Même identifiant quelle que soit la casse ou les espaces autour : `Awa@Mail.com ` = `awa@mail.com`. */
        fun normalize(identifier: String): String = identifier.trim().lowercase(Locale.ROOT)
    }
}
