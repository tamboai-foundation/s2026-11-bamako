package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.models.MediaKind
import java.io.File
import java.nio.file.Files
import java.util.Locale
import java.util.UUID

/**
 * Fichiers médias de l'application. Le fichier choisi par l'utilisateur est COPIÉ dans [dir] avant d'être
 * référencé par un `MediaEntity` : la publication ne dépend pas de l'emplacement d'origine.
 * Les extensions doivent rester identiques à la liste de `MediaEntity.file`.
 */
internal class MediaFiles(private val dir: File) {

    class Imported(val file: File, val kind: MediaKind)

    fun import(source: File): Imported {
        if (!source.isFile) throw BridgeException("Fichier introuvable : ${source.name}")
        val ext = source.extension.lowercase(Locale.ROOT)
        val kind = when (ext) {
            in PHOTO -> MediaKind.PHOTO
            in VIDEO -> MediaKind.VIDEO
            else -> throw BridgeException("Format non pris en charge : .$ext")
        }
        dir.mkdirs()
        val target = File(dir, "${UUID.randomUUID()}.$ext")
        Files.copy(source.toPath(), target.toPath())
        return Imported(target.absoluteFile, kind)
    }

    /** Supprime le fichier seulement s'il se trouve dans [dir] : on ne touche jamais aux fichiers de l'utilisateur. */
    fun removeIfOwned(path: String) {
        if (path.isBlank()) return
        val file = File(path)
        if (file.exists() && file.canonicalFile.parentFile == dir.canonicalFile) file.delete()
    }

    companion object {
        val PHOTO = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "tiff")
        val VIDEO = setOf("mp4", "mov", "avi", "mkv", "flv", "wmv", "webm")
    }
}
