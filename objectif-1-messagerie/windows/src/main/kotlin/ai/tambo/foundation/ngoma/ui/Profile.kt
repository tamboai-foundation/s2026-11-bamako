package ai.tambo.foundation.ngoma.ui

import ai.tambo.foundation.ngoma.bridge.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Mon profil (M1 SI, module 1) : modifier mon nom et ma description, voir mes vidéos, me déconnecter, supprimer mon compte. */
@Composable
fun ProfileScreen(account: AccountBridge, video: VideoBridge, onLogout: () -> Unit) {
    val actions = rememberActions()
    val myId = LocalMe.current
    val me by account.user.collectAsState()
    val posts by video.posts.collectAsState()
    val mine = posts.filter { it.authorId == myId }
    // Les champs repartent de la valeur enregistrée dès que le pont republie le profil (après « Enregistrer »).
    var name by remember(me?.name) { mutableStateOf(me?.name ?: "") }
    var bio by remember(me?.bio) { mutableStateOf(me?.bio ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val dirty = name.trim() != (me?.name ?: "") || bio.trim() != (me?.bio ?: "")

    Box(Modifier.fillMaxSize().background(NColors.Bg), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card(shape = RoundedCornerShape(20.dp), elevation = 2.dp) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(me?.name ?: "?", 72)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(me?.name ?: "", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                            Text("${mine.size} vidéo${if (mine.size > 1) "s" else ""} publiée${if (mine.size > 1) "s" else ""}", color = NColors.Secondary, fontSize = 13.sp)
                        }
                    }
                    OutlinedTextField(name, { name = it }, label = { Text("Nom") }, singleLine = true, isError = name.isBlank(), modifier = Modifier.fillMaxWidth())
                    if (name.isBlank()) Text("Le nom est obligatoire.", color = NColors.Negative, fontSize = 12.sp)
                    OutlinedTextField(bio, { bio = it }, label = { Text("Description") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Button(
                        enabled = dirty && name.isNotBlank(),
                        onClick = { actions.run { account.updateProfile(name, bio) } },
                        modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp),
                    ) { Text(if (dirty) "Enregistrer" else "Enregistré ✓") }
                }
            }
            Card(shape = RoundedCornerShape(20.dp), elevation = 2.dp) {
                Column(Modifier.padding(24.dp).fillMaxWidth()) {
                    Text("Mes vidéos", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    if (mine.isEmpty()) {
                        Text("Vous n'avez rien publié pour l'instant.", color = NColors.Secondary)
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            mine.take(3).forEach { PostMiniature(it, Modifier.weight(1f)) }
                            repeat(3 - mine.take(3).size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            Card(shape = RoundedCornerShape(20.dp), elevation = 2.dp) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { actions.launch { if (actions.attemptSuspend { account.logout() } != null) onLogout() } },
                        modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Se déconnecter")
                    }
                    OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text("Supprimer mon compte", color = NColors.Negative)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer le compte ?") },
            text = {
                Text(
                    "Cette action est définitive. Vos publications, vos j'aime et vos réactions sont supprimés ; " +
                        "vos commentaires sont remplacés par « Commentaire supprimé » ; vos messages restent dans les " +
                        "conversations, sous le nom « Utilisateur supprimé ».",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.launch { if (actions.attemptSuspend { account.deleteAccount() } != null) onLogout() }
                }) { Text("Supprimer", color = NColors.Negative) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}
