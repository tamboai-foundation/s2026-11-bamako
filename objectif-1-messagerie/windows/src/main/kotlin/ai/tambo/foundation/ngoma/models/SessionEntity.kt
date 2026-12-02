package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Session locale : l'état qui doit survivre à un redémarrage est un modèle.
 *
 * Une seule ligne existe tant que quelqu'un est connecté. `AccountBridge.restoreSession()` la lit ;
 * `login`/`register` la remplacent ; `logout()` et `deleteAccount()` la suppriment.
 */
class SessionEntity : TModel<SessionEntity>() {

    var currentUser = ModelField(UserEntity::class)

    @TMignore var currentUser_ by currentUser

    companion object {
        val tms by lazy { Tms(SessionEntity::class) }
    }
}
