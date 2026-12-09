package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.tm.TmBridges
import ai.tambo.foundation.ngoma.bridge.tm.TmClock
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Environnement des tests de pont : une base SQLite temporaire démarrée une seule fois par processus (TModeler ne
 * se démarre qu'une fois), une horloge qui avance d'une milliseconde à chaque lecture (résultats déterministes, jamais
 * deux événements à la même milliseconde) et des identifiants de connexion uniques : les tests se partagent la base.
 */
object TestEnv {
    private val dir: File by lazy { Files.createTempDirectory("ngoma-test").toFile().also { it.deleteOnExit() } }
    private val started: Boolean by lazy {
        NGomaTm.start(dbDir = dir.path + File.separator, dbName = "test")
        true
    }
    private val tick = AtomicLong(1_000_000L)
    private val counter = AtomicInteger()

    /** Nouvelle « session d'application » sur la base commune. */
    fun bridges(): TmBridges {
        check(started)
        return TmBridges(clock = TmClock { tick.incrementAndGet() }, mediaDir = File(dir, "media"))
    }

    fun login(prefix: String): String = "$prefix${counter.incrementAndGet()}@test.local"
}
