package ai.tambo.foundation.ngoma.ui

import ai.tambo.foundation.ngoma.bridge.tm.BridgeException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Identifiant de l'utilisateur connecté (0 si personne). Fourni par [NGomaShell] à partir de la session du pont de
 * compte : les écrans s'en servent pour reconnaître « mes » messages, « mes » vidéos, « mes » j'aime.
 */
internal val LocalMe = staticCompositionLocalOf<Int> { 0 }

/** Message d'erreur affiché en bas de l'écran. `id` distingue deux messages identiques qui se suivent. */
class Notice(val id: Long, val text: String)

/**
 * Les ponts signalent une règle refusée (saisie invalide, action interdite, élément disparu) par une
 * `BridgeException` au texte déjà prêt à lire. `Feedback` l'attrape et l'affiche : un refus ne fait jamais planter
 * l'application et ne laisse jamais un bouton bloqué.
 */
@Stable
class Feedback {
    var notice by mutableStateOf<Notice?>(null)
        private set
    private var counter = 0L

    fun show(text: String) {
        notice = Notice(++counter, text)
    }

    fun dismiss() {
        notice = null
    }

    /**
     * Appelle un pont (fonction non suspendue) hors du fil de l'interface, dans l'ordre des appels : un fichier vidéo
     * volumineux ou une base lente ne gèle pas la fenêtre, et deux messages envoyés coup sur coup arrivent dans le bon
     * ordre. Renvoie le résultat, ou `null` après avoir affiché l'erreur.
     */
    suspend fun <T : Any> attempt(block: () -> T): T? = attemptSuspend { withContext(actionsDispatcher) { block() } }

    /** Pareil pour une fonction `suspend` d'un pont (connexion, inscription, déconnexion, suppression de compte). */
    suspend fun <T : Any> attemptSuspend(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is BridgeException) e.printStackTrace()
            show(messageOf(e))
            null
        }

    companion object {
        const val GENERIC = "Une erreur est survenue. Réessayez."

        /** Le texte d'une erreur de règle métier ; jamais le détail technique d'une autre erreur. */
        fun messageOf(e: Exception): String = (e as? BridgeException)?.message?.takeIf { it.isNotBlank() } ?: GENERIC
    }
}

/** Un seul fil pour les écritures : l'ordre des actions de l'utilisateur est celui des écritures en base. */
private val actionsDispatcher = Executors
    .newSingleThreadExecutor { task -> Thread(task, "ngoma-actions").apply { isDaemon = true } }
    .asCoroutineDispatcher()

internal val LocalFeedback = staticCompositionLocalOf<Feedback> { error("Feedback non fourni : voir NGomaApp") }

/** Ce qu'un écran utilise pour lancer des actions : à obtenir avec [rememberActions]. */
@Stable
class Actions internal constructor(private val scope: CoroutineScope, private val feedback: Feedback) {

    /** Lance [block] et rend la main tout de suite ; l'écran réagit quand les listes du pont sont republiées. */
    fun launch(block: suspend CoroutineScope.() -> Unit) {
        scope.launch(block = block)
    }

    /** Appelle un pont sans attendre son résultat (le plus courant : envoyer, modifier, supprimer, aimer). */
    fun run(block: () -> Any) {
        scope.launch { feedback.attempt(block) }
    }

    suspend fun <T : Any> attempt(block: () -> T): T? = feedback.attempt(block)

    suspend fun <T : Any> attemptSuspend(block: suspend () -> T): T? = feedback.attemptSuspend(block)
}

@Composable
internal fun rememberActions(): Actions {
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current
    return remember(scope, feedback) { Actions(scope, feedback) }
}

/** Bandeau rouge en bas de l'écran : le dernier message d'erreur, qui disparaît seul après quelques secondes. */
@Composable
internal fun FeedbackBanner(feedback: Feedback, modifier: Modifier = Modifier) {
    val notice = feedback.notice ?: return
    LaunchedEffect(notice.id) {
        delay(6_000)
        if (feedback.notice?.id == notice.id) feedback.dismiss()
    }
    Row(
        modifier.padding(16.dp).widthIn(max = 560.dp).clip(RoundedCornerShape(12.dp)).background(NColors.Negative)
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(notice.text, color = Color.White, modifier = Modifier.weight(1f))
        TextButton(onClick = { feedback.dismiss() }) { Text("OK", color = Color.White) }
    }
}

/** Le dernier message d'erreur, à placer dans un dialogue : le voile d'un dialogue recouvre le bandeau du bas. */
@Composable
internal fun NoticeInline() {
    val notice = LocalFeedback.current.notice ?: return
    Text(notice.text, color = NColors.Negative, fontSize = 13.sp)
}
