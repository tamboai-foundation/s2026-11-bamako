package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.coroutines.runBlocking

/*
 * Accès aux données. Toute opération sur les modèles (`save`, `delete`, `Tms.all`, requêtes...) exige le « contexte
 * de données » `TmsScope`, fourni par `TGate`. Les verrous de TGate ne sont PAS réentrants : ne jamais appeler
 * `inData` / `inDataSuspend` depuis un bloc de données ; une fonction qui a besoin des données se déclare
 * `context(TmsScope)` et c'est son appelant qui ouvre le bloc.
 *
 * Fonctions au niveau du fichier (et non dans un `object`) pour éviter un interblocage d'initialisation de classe
 * entre le thread appelant et le thread de données.
 */

/** Exécute [block] dans le contexte de données et ATTEND le résultat (appels non suspendus des ponts). */
internal fun <R> inData(block: suspend context(TmsScope) () -> R): R = runBlocking {
    TGate.dataResult { relay(block) }
}

/** Même chose, sans bloquer le thread appelant (fonctions `suspend` des ponts). */
internal suspend fun <R> inDataSuspend(block: suspend context(TmsScope) () -> R): R =
    TGate.dataResult { relay(block) }

context(TmsScope)
private suspend fun <R> relay(block: suspend context(TmsScope) () -> R): R = block(this@TmsScope)
