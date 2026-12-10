package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.tmodeler.scheduler.TmsScope
import java.io.File

/** État partagé par les trois ponts : qui est connecté, l'horloge, le dossier des médias. */
internal class TmCore(val clock: TmClock, val media: MediaFiles) {

    /** `_id_` de l'utilisateur connecté, 0 si personne. Modifié uniquement dans un bloc de données. */
    @Volatile
    var me: Long = 0L

    lateinit var account: TmAccountBridge
    lateinit var messaging: TmMessagingBridge
    lateinit var video: TmVideoBridge

    fun requireMe(): Long = me.takeIf { it > 0 } ?: throw AccountException("Aucun utilisateur connecté.")

    /** Relit la base et republie ce que chaque pont expose. À appeler dans le bloc de données qui vient d'écrire. */
    context(TmsScope)
    fun refreshAll() {
        account.refresh()
        messaging.refresh()
        video.refresh()
    }
}

/**
 * Les trois ponts TModeler, branchés sur la base démarrée par `NGomaTm.start()`.
 *
 * ```
 * NGomaTm.start()
 * val bridges = TmBridges()
 * bridges.account    // AccountBridge
 * bridges.messaging  // MessagingBridge
 * bridges.video      // VideoBridge
 * ```
 * Un `TmBridges` = une session d'application. Pour simuler un redémarrage sur la même base, en créer un nouveau
 * puis appeler `account.restoreSession()`.
 *
 * @param clock source de l'heure (remplaçable dans les tests).
 * @param mediaDir dossier où sont copiés les photos et vidéos publiées.
 */
class TmBridges(
    clock: TmClock = TmClock.SYSTEM,
    mediaDir: File = File("./data/media"),
) {
    private val core = TmCore(clock, MediaFiles(mediaDir))

    val account: TmAccountBridge = TmAccountBridge(core)
    val messaging: TmMessagingBridge = TmMessagingBridge(core)
    val video: TmVideoBridge = TmVideoBridge(core)

    init {
        core.account = account
        core.messaging = messaging
        core.video = video
    }
}
