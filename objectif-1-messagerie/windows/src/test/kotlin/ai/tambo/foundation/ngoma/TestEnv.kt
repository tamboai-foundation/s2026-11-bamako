package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.tm.TmBridges
import ai.tambo.foundation.ngoma.bridge.tm.TmClock
import ai.tambo.foundation.ngoma.bridge.tm.inData
import ai.tambo.foundation.ngoma.models.CommentLikeEntity
import ai.tambo.foundation.ngoma.models.ConversationEntity
import ai.tambo.foundation.ngoma.models.MediaEntity
import ai.tambo.foundation.ngoma.models.MembershipEntity
import ai.tambo.foundation.ngoma.models.MessageEntity
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.foundation.ngoma.models.PostCommentEntity
import ai.tambo.foundation.ngoma.models.PostEntity
import ai.tambo.foundation.ngoma.models.PostLikeEntity
import ai.tambo.foundation.ngoma.models.ReactionEntity
import ai.tambo.foundation.ngoma.models.SessionEntity
import ai.tambo.foundation.ngoma.models.UserEntity
import ai.tambo.tmodeler.ms.ext.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Environnement des tests de pont : une base SQLite temporaire démarrée une seule fois par processus (TModeler ne
 * se démarre qu'une fois), une horloge qui avance d'une milliseconde à chaque lecture (résultats déterministes, jamais
 * deux événements à la même milliseconde) et des identifiants de connexion uniques : les tests se partagent la base.
 *
 * Les tests qui comptent des lignes de toute la base (fil de publications, liste des personnes) partent d'une base
 * vide avec [reset] ; les autres s'isolent par des identifiants de connexion uniques ([login]).
 */
object TestEnv {
    /** Dossier temporaire des tests : la base et les fichiers médias. */
    val dir: File by lazy { Files.createTempDirectory("ngoma-test").toFile().also { it.deleteOnExit() } }
    private val started: Boolean by lazy {
        NGomaTm.start(dbDir = dir.path + File.separator, dbName = "test")
        true
    }
    private val tick = AtomicLong(1_000_000L)
    private val counter = AtomicInteger()

    /** Démarre la base si elle ne l'est pas encore. */
    fun ready() {
        check(started)
    }

    /** Nouvelle « session d'application » sur la base commune. */
    fun bridges(): TmBridges {
        ready()
        return TmBridges(clock = TmClock { tick.incrementAndGet() }, mediaDir = File(dir, "media"))
    }

    fun login(prefix: String): String = "$prefix${counter.incrementAndGet()}@test.local"

    /**
     * Vide toutes les tables, ligne à ligne (les enfants d'abord) : même appels que le code des ponts, sans dépendre
     * de `clear()` qui supprime puis recrée chaque table.
     */
    fun reset() {
        ready()
        inData {
            CommentLikeEntity.tms.all().toList().forEach { it.delete() }
            PostCommentEntity.tms.all().toList().forEach { it.delete() }
            PostLikeEntity.tms.all().toList().forEach { it.delete() }
            PostEntity.tms.all().toList().forEach { it.delete() }
            MediaEntity.tms.all().toList().forEach { it.delete() }
            ReactionEntity.tms.all().toList().forEach { it.delete() }
            MessageEntity.tms.all().toList().forEach { it.delete() }
            MembershipEntity.tms.all().toList().forEach { it.delete() }
            ConversationEntity.tms.all().toList().forEach { it.delete() }
            SessionEntity.tms.all().toList().forEach { it.delete() }
            UserEntity.tms.all().toList().forEach { it.delete() }
            Note.tms.all().toList().forEach { it.delete() }
        }
    }
}
