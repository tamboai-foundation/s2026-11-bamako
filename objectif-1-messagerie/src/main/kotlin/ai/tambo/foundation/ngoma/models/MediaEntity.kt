package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.media.FileField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Média (photo ou vidéo) : un seul modèle qui porte la RÉFÉRENCE du fichier, jamais ses octets.
 *
 * `FileField` ne copie rien : il mémorise le chemin et refuse un fichier absent ou d'extension non permise.
 * Le pont copie donc d'abord le fichier choisi dans le dossier média de l'application (`data/media`), puis
 * affecte ce chemin : le média reste disponible si l'original est déplacé ou supprimé.
 * `Post.mediaPath` du pont = chemin du fichier copié, ou "" sans média.
 */
class MediaEntity : TModel<MediaEntity>() {

    var file = FileField().extension(
        "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "tiff",
        "mp4", "mov", "avi", "mkv", "flv", "wmv", "webm",
    )
    var kind = EnumField(MediaKind.values()).default(MediaKind.PHOTO)

    @TMignore var file_ by file
    @TMignore var kind_ by kind

    companion object {
        val tms by lazy { Tms(MediaEntity::class) }
    }
}
