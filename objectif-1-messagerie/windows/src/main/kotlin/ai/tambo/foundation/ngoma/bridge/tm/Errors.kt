package ai.tambo.foundation.ngoma.bridge.tm

/**
 * Erreur de règle métier signalée par un pont : élément introuvable, action interdite, saisie invalide.
 * Le message est en français et peut être affiché tel quel à l'utilisateur.
 */
open class BridgeException(message: String) : RuntimeException(message)

/** Erreur de compte : identifiant déjà pris, mot de passe incorrect, personne de connecté, saisie invalide. */
class AccountException(message: String) : BridgeException(message)
