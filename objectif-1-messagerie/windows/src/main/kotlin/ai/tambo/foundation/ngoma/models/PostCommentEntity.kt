package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.base.TF
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Commentaire d'une publication, ou réponse à un commentaire.
 *
 * Pont : `bridge.PostComment(id, postId, authorId, text, time, parentId, edited, deleted, likes)`.
 *  - `parentId` = `_id_` du commentaire racine auquel on répond, 0 pour un commentaire racine (entier, pour la
 *    même raison que `MessageEntity.replyToId`). Un seul niveau de réponses : le pont rattache toujours une
 *    réponse au commentaire racine.
 *  - `deleted` = `deletedAt > 0` : effacement logique, car l'interface affiche encore un commentaire supprimé
 *    tant qu'il a des réponses visibles.
 *  - `likes: Set<Int>` n'est pas stocké ici : voir [CommentLikeEntity].
 */
class PostCommentEntity : TModel<PostCommentEntity>() {

    var post = ModelField(PostEntity::class).onDelete(TF.CASCADE)
    var author = ModelField(UserEntity::class)
    var text = TextField().default("")
    var createdAt = IntField().default(0)
    var parentId = IntField().default(0)
    var editedAt = IntField().default(0)
    var deletedAt = IntField().default(0)

    @TMignore var post_ by post
    @TMignore var author_ by author
    @TMignore var text_ by text
    @TMignore var createdAt_ by createdAt
    @TMignore var parentId_ by parentId
    @TMignore var editedAt_ by editedAt
    @TMignore var deletedAt_ by deletedAt

    companion object {
        val tms by lazy { Tms(PostCommentEntity::class) }
    }
}
