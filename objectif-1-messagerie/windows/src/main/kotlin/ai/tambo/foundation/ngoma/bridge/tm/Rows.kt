package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.models.CommentLikeEntity
import ai.tambo.foundation.ngoma.models.ConversationEntity
import ai.tambo.foundation.ngoma.models.ConversationKind
import ai.tambo.foundation.ngoma.models.MembershipEntity
import ai.tambo.foundation.ngoma.models.MessageEntity
import ai.tambo.foundation.ngoma.models.PostCommentEntity
import ai.tambo.foundation.ngoma.models.PostEntity
import ai.tambo.foundation.ngoma.models.PostLikeEntity
import ai.tambo.foundation.ngoma.models.ReactionEntity
import ai.tambo.foundation.ngoma.models.UserEntity
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.scheduler.TmsScope

/*
 * Lignes « à plat » lues dans TModeler : des valeurs simples, sans lien avec la base. Les ponts les lisent en un
 * seul bloc de données, puis `Views` en tire ce que l'interface affiche (sans toucher à la base). Les volumes d'une
 * messagerie locale sont modestes ; si besoin, c'est ici qu'on ajoutera des filtres ou de la pagination.
 */

internal data class UserRow(val id: Long, val name: String, val bio: String, val createdAt: Long, val deletedAt: Long)

internal data class ConvRow(val id: Long, val kind: ConversationKind, val title: String, val lastActivityAt: Long)

internal data class MemberRow(
    val id: Long, val convId: Long, val userId: Long, val lastReadAt: Long,
    val pinned: Boolean, val muted: Boolean, val archived: Boolean,
    /** Conversation supprimée de la liste de ce membre ; ses messages antérieurs à [clearedAt] ne lui sont plus montrés. */
    val hidden: Boolean = false, val clearedAt: Long = 0L,
)

internal data class MsgRow(
    val id: Long, val convId: Long, val authorId: Long, val text: String, val createdAt: Long,
    val replyToId: Long, val editedAt: Long, val deletedAt: Long,
)

internal data class ReactRow(val id: Long, val messageId: Long, val userId: Long, val emoji: String)

internal data class PostRow(
    val id: Long, val authorId: Long, val caption: String, val mediaPath: String, val createdAt: Long, val editedAt: Long,
)

internal data class PostLikeRow(val postId: Long, val userId: Long)

internal data class CommentRow(
    val id: Long, val postId: Long, val authorId: Long, val text: String, val createdAt: Long,
    val parentId: Long, val editedAt: Long, val deletedAt: Long,
)

internal data class CommentLikeRow(val commentId: Long, val userId: Long)

context(TmsScope)
internal fun readUsers(): List<UserRow> =
    UserEntity.tms.all().map { UserRow(it._id_, it.name_, it.bio_, it.createdAt_, it.deletedAt_) }

context(TmsScope)
internal fun readConversations(): List<ConvRow> =
    ConversationEntity.tms.all().map { ConvRow(it._id_, it.kind_, it.title_, it.lastActivityAt_) }

context(TmsScope)
internal fun readMembers(): List<MemberRow> = MembershipEntity.tms.all().map {
    MemberRow(
        it._id_, it.conversation_._id_, it.user_._id_, it.lastReadAt_, it.pinned_, it.muted_, it.archived_,
        it.hidden_, it.clearedAt_,
    )
}

context(TmsScope)
internal fun readMessages(): List<MsgRow> = MessageEntity.tms.all().map {
    MsgRow(
        it._id_, it.conversation_._id_, it.author_._id_, it.text_, it.createdAt_,
        it.replyToId_, it.editedAt_, it.deletedAt_,
    )
}

context(TmsScope)
internal fun readReactions(): List<ReactRow> =
    ReactionEntity.tms.all().map { ReactRow(it._id_, it.message_._id_, it.user_._id_, it.emoji_) }

context(TmsScope)
internal fun readPosts(): List<PostRow> = PostEntity.tms.all().map {
    // `media` est facultatif : légende seule = pas de média, donc chemin vide.
    val path = if (it.media.available()) it.media_.file_.path() else ""
    PostRow(it._id_, it.author_._id_, it.caption_, path, it.createdAt_, it.editedAt_)
}

context(TmsScope)
internal fun readPostLikes(): List<PostLikeRow> =
    PostLikeEntity.tms.all().map { PostLikeRow(it.post_._id_, it.user_._id_) }

context(TmsScope)
internal fun readComments(): List<CommentRow> = PostCommentEntity.tms.all().map {
    CommentRow(
        it._id_, it.post_._id_, it.author_._id_, it.text_, it.createdAt_,
        it.parentId_, it.editedAt_, it.deletedAt_,
    )
}

context(TmsScope)
internal fun readCommentLikes(): List<CommentLikeRow> =
    CommentLikeEntity.tms.all().map { CommentLikeRow(it.comment_._id_, it.user_._id_) }
