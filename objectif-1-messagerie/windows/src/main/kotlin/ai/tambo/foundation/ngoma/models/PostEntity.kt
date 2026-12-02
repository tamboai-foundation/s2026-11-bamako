package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Publication (photo ou vidéo + légende, ou légende seule).
 *
 * Pont : `bridge.Post(id, authorId, caption, mediaPath, time, edited, likes)`.
 *  - `media` est optionnel : légende seule = `media.available()` faux, et `mediaPath` du pont = "".
 *  - `edited` = `editedAt > 0`.
 *  - `likes: Set<Int>` n'est pas stocké ici : voir [PostLikeEntity].
 * Suppression d'une publication (`removePost`) : le pont supprime aussi ses commentaires, leurs j'aime,
 * ses j'aime, son média et le fichier copié.
 */
class PostEntity : TModel<PostEntity>() {

    var author = ModelField(UserEntity::class)
    var caption = TextField().default("")
    var media = ModelField(MediaEntity::class)
    var createdAt = IntField().default(0)
    var editedAt = IntField().default(0)

    @TMignore var author_ by author
    @TMignore var caption_ by caption
    @TMignore var media_ by media
    @TMignore var createdAt_ by createdAt
    @TMignore var editedAt_ by editedAt

    companion object {
        val tms by lazy { Tms(PostEntity::class) }
    }
}
