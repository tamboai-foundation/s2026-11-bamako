package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.base.TF
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Réaction d'un utilisateur à un message : UNE ligne par (message, utilisateur, emoji).
 *
 * Remplace `Message.reactions: Map<String, Int>` du pont, qui ne dit pas qui a réagi : avec une ligne par
 * utilisateur on peut retirer sa réaction et on ne peut pas réagir deux fois avec le même emoji.
 * Pont : `react(messageId, emoji)` = bascule (la ligne existe → la supprimer ; sinon la créer).
 * Le `Map` du pont se reconstruit en comptant les lignes par `emoji`.
 */
class ReactionEntity : TModel<ReactionEntity>() {

    var message = ModelField(MessageEntity::class).onDelete(TF.CASCADE)
    var user = ModelField(UserEntity::class).onDelete(TF.CASCADE)
    var emoji = TextField().notNull()

    /** « <_id message>:<_id utilisateur>:<emoji> » : garantit une seule ligne par triplet. */
    var pairKey = TextField().unique().notNull()

    @TMignore var message_ by message
    @TMignore var user_ by user
    @TMignore var emoji_ by emoji
    @TMignore var pairKey_ by pairKey

    companion object {
        val tms by lazy { Tms(ReactionEntity::class) }
    }
}
