package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.base.TF
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * « J'aime » d'un utilisateur sur une publication : une ligne par (publication, utilisateur).
 * Remplace `Post.likes: Set<Int>` du pont. `toggleLike(postId)` = bascule : la ligne existe → la supprimer,
 * sinon la créer. Le compteur affiché = nombre de lignes de la publication.
 */
class PostLikeEntity : TModel<PostLikeEntity>() {

    var post = ModelField(PostEntity::class).onDelete(TF.CASCADE)
    var user = ModelField(UserEntity::class).onDelete(TF.CASCADE)

    /** « <_id publication>:<_id utilisateur> » : une seule ligne par paire. */
    var pairKey = TextField().unique().notNull()

    @TMignore var post_ by post
    @TMignore var user_ by user
    @TMignore var pairKey_ by pairKey

    companion object {
        val tms by lazy { Tms(PostLikeEntity::class) }
    }
}
