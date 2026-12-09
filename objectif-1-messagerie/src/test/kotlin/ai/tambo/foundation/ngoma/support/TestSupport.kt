package ai.tambo.foundation.ngoma.support

import ai.tambo.foundation.ngoma.TestEnv
import ai.tambo.foundation.ngoma.bridge.tm.TmBridges
import ai.tambo.foundation.ngoma.bridge.tm.TmClock
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.BeforeTest

/** Horloge déterministe : chaque lecture avance de [step] ms, donc deux événements n'ont jamais la même heure. */
class FakeClock(private var now: Long = 1_700_000_000_000L, private val step: Long = 10L) : TmClock {
    override fun now(): Long {
        val t = now
        now += step
        return t
    }
}

/** Appelle une fonction `suspend` d'un pont depuis un test. */
fun <T> sync(block: suspend () -> T): T = runBlocking { block() }

const val PWD = "secret123"

abstract class NGomaTest {
    protected lateinit var mediaDir: File

    @BeforeTest
    fun prepare() {
        TestEnv.reset()
        mediaDir = Files.createTempDirectory(TestEnv.dir.toPath(), "media").toFile()
    }

    /** Une « session d'application » neuve sur la même base. */
    protected fun bridges(): TmBridges = TmBridges(FakeClock(), mediaDir)

    /** Un fichier à publier, hors du dossier média de l'application. */
    protected fun userFile(name: String, content: ByteArray = byteArrayOf(1, 2, 3)): File =
        File(TestEnv.dir, name).also { it.writeBytes(content) }
}
