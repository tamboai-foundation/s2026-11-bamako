# NGoma — Windows (Compose Desktop + TModeler)

Projet de départ Foundation. Package : `ai.tambo.foundation.ngoma`. Charte rouge (`#E0262D`).

## Lancer
```
gradlew.bat run
```
JDK 21 requis.

## Écrans (Module 1 SI) — CRUD complet, branché sur les modèles TModeler
Barre d'onglets à gauche : **Messages**, **Vidéos**, **Personnes**, **Profil**. L'application utilise les ponts TModeler
(`Main.kt`) : tout ce qui est fait à l'écran est enregistré dans la base SQLite (`./data/`).

| Module | Créer | Lire | Modifier | Supprimer |
|---|---|---|---|---|
| **1. Utilisateurs** | Inscription | Personnes (liste, recherche, détail), Profil | Profil : nom, description | Profil : supprimer mon compte (confirmation) |
| **2. Conversations** | « + Nouveau » (une personne = conversation directe, plusieurs = groupe nommé) ; « Écrire un message » depuis Personnes | Liste (recherche, filtres), non lus | Épingler, sourdine, archiver, **renommer un groupe** | **Supprimer la conversation** (de ma liste, avec mon historique ; les autres la gardent) |
| **2. Messages** | Envoyer, répondre | Fil de la conversation (auteur affiché dans un groupe) | Modifier ses messages, réagir | Supprimer ses messages |
| **3. Publications** | Publier (photo ou vidéo facultatives + légende ; légende seule acceptée) | Fil page par page, « Mes vidéos » | Modifier la légende, j'aime | Supprimer (confirmation) |
| **3. Commentaires** | Commenter, répondre | Sous chaque publication | Modifier le sien, aimer | Supprimer le sien |

### Règles métier (appliquées par les ponts, pas seulement par les boutons)
- **Seul l'auteur modifie ou supprime** son message, sa publication, son commentaire. Les autres membres peuvent
  réagir, aimer, répondre, commenter.
- Une conversation n'est visible et utilisable que par **ses membres** (lire, écrire, réagir, régler, renommer, supprimer).
- Une seule conversation directe par paire de personnes ; pas de conversation avec soi-même, un inconnu ou un compte
  supprimé ; on ne peut plus écrire à un compte supprimé. Un groupe se renomme par tout membre.
- **Supprimer une conversation** la retire de **ma** liste avec mon historique ; les autres la gardent. Quand plus
  personne ne peut la voir, elle est effacée de la base (y compris quand un compte supprimé était le dernier à la voir).
- Compte : identifiant unique (casse et espaces ignorés), mot de passe de 6 caractères au moins, jamais stocké en clair.
- Publication : une légende ou un média au moins. Commentaires : une réponse se rattache toujours au commentaire racine.

Un refus d'un pont (mot de passe incorrect, format non pris en charge, légende vide, élément disparu…) s'affiche à
l'écran, sous le formulaire de connexion ou dans un bandeau rouge, au lieu de faire planter l'application. La lecture de
la vidéo n'est pas incluse (aucun lecteur dans Compose Desktop) : à ajouter avec la bibliothèque de votre choix sur
`Post.mediaPath`.

## Mocks (mode démonstration)
`src/main/kotlin/ai/tambo/foundation/ngoma/bridge/Bridges.kt` : interfaces `AccountBridge`, `MessagingBridge` et `VideoBridge`, avec leurs mocks (tout identifiant est accepté).
Le point de bascule est l'objet `Bridges` dans `Main.kt` : il pointe sur `TmBridges()`. Pour revenir aux données de
démonstration, y mettre `AccountBridgeMock()`, `MessagingBridgeMock()` et `VideoBridgeMock()`.

## TModeler
- `co.tamboai:TModeler:1.0.1` (Maven Central).
- Init : `NGomaTm.kt` (`DB_VERSION` : l'incrémenter repart d'une base vide ; version 3 : suppression d'une conversation « pour soi »).
- Exemple de modèle : `models/Note.kt`.

## Ponts TModeler
Les modèles (`models/`) et les trois ponts TModeler (`bridge/tm/`, point d'entrée `TmBridges`) implémentent les
interfaces de `Bridges.kt` ; `Main.kt` les branche sur les écrans. `NGomaTm.start()` crée les tables de tous les modèles.
```
gradlew.bat test
```
lance les 72 scénarios des ponts (sans interface). Détails, choix de conception, vérifications faites et limites : `MODELES.md`.
