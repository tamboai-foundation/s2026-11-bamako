package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Conversation, commune à tous ses membres.
 *
 * Pont : `bridge.Conversation(id, title, unread, pinned, muted, archived)`.
 * `unread`, `pinned`, `muted`, `archived` sont des états PAR UTILISATEUR : ils vivent dans [MembershipEntity].
 *
 * Pour une conversation DIRECT, `title` reste vide : le pont affiche le nom de l'autre membre.
 */
class ConversationEntity : TModel<ConversationEntity>() {

    var kind = EnumField(ConversationKind.values()).default(ConversationKind.GROUP)
    var title = TextField().default("")
    var createdBy = ModelField(UserEntity::class)
    var createdAt = IntField().default(0)

    /** Heure du dernier message : sert au tri « plus récent en premier ». */
    var lastActivityAt = IntField().default(0).indexed()

    @TMignore var kind_ by kind
    @TMignore var title_ by title
    @TMignore var createdBy_ by createdBy
    @TMignore var createdAt_ by createdAt
    @TMignore var lastActivityAt_ by lastActivityAt

    companion object {
        val tms by lazy { Tms(ConversationEntity::class) }
    }
}
