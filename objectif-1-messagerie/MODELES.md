# NGoma — modèles TModeler et ponts (sans interface)

Ce document décrit ce qui est ajouté sous `src/main/kotlin/ai/tambo/foundation/ngoma/` : les **modèles TModeler**
(`models/`) et les **trois ponts** `AccountBridge`, `MessagingBridge`, `VideoBridge` écrits à partir de ces modèles
(`bridge/tm/`).

**Périmètre.** Les ponts s'utilisent et se testent **sans interface**. Ils sont maintenant **branchés sur les écrans**
(`Main.kt`), et les écrans ont été adaptés pour que chaque module offre un CRUD complet (voir « CRUD par module »,
§4 bis). Le contrat `bridge/Bridges.kt` a gagné quatre méthodes de messagerie (`openDirect`, `createGroup`, `rename`,
`deleteConversation`) et `Conversation` un champ `group` (valeur par défaut : les mocks et les appels existants
continuent de compiler).

## 1. Schéma

```mermaid
erDiagram
    UserEntity ||--o| SessionEntity : "currentUser"
    UserEntity ||--o{ MembershipEntity : user
    ConversationEntity ||--o{ MembershipEntity : conversation
    ConversationEntity ||--o{ MessageEntity : conversation
    UserEntity ||--o{ MessageEntity : author
    MessageEntity ||--o{ ReactionEntity : message
    UserEntity ||--o{ ReactionEntity : user
    UserEntity ||--o{ PostEntity : author
    PostEntity }o--o| MediaEntity : media
    PostEntity ||--o{ PostLikeEntity : post
    UserEntity ||--o{ PostLikeEntity : user
    PostEntity ||--o{ PostCommentEntity : post
    UserEntity ||--o{ PostCommentEntity : author
    PostCommentEntity ||--o{ CommentLikeEntity : comment
    UserEntity ||--o{ CommentLikeEntity : user
```

`MessageEntity.replyToId` et `PostCommentEntity.parentId` sont des identifiants (entiers), pas des relations : voir §3.

## 2. Entités et attributs

Convention TModeler : champ `x`, valeur `x_`. Les temps sont des millisecondes epoch UTC (`Long`, comme `time` des
interfaces) ; 0 = absent pour les temps facultatifs.

| Entité | Attributs | Relations | Sert à |
|---|---|---|---|
| `UserEntity` | `identifier` (unique, non nul), `name`, `bio`, `passwordHash`, `createdAt`, `deletedAt` | — | `User`, `login`, `register` |
| `SessionEntity` | — | `currentUser` → User | `restoreSession` (survit au redémarrage) |
| `ConversationEntity` | `kind` (DIRECT/GROUP), `title`, `createdAt`, `lastActivityAt` (indexé) | `createdBy` → User | `Conversation`, tri par récence |
| `MembershipEntity` | `pairKey` (unique), `joinedAt`, `lastReadAt`, `pinned`, `muted`, `archived`, `hidden`, `clearedAt` | `user`, `conversation` | `unread`, `pinned`, `muted`, `archived` **par utilisateur** ; `hidden`/`clearedAt` : conversation supprimée de **ma** liste |
| `MessageEntity` | `text`, `createdAt`, `replyToId`, `editedAt`, `deletedAt` | `conversation`, `author` | `Message` |
| `ReactionEntity` | `emoji`, `pairKey` (unique) | `message`, `user` | `Message.reactions` |
| `MediaEntity` | `file` (`FileField`), `kind` (PHOTO/VIDEO) | — | `Post.mediaPath` |
| `PostEntity` | `caption`, `createdAt`, `editedAt` | `author`, `media` → Media (facultatif) | `Post` |
| `PostLikeEntity` | `pairKey` (unique) | `post`, `user` | `Post.likes` |
| `PostCommentEntity` | `text`, `createdAt`, `parentId`, `editedAt`, `deletedAt` | `post`, `author` | `PostComment` |
| `CommentLikeEntity` | `pairKey` (unique) | `comment`, `user` | `PostComment.likes` |

Le contrat expose des `Map` et des `Set` (`reactions`, `likes`) ; les ponts les reconstruisent en comptant les lignes
de `ReactionEntity`, `PostLikeEntity` et `CommentLikeEntity` (une ligne par utilisateur, donc on peut retirer son
« j'aime » ou sa réaction).

## 3. Choix de conception

- **Réponses par identifiant, pas par relation.** Une relation d'un modèle vers lui-même passe par l'initialisation
  des relations de TModeler, protégée contre la récursion (`ModelFieldGb.setupClassInfo`) ; son comportement au
  second niveau n'est pas documenté. `replyToId` / `parentId` évitent la question ; le pont vérifie que le message
  ou le commentaire visé appartient à la même conversation ou publication.
- **États par utilisateur dans `MembershipEntity`** (épinglé, sourdine, archivé, « lu jusqu'à ») : deux comptes sur le
  même poste ne se voient pas mutuellement ces réglages. Non lus = messages d'un autre auteur, non supprimés, avec
  `createdAt > lastReadAt`. Envoyer un message vaut lire.
- **Suppressions logiques** pour les messages et les commentaires (`deletedAt`, texte vidé) : l'interface affiche
  « Message supprimé » / « Commentaire supprimé » et garde les réponses. Un message supprimé perd ses réactions, un
  commentaire supprimé ses « j'aime ».
- **Suppression de compte** : publications (avec commentaires, « j'aime » et média), « j'aime » et réactions de la
  personne supprimés ; ses commentaires deviennent « supprimés » ; ses messages restent (auteur affiché
  « Utilisateur supprimé ») ; compte anonymisé (`identifier = supprime:<id>`), donc l'identifiant redevient libre.
- **Mot de passe** : PBKDF2-HMAC-SHA256, 120 000 itérations, sel aléatoire par utilisateur, comparaison à temps
  constant ; calcul hors du verrou des données. `SecureTextField` n'est pas utilisé (son `setValue` est vide dans les
  sources de la bibliothèque). Un identifiant inconnu et un mauvais mot de passe donnent le même message.
- **Médias** : `FileField` ne copie pas le fichier, il mémorise le chemin et refuse un fichier absent ou d'extension
  non permise. Le pont copie donc le fichier choisi dans `data/media/` puis référence la copie ; le fichier d'origine
  n'est jamais touché, et seule la copie est supprimée avec la publication.
- **Pas de cascade de la base** : `ON DELETE CASCADE` est écrit dans le schéma mais le pilote SQLite JVM n'active
  probablement pas les clés étrangères. Les ponts suppriment eux-mêmes les dépendants, dans l'ordre (dépendants
  d'abord).
- **Session** : `SessionEntity` est vidée ligne à ligne (`delete()`), pas avec `clear()` qui supprime puis recrée toute
  la table.

## 4. Comportement des ponts

Les ponts se créent avec `TmBridges` après `NGomaTm.start()` :

```kotlin
NGomaTm.start()
val bridges = TmBridges()            // account, messaging, video
runBlocking { bridges.account.register("Awa Traoré", "awa@mail.com", "secret123") }
bridges.messaging.createConversation("Kofi Mensah")
```

- **Erreurs.** Une saisie ou une action invalide lève `BridgeException` ; les erreurs de compte lèvent
  `AccountException` (sous-classe). Les messages sont en français, prêts à afficher, et **rien n'est modifié** quand
  une règle échoue. Sans utilisateur connecté, toute action lève `AccountException`.
- **Listes à jour.** Chaque écriture relit la base dans le même bloc de données, puis republie `conversations`,
  `messages(id)`, `posts`, `comments(id)`, `user`, `users` : un `StateFlow` observé se met à jour tout seul.
  `lastMessage(id)` se lit dans la dernière version publiée.
- **Créer une conversation.** `openDirect(userId)` (directe, par identifiant : retrouvée si elle existe) et
  `createGroup(title, memberIds)` sont dans l'interface et utilisées par l'écran. `createConversation(title)` est
  conservée : si le titre est le nom d'une autre personne, ouvre ou crée la conversation directe avec elle ; sinon crée
  un groupe de ce nom dont vous êtes le seul membre.
- **Renommer** (`rename`) : groupes seulement, par tout membre ; nom vide ou conversation directe refusés.
- **Supprimer une conversation** (`deleteConversation`) : **pour soi**. La conversation sort de ma liste et mon
  historique antérieur n'est plus montré (`hidden = true`, `clearedAt = maintenant`) ; les autres membres ne voient rien
  changer. Un message plus récent la fait réapparaître, sans l'ancien historique ; `openDirect` ou un envoi la remet
  aussi dans la liste. Quand **plus personne** ne peut rien voir (tous les membres, hors comptes supprimés, l'ont
  supprimée et aucun message n'est postérieur à la plus ancienne suppression : `Views.isAbandoned`), la conversation,
  ses messages, leurs réactions et les appartenances sont effacés pour de bon.
- **Verrou des données.** TModeler sérialise les accès par un verrou **non réentrant** : jamais d'`inData` imbriqué.
  Les fonctions qui touchent aux données sont déclarées `context(TmsScope)` ; leur appelant ouvre le bloc.
- **Volumes.** À chaque écriture le pont relit les tables concernées en entier (`Rows.kt`). C'est adapté à une
  messagerie locale ; pour de gros volumes, c'est dans `Rows.kt` qu'il faudra filtrer ou paginer.

**Branché dans l'application.** L'objet `Bridges` de `Main.kt` est :

```kotlin
object Bridges {
    private val tm = TmBridges()
    val account: AccountBridge = tm.account
    val messaging: MessagingBridge = tm.messaging
    val video: VideoBridge = tm.video
}
```

`NGomaTm.start()` crée **les tables de tous les modèles** (`tms.commit()` pour chacun) ; `DB_VERSION` passe à **3**
(ajout de `hidden` et `clearedAt` sur `MembershipEntity`) : la base repart de zéro.

### 4 bis. CRUD par module (méthode du pont → écran)

| Module / entité | Créer | Lire | Modifier | Supprimer |
|---|---|---|---|---|
| Utilisateur | `register` (Inscription) | `user`, `users`, `login`, `restoreSession` (Personnes, Profil) | `updateProfile` (Profil) | `deleteAccount` (Profil, confirmation) |
| Conversation | `openDirect`, `createGroup` (« + Nouveau », « Écrire un message ») | `conversations` (liste, filtres) | `rename`, `setPinned`, `setMuted`, `setArchived`, `markRead` | `deleteConversation` (menu ⋮, confirmation) |
| Message | `send` (avec réponse) | `messages(id)`, `lastMessage` | `edit`, `react` | `delete` |
| Publication | `publish` | `posts` | `editPost`, `toggleLike` | `removePost` (confirmation) |
| Commentaire | `addComment` (avec réponse) | `comments(id)` | `editComment`, `toggleCommentLike` | `removeComment` |

**Côté écrans.** `ui/Feedback.kt` regroupe : l'utilisateur de la session (`LocalMe`, fourni par `NGomaShell` à partir de
`account.user`), l'exécution des appels de pont **hors du fil de l'interface et dans l'ordre** (`Actions.run/attempt`,
un seul fil d'écriture : une grosse vidéo ne gèle pas la fenêtre, deux messages envoyés coup sur coup restent dans
l'ordre) et l'affichage des refus (`BridgeException` : son message ; toute autre erreur : texte générique, détail dans la
console). Dans une fenêtre qui reste ouverte après un refus (publier, modifier une légende, renommer), le message
s'affiche aussi dans la fenêtre : le voile d'un dialogue recouvre le bandeau du bas.

## 5. Tests

`gradlew.bat test`, sans interface, sur une base SQLite temporaire.

**Tests ajoutés avec le branchement** (`src/test/`, 19 scénarios) :

| Fichier | Couvre |
|---|---|
| `bridge/tm/ViewsTest` | titres direct/groupe, conversation supprimée absente puis de retour avec un message plus récent, historique effacé, `isAbandoned` (dont comptes supprimés) |
| `bridge/tm/ConversationCrudTest` | `openDirect` (créer, retrouver, refus), `createGroup`, `rename` (refus), suppression pour soi, retour de la conversation, purge de la base quand tout le monde l'a supprimée, message postérieur qui l'empêche |
| `bridge/MessagingBridgeMockTest` | le mode démonstration suit le même contrat |
| `TestEnv` | base temporaire démarrée une fois par processus, horloge déterministe, identifiants uniques |

**Tests décrits dans les versions précédentes de ce document** (`AccountBridgeTest`, `MessagingBridgeTest`,
`VideoBridgeTest`, `EndToEndTest`, « 43 scénarios ») : **ils ne figurent pas dans l'archive reçue** (aucun dossier
`src/test`, ni fichier d'intégration continue). Le tableau ci-dessous reste valable s'ils existent dans votre dépôt.

| Fichier | Couvre |
|---|---|
| `AccountBridgeTest` | inscription, validations, identifiant unique, mot de passe jamais en clair, connexion, session après redémarrage, profil, suppression de compte |
| `MessagingBridgeTest` | conversation directe / groupe, envoi, réponse, modification, suppression, droits, non lus par personne, réactions, réglages par personne, tri, persistance |
| `VideoBridgeTest` | publication (légende, photo, vidéo), copie du média, publication invalide sans résidu, j'aime, commentaires et réponses, suppression en cascade, persistance |
| `EndToEndTest` | une journée complète sur un poste : deux comptes, messages, publications, redémarrage, suppression de compte |

## 6. Ce qui a été vérifié, et ce qui ne l'a pas été

**Vérifié.** Les 43 scénarios passent (compilateur Kotlin 2.0.21, langage 1.9, `-Xcontext-receivers`) contre un
**simulateur** de l'API TModeler écrit à partir des sources de la bibliothèque (tables, clés locales, unicité, non
nul, relations stockées en identifiants, copies indépendantes à la lecture, verrou non réentrant). Trois défauts
injectés volontairement (cascade oubliée, droit d'édition retiré, non lus mal comptés) sont chacun détectés par un
test. Les modèles passent le contrôle statique contre les sources de TModeler (12 modèles, 53 champs, 0 problème).

**Vérifié lors du branchement des écrans.** Même méthode, avec un nouveau simulateur TModeler écrit pour l'occasion
(les anciens tests ne sont pas dans l'archive) et des **signatures Compose typées** (portées `RowScope`, `ColumnScope`,
`BoxScope`, `LazyItemScope`) : **tout le projet, écrans et `Main.kt` compris, compile avec 0 erreur** (Kotlin 2.0.21,
langage et API 1.9, `-Xcontext-receivers`) ; les 19 tests ci-dessus passent ; trois défauts injectés volontairement
(conversation supprimée toujours listée, purge jamais déclenchée, conversation non ré-affichée par `openDirect`) sont
chacun détectés ; un parcours de bout en bout (inscription, profil, publication, légende, commentaires et réponses,
j'aime, suppressions, suppression du compte, identifiant libéré) et le comportement de `Feedback` (refus affiché sans
exception, erreur technique masquée, 20 envois lancés en rafale restent dans l'ordre) passent.

**Non vérifié (ce qui reste).** Les écrans n'ont **jamais été affichés** : ni Gradle, ni Compose Desktop, ni TModeler ne
sont téléchargeables depuis l'environnement de travail (Maven Central, Google Maven et le portail Gradle y sont
bloqués). Le contrôle de compilation des écrans s'appuie sur des signatures Compose écrites de mémoire pour les seuls
éléments utilisés ; il ne vérifie ni les règles du compilateur Compose, ni le rendu, ni la mise en page. Les dialogues
(nouvelle conversation, renommer, suppressions) sont donc à essayer à la main une fois.

Le simulateur reflète ma lecture de l'API, pas la bibliothèque elle-même : Maven Central n'était
pas accessible depuis l'environnement de travail, donc `co.tamboai:TModeler:1.0.1` n'a pas pu être résolue, ni le
projet compilé avec Gradle. Les mêmes tests s'exécutent sans changement sur la vraie bibliothèque : **le premier
`gradlew.bat test` est la vérification qui compte** (le fichier d'intégration continue fourni le lance sur Windows).
Points à surveiller à ce premier lancement :
- `.accept(Note().clazz().getPackage())` enregistre-t-il bien tous les modèles du paquet `models` ?
- lecture d'une relation facultative (`post.media.available()`) et affectation d'un `FileField` depuis un `TFile`.
- durée des relectures complètes si les volumes grossissent.

## 7. Constats sur l'interface d'origine — tous traités

1. `ME = 1` codé en dur (`ui/Shell.kt`) et `authorId == 1` (`ui/App.kt`) : remplacés par `LocalMe`, l'identifiant de
   l'utilisateur de la session (`account.user`).
2. L'écran de connexion n'attrapait pas les erreurs (bouton désactivé pour toujours après un mot de passe incorrect) :
   le message de l'`AccountException` s'affiche sous le formulaire et le bouton se réactive. Une session illisible au
   démarrage renvoie à la connexion au lieu de rester sur l'écran de chargement.
3. Le texte « Mode démo : tout identifiant est accepté. » est supprimé ; la règle des 6 caractères est indiquée à
   l'inscription.
4. « Écrire un message » retrouvait la conversation par le **nom** : elle passe maintenant par l'**identifiant**
   (`openDirect(userId)`).
5. Trouvés en branchant : tout appel de pont qui lève une exception faisait planter l'écran (désormais `Feedback`) ;
   la dernière ligne d'une conversation en tête de liste ne se rafraîchissait pas à l'arrivée d'un message (la ligne lit
   maintenant le flux des messages) ; la publication d'une grosse vidéo gelait la fenêtre (copie hors du fil de
   l'interface) ; l'auteur d'un message n'était pas nommé dans un groupe ; « Enregistrer » restait « Enregistré ✓ »
   après une nouvelle modification du profil.

## 8. Écarté volontairement

Fils de discussion, sondages, appels, indicateur de frappe, présence, chiffrement, rôles et invitations, historique
des modifications, avatars, notifications ciblées : aucun n'est dans les interfaces ni dans les écrans.
