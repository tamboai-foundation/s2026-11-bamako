package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.base.TF
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Message.
 *
 * Pont : `bridge.Message(id, conversationId, authorId, text, time, replyToId, edited, deleted, reactions)`.
 *  - `edited`  = `editedAt > 0`.
 *  - `deleted` = `deletedAt > 0` : effacement logique, la ligne reste et `text` est vidé ; l'interface affiche
 *    « Message supprimé ».
 *  - `reactions` n'est pas stocké ici : voir [ReactionEntity] (une ligne par utilisateur et par emoji).
 *  - `replyToId` = `_id_` du message cité, 0 sans citation. C'est un entier et non une relation vers le même
 *    modèle : une relation d'un modèle vers lui-même passe par l'initialisation protégée contre la récursion
 *    de `ModelField`, dont le comportement au second niveau n'est pas documenté ; l'identifiant suffit ici
 *    (le pont vérifie que le message cité appartient à la même conversation).
 * Seul l'auteur modifie ou supprime son message, et jamais un message déjà supprimé.
 */
class MessageEntity : TModel<MessageEntity>() {

    var conversation = ModelField(ConversationEntity::class).onDelete(TF.CASCADE)
    var author = ModelField(UserEntity::class)
    var text = TextField().default("")
    var createdAt = IntField().default(0)
    var replyToId = IntField().default(0)
    var editedAt = IntField().default(0)
    var deletedAt = IntField().default(0)

    @TMignore var conversation_ by conversation
    @TMignore var author_ by author
    @TMignore var text_ by text
    @TMignore var createdAt_ by createdAt
    @TMignore var replyToId_ by replyToId
    @TMignore var editedAt_ by editedAt
    @TMignore var deletedAt_ by deletedAt

    companion object {
        val tms by lazy { Tms(MessageEntity::class) }
    }
}
