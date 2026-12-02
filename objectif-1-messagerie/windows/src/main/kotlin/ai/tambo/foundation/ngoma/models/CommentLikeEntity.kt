package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.base.TF
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * « J'aime » d'un utilisateur sur un commentaire : une ligne par (commentaire, utilisateur).
 * Remplace `PostComment.likes: Set<Int>` du pont ; `toggleCommentLike(commentId)` = bascule.
 */
class CommentLikeEntity : TModel<CommentLikeEntity>() {

    var comment = ModelField(PostCommentEntity::class).onDelete(TF.CASCADE)
    var user = ModelField(UserEntity::class).onDelete(TF.CASCADE)

    /** « <_id commentaire>:<_id utilisateur> » : une seule ligne par paire. */
    var pairKey = TextField().unique().notNull()

    @TMignore var comment_ by comment
    @TMignore var user_ by user
    @TMignore var pairKey_ by pairKey

    companion object {
        val tms by lazy { Tms(CommentLikeEntity::class) }
    }
}
