package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.AccountBridge
import ai.tambo.foundation.ngoma.bridge.MessagingBridge
import ai.tambo.foundation.ngoma.bridge.VideoBridge
import ai.tambo.foundation.ngoma.bridge.tm.TmBridges
import ai.tambo.foundation.ngoma.ui.NGomaApp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

// Point de bascule mock -> TModeler : les écrans utilisent les ponts TModeler (modèles du paquet `models`).
// Pour revenir aux données de démonstration, remplacer par AccountBridgeMock(), MessagingBridgeMock() et VideoBridgeMock().
object Bridges {
    private val tm = TmBridges()
    val account: AccountBridge = tm.account
    val messaging: MessagingBridge = tm.messaging
    val video: VideoBridge = tm.video
}

fun main() {
    NGomaTm.start()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "NGoma",
            icon = painterResource("ngoma.png"),
            state = rememberWindowState(size = DpSize(1100.dp, 720.dp)),
        ) {
            NGomaApp(Bridges.account, Bridges.messaging, Bridges.video)
        }
    }
}
