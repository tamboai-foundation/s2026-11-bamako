package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Utilisateur.
 *
 * Pont : `bridge.User(id, name, bio, joinedAt)` ; `User.id` = `_id_.toInt()`.
 *
 * Suppression de compte = effacement logique : `deletedAt` > 0, nom/description/mot de passe vidés et
 * `identifier` libéré (`supprime:<id>`), pour que l'identifiant puisse être réutilisé. Les messages écrits
 * gardent leur auteur (affiché « Utilisateur supprimé »).
 *
 * Les temps sont des millisecondes epoch UTC (`time: Long` du pont) : `TimeField` n'est pas utilisé car
 * `TimeField.utc()` renvoie l'heure locale du système.
 */
class UserEntity : TModel<UserEntity>() {

    /** Identifiant de connexion (téléphone ou e-mail), unique, stocké en minuscules et sans espaces autour. */
    var identifier = TextField().unique().notNull()
    var name = TextField().default("")
    var bio = TextField().default("")

    /** Jamais le mot de passe : chaîne autodescriptive `pbkdf2$sha256$<itérations>$<sel>$<empreinte>`. */
    var passwordHash = TextField().default("")

    var createdAt = IntField().default(0)

    /** 0 = compte actif. */
    var deletedAt = IntField().default(0)

    @TMignore var identifier_ by identifier
    @TMignore var name_ by name
    @TMignore var bio_ by bio
    @TMignore var passwordHash_ by passwordHash
    @TMignore var createdAt_ by createdAt
    @TMignore var deletedAt_ by deletedAt

    companion object {
        val tms by lazy { Tms(UserEntity::class) }
    }
}
