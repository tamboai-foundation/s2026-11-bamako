package ai.tambo.foundation.ngoma.bridge.tm

import ai.tambo.foundation.ngoma.bridge.Post
import ai.tambo.foundation.ngoma.bridge.PostComment
import ai.tambo.foundation.ngoma.bridge.VideoBridge
import ai.tambo.foundation.ngoma.models.CommentLikeEntity
import ai.tambo.foundation.ngoma.models.MediaEntity
import ai.tambo.foundation.ngoma.models.PostCommentEntity
import ai.tambo.foundation.ngoma.models.PostEntity
import ai.tambo.foundation.ngoma.models.PostLikeEntity
import ai.tambo.foundation.ngoma.models.UserEntity
import ai.tambo.tmodeler.field.media.utils.TFile
import ai.tambo.tmodeler.field.operation.*
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Publications, j'aime, commentaires et réponses, adossés à `PostEntity`, `MediaEntity`, `PostLikeEntity`,
 * `PostCommentEntity` et `CommentLikeEntity`.
 *
 * Le fichier d'un média est copié dans le dossier média de l'application avant d'être référencé. Une règle non
 * respectée (publication d'un autre, légende et média absents...) lève [BridgeException] et ne modifie rien.
 */
class TmVideoBridge internal constructor(private val core: TmCore) : VideoBridge {

    private val feed = MutableStateFlow<List<Post>>(emptyList())
    override val posts: StateFlow<List<Post>> = feed

    @Volatile
    private var view = FeedView.EMPTY
    private val flows = ConcurrentHashMap<Long, MutableStateFlow<List<PostComment>>>()

    context(TmsScope)
    internal fun refresh() {
        val next = Views.feed(core.me, readPosts(), readPostLikes(), readComments(), readCommentLikes())
        view = next
        feed.value = next.posts
        for ((id, flow) in flows) flow.value = next.comments[id].orEmpty()
    }

    override fun comments(postId: Long): StateFlow<List<PostComment>> =
        flows.computeIfAbsent(postId) { MutableStateFlow(view.comments[it].orEmpty()) }

    /** Publie une légende, un média, ou les deux ; [mediaPath] est le fichier choisi par l'utilisateur (copié). */
    override fun publish(caption: String, mediaPath: String?): Post {
        val me = core.requireMe()
        val text = caption.trim()
        val source = mediaPath?.takeIf { it.isNotBlank() }
        if (text.isEmpty() && source == null) throw BridgeException("Ajoutez une légende ou un média.")
        val imported = source?.let { core.media.import(File(it)) }
        val id = try {
            inData {
                val author = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
                val media = imported?.let { file ->
                    MediaEntity().also {
                        it.file_ = TFile(file.file.absolutePath)
                        it.kind_ = file.kind
                        it.save()
                    }
                }
                val post = PostEntity().also {
                    it.author_ = author
                    it.caption_ = text
                    if (media != null) it.media_ = media
                    it.createdAt_ = core.clock.now()
                    it.save()
                }
                refresh()
                post._id_
            }
        } catch (e: Throwable) {
            // Rien n'a été publié : on ne laisse pas la copie du fichier derrière nous.
            imported?.let { core.media.removeIfOwned(it.file.path) }
            throw e
        }
        return view.posts.first { it.id == id }
    }

    override fun editPost(postId: Long, caption: String) {
        val me = core.requireMe()
        val text = caption.trim()
        inData {
            val post = postOf(postId)
            if (post.author_._id_ != me) throw BridgeException("Vous ne pouvez modifier que vos publications.")
            if (text.isEmpty() && !post.media.available()) throw BridgeException("Ajoutez une légende ou un média.")
            post.caption_ = text
            post.editedAt_ = core.clock.now()
            post.update()
            refresh()
        }
    }

    override fun removePost(postId: Long) {
        val me = core.requireMe()
        inData {
            val post = postOf(postId)
            if (post.author_._id_ != me) throw BridgeException("Vous ne pouvez supprimer que vos publications.")
            deletePost(post)
            refresh()
        }
    }

    override fun toggleLike(postId: Long) {
        val me = core.requireMe()
        inData {
            val post = postOf(postId)
            val key = "$postId:$me"
            val t = PostLikeEntity.tms.lambda
            val existing = PostLikeEntity.tms.with(t).lazy().filter(t.pairKey eq key).build().firstOrNull()
            if (existing != null) {
                existing.delete()
            } else {
                val liker = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
                PostLikeEntity().also {
                    it.post_ = post
                    it.user_ = liker
                    it.pairKey_ = key
                    it.save()
                }
            }
            refresh()
        }
    }

    override fun addComment(postId: Long, text: String, parentId: Long?) {
        val me = core.requireMe()
        val body = text.trim()
        if (body.isEmpty()) throw BridgeException("Le commentaire est vide.")
        inData {
            val post = postOf(postId)
            // Un seul niveau de réponses : une réponse à une réponse se rattache au commentaire racine.
            val root = if (parentId == null) 0L else {
                val parent = PostCommentEntity.tms.get(parentId)
                if (parent == null || parent.post_._id_ != postId) throw BridgeException("Commentaire introuvable.")
                parent.parentId_.takeIf { it > 0 } ?: parent._id_
            }
            val author = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
            PostCommentEntity().also {
                it.post_ = post
                it.author_ = author
                it.text_ = body
                it.createdAt_ = core.clock.now()
                it.parentId_ = root
                it.save()
            }
            refresh()
        }
    }

    override fun editComment(commentId: Long, text: String) {
        val me = core.requireMe()
        val body = text.trim()
        if (body.isEmpty()) throw BridgeException("Le commentaire est vide.")
        inData {
            val comment = commentOf(commentId)
            if (comment.author_._id_ != me) throw BridgeException("Vous ne pouvez modifier que vos commentaires.")
            if (comment.deletedAt_ > 0) throw BridgeException("Ce commentaire a été supprimé.")
            comment.text_ = body
            comment.editedAt_ = core.clock.now()
            comment.update()
            refresh()
        }
    }

    /** Effacement logique : le commentaire reste visible comme « supprimé » tant qu'il a des réponses. */
    override fun removeComment(commentId: Long) {
        val me = core.requireMe()
        inData {
            val comment = commentOf(commentId)
            if (comment.author_._id_ != me) throw BridgeException("Vous ne pouvez supprimer que vos commentaires.")
            if (comment.deletedAt_ == 0L) {
                likesOfComment(comment).forEach { it.delete() }
                comment.text_ = ""
                comment.deletedAt_ = core.clock.now()
                comment.update()
            }
            refresh()
        }
    }

    override fun toggleCommentLike(commentId: Long) {
        val me = core.requireMe()
        inData {
            val comment = commentOf(commentId)
            if (comment.deletedAt_ > 0) throw BridgeException("Ce commentaire a été supprimé.")
            val key = "$commentId:$me"
            val t = CommentLikeEntity.tms.lambda
            val existing = CommentLikeEntity.tms.with(t).lazy().filter(t.pairKey eq key).build().firstOrNull()
            if (existing != null) {
                existing.delete()
            } else {
                val liker = UserEntity.tms.get(me) ?: throw AccountException("Compte introuvable.")
                CommentLikeEntity().also {
                    it.comment_ = comment
                    it.user_ = liker
                    it.pairKey_ = key
                    it.save()
                }
            }
            refresh()
        }
    }

    /**
     * Efface ce qu'un utilisateur a publié (suppression de son compte) : ses publications avec tout ce qui en
     * dépend, ses j'aime, et ses commentaires qui deviennent « supprimés ». Appelé dans un bloc de données.
     */
    context(TmsScope)
    internal fun purgeUser(userId: Long) {
        val person = UserEntity.tms.get(userId) ?: return
        val now = core.clock.now()

        val postTable = PostEntity.tms.lambda
        PostEntity.tms.with(postTable).lazy().filter(postTable.author eq person).build().toList().forEach { deletePost(it) }

        val postLikes = PostLikeEntity.tms.lambda
        PostLikeEntity.tms.with(postLikes).lazy().filter(postLikes.user eq person).build().toList().forEach { it.delete() }

        val commentLikes = CommentLikeEntity.tms.lambda
        CommentLikeEntity.tms.with(commentLikes).lazy().filter(commentLikes.user eq person).build().toList().forEach { it.delete() }

        val comments = PostCommentEntity.tms.lambda
        PostCommentEntity.tms.with(comments).lazy().filter(comments.author eq person).build().toList().forEach { comment ->
            if (comment.deletedAt_ == 0L) {
                likesOfComment(comment).forEach { it.delete() }
                comment.text_ = ""
                comment.deletedAt_ = now
                comment.update()
            }
        }
    }

    context(TmsScope)
    private fun postOf(postId: Long): PostEntity =
        PostEntity.tms.get(postId) ?: throw BridgeException("Publication introuvable.")

    context(TmsScope)
    private fun commentOf(commentId: Long): PostCommentEntity =
        PostCommentEntity.tms.get(commentId) ?: throw BridgeException("Commentaire introuvable.")

    context(TmsScope)
    private fun likesOfComment(comment: PostCommentEntity): List<CommentLikeEntity> {
        val t = CommentLikeEntity.tms.lambda
        return CommentLikeEntity.tms.with(t).lazy().filter(t.comment eq comment).build().toList()
    }

    /** Supprime une publication et tout ce qui en dépend, en commençant par les lignes qui la référencent. */
    context(TmsScope)
    private fun deletePost(post: PostEntity) {
        val comments = PostCommentEntity.tms.lambda
        PostCommentEntity.tms.with(comments).lazy().filter(comments.post eq post).build().toList().forEach { comment ->
            likesOfComment(comment).forEach { it.delete() }
            comment.delete()
        }
        val likes = PostLikeEntity.tms.lambda
        PostLikeEntity.tms.with(likes).lazy().filter(likes.post eq post).build().toList().forEach { it.delete() }

        val media = if (post.media.available()) post.media_ else null
        post.delete()
        if (media != null) {
            val path = media.file_.path()
            media.delete()
            core.media.removeIfOwned(path)
        }
    }
}
