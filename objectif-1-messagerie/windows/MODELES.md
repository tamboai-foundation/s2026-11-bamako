# NGoma — modèles TModeler et ponts (sans interface)

Ce document décrit ce qui est ajouté sous `src/main/kotlin/ai/tambo/foundation/ngoma/` : les **modèles TModeler**
(`models/`) et les **trois ponts** `AccountBridge`, `MessagingBridge`, `VideoBridge` écrits à partir de ces modèles
(`bridge/tm/`).

**Périmètre.** L'interface de référence n'est pas modifiée : `ui/`, `Main.kt` et `bridge/Bridges.kt` (interfaces et
mocks) sont identiques au dépôt. Les ponts s'utilisent et se testent **sans interface** ; ils implémentent les
interfaces existantes telles quelles.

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
| `MembershipEntity` | `pairKey` (unique), `joinedAt`, `lastReadAt`, `pinned`, `muted`, `archived` | `user`, `conversation` | `unread`, `pinned`, `muted`, `archived` **par utilisateur** |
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
- **Nouveautés utiles hors interface actuelle** : `TmMessagingBridge.openDirect(userId)` et
  `createGroup(title, memberIds)`. `createConversation(title)` (seule méthode que l'écran actuel appelle) : si le
  titre est le nom d'une autre personne, ouvre ou crée la conversation directe avec elle ; sinon crée un groupe de ce
  nom dont vous êtes le seul membre.
- **Verrou des données.** TModeler sérialise les accès par un verrou **non réentrant** : jamais d'`inData` imbriqué.
  Les fonctions qui touchent aux données sont déclarées `context(TmsScope)` ; leur appelant ouvre le bloc.
- **Volumes.** À chaque écriture le pont relit les tables concernées en entier (`Rows.kt`). C'est adapté à une
  messagerie locale ; pour de gros volumes, c'est dans `Rows.kt` qu'il faudra filtrer ou paginer.

Pour brancher les ponts dans l'application (non appliqué ici, puisque `Main.kt` appartient à l'interface de référence),
l'objet `Bridges` de `Main.kt` deviendrait :

```kotlin
object Bridges {
    private val tm = TmBridges()
    val account: AccountBridge = tm.account
    val messaging: MessagingBridge = tm.messaging
    val video: VideoBridge = tm.video
}
```

`NGomaTm.start()` crée désormais **les tables de tous les modèles** (`tms.commit()` pour chacun) ; `DB_VERSION`
passe à 2 : la base repart de zéro.

## 5. Tests

`gradlew.bat test` : 43 scénarios, sans interface, sur une base SQLite temporaire.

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

**Non vérifié.** Le simulateur reflète ma lecture de l'API, pas la bibliothèque elle-même : Maven Central n'était
pas accessible depuis l'environnement de travail, donc `co.tamboai:TModeler:1.0.1` n'a pas pu être résolue, ni le
projet compilé avec Gradle. Les mêmes tests s'exécutent sans changement sur la vraie bibliothèque : **le premier
`gradlew.bat test` est la vérification qui compte** (le fichier d'intégration continue fourni le lance sur Windows).
Points à surveiller à ce premier lancement :
- `.accept(Note().clazz().getPackage())` enregistre-t-il bien tous les modèles du paquet `models` ?
- lecture d'une relation facultative (`post.media.available()`) et affectation d'un `FileField` depuis un `TFile`.
- durée des relectures complètes si les volumes grossissent.

## 7. Constats sur l'interface actuelle (non modifiée)

Relevés en lisant `ui/` ; à traiter quand le travail sur l'interface sera ouvert. Ils ne gênent pas les ponts, mais
l'application lancée avec les ponts TModeler les rencontrerait :

1. `ME = 1` est codé en dur (`ui/Shell.kt`) et `authorId == 1` aussi (`ui/App.kt`, écran de conversation) : seul le
   compte dont l'identifiant est 1 verrait ses messages, ses « j'aime » et « Mes vidéos » comme les siens. Remplaçable
   par `account.user.value?.id`.
2. L'écran de connexion n'attrape pas les erreurs : après un mot de passe incorrect, le bouton reste désactivé. Il
   faudrait afficher le message d'`AccountException`.
3. Le texte « Mode démo : tout identifiant est accepté. » n'est plus vrai avec les ponts TModeler.
4. « Écrire un message » retrouve la conversation par le **nom** de la personne : deux personnes de même nom se
   confondent. `openDirect(userId)` est prêt pour une version par identifiant.

## 8. Écarté volontairement

Fils de discussion, sondages, appels, indicateur de frappe, présence, chiffrement, rôles et invitations, historique
des modifications, avatars, notifications ciblées : aucun n'est dans les interfaces ni dans les écrans.
