package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.bridge.tm.inData
import ai.tambo.foundation.ngoma.models.CommentLikeEntity
import ai.tambo.foundation.ngoma.models.ConversationEntity
import ai.tambo.foundation.ngoma.models.MediaEntity
import ai.tambo.foundation.ngoma.models.MembershipEntity
import ai.tambo.foundation.ngoma.models.MessageEntity
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.foundation.ngoma.models.PostCommentEntity
import ai.tambo.foundation.ngoma.models.PostEntity
import ai.tambo.foundation.ngoma.models.PostLikeEntity
import ai.tambo.foundation.ngoma.models.ReactionEntity
import ai.tambo.foundation.ngoma.models.SessionEntity
import ai.tambo.foundation.ngoma.models.UserEntity
import ai.tambo.tmodeler.db.Tdb
import ai.tambo.tmodeler.extension.synchronization.core.TServerConfigBase
import ai.tambo.tmodeler.modeler.TModeler
import java.io.File

object NGomaTm {
    // Incrémenter pour repartir d'une base vide.
    // 2 : ajout des modèles utilisateur, session, conversation, appartenance, message, réaction, média,
    //     publication, commentaire et j'aime (paquet `models`).
    // 3 : `MembershipEntity.hidden` et `clearedAt` (suppression d'une conversation pour soi).
    const val DB_VERSION = 3

    /**
     * Démarre TModeler et crée les tables des modèles. À appeler une seule fois par processus.
     * Les paramètres servent aux tests (base temporaire) ; l'application utilise les valeurs par défaut.
     */
    fun start(dbDir: String = "./data/", dbName: String = "ngoma-$DB_VERSION") {
        File(dbDir).mkdirs()
        TModeler.start().connect(
            Tdb.Builder()
                .type(Tdb.Type.SQLITE)
                .dbDir(dbDir)
                .dbName(dbName)
                .server(TServerConfigBase())
                .accept(Note().clazz().getPackage())
                .start()!!
        )
        // `tms.commit()` crée la table du modèle si elle n'existe pas : une fois pour chaque modèle,
        // les référencés avant ceux qui les référencent.
        inData {
            Note.tms.commit()
            UserEntity.tms.commit()
            SessionEntity.tms.commit()
            MediaEntity.tms.commit()
            ConversationEntity.tms.commit()
            MembershipEntity.tms.commit()
            MessageEntity.tms.commit()
            ReactionEntity.tms.commit()
            PostEntity.tms.commit()
            PostLikeEntity.tms.commit()
            PostCommentEntity.tms.commit()
            CommentLikeEntity.tms.commit()
        }
    }
}
