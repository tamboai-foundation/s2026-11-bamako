package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.base.TF
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.ms.Tms

/**
 * Appartenance d'un utilisateur à une conversation + SES réglages sur cette conversation.
 *
 * Porte `pinned`, `muted`, `archived` et le « lu jusqu'à » du pont `Conversation`.
 * Non lus = messages de la conversation, écrits par un autre, non supprimés, avec `createdAt > lastReadAt`.
 * `markRead(conversationId)` = `lastReadAt = maintenant`.
 * `deleteConversation(conversationId)` = `hidden = true` et `clearedAt = maintenant` : la conversation quitte la liste
 * de CET utilisateur et son historique antérieur à `clearedAt` ne lui est plus montré ; les autres membres ne
 * voient rien changer. Un message plus récent la fait réapparaître. Quand tous les membres l'ont supprimée, le pont
 * efface réellement la conversation, ses messages et ses réactions.
 *
 * Unicité (utilisateur, conversation) : T-Modeler n'a pas d'unicité composite, d'où [pairKey].
 */
class MembershipEntity : TModel<MembershipEntity>() {

    var user = ModelField(UserEntity::class).onDelete(TF.CASCADE)
    var conversation = ModelField(ConversationEntity::class).onDelete(TF.CASCADE)

    /** « <_id conversation>:<_id utilisateur> », posée par le pont. */
    var pairKey = TextField().unique().notNull()

    var joinedAt = IntField().default(0)
    var lastReadAt = IntField().default(0)

    var pinned = BoolField().default(false)
    var muted = BoolField().default(false)
    var archived = BoolField().default(false)

    /** Supprimée de ma liste (voir plus haut). Remis à faux quand j'ouvre ou j'écris à nouveau dans la conversation. */
    var hidden = BoolField().default(false)

    /** Les messages créés avant cet instant ne sont plus montrés à cet utilisateur (0 = aucun effacement). */
    var clearedAt = IntField().default(0)

    @TMignore var user_ by user
    @TMignore var conversation_ by conversation
    @TMignore var pairKey_ by pairKey
    @TMignore var joinedAt_ by joinedAt
    @TMignore var lastReadAt_ by lastReadAt
    @TMignore var pinned_ by pinned
    @TMignore var muted_ by muted
    @TMignore var archived_ by archived
    @TMignore var hidden_ by hidden
    @TMignore var clearedAt_ by clearedAt

    companion object {
        val tms by lazy { Tms(MembershipEntity::class) }
    }
}
