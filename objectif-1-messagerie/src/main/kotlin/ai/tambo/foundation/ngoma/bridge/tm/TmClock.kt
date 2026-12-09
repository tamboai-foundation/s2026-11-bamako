package ai.tambo.foundation.ngoma.bridge.tm

/** Source de l'heure des ponts, en millisecondes epoch UTC. Remplaçable pour obtenir des tests déterministes. */
fun interface TmClock {
    fun now(): Long

    companion object {
        val SYSTEM = TmClock { System.currentTimeMillis() }
    }
}
