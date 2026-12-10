package ai.tambo.foundation.ngoma.ui

import ai.tambo.foundation.ngoma.bridge.User
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Checkbox
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Nouvelle conversation : on choisit des personnes. Une seule = conversation directe (ouverte si elle existe déjà) ;
 * deux ou plus = groupe, qu'il faut nommer. [me] n'est pas proposé.
 */
@Composable
internal fun NewConversationDialog(
    users: List<User>,
    me: Int,
    onDismiss: () -> Unit,
    onDirect: (userId: Int) -> Unit,
    onGroup: (title: String, memberIds: List<Int>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val others = users.filter { it.id != me }
    val shown = others.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
    val group = picked.size >= 2
    val canCreate = picked.size == 1 || (group && title.isNotBlank())

    fun toggle(userId: Int) {
        picked = if (userId in picked) picked - userId else picked + userId
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouvelle conversation") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    query, { query = it }, placeholder = { Text("Rechercher une personne") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                    if (others.isEmpty()) {
                        Text("Aucune autre personne n'est inscrite pour le moment.", color = NColors.Secondary)
                    } else if (shown.isEmpty()) {
                        Text("Aucune personne ne correspond.", color = NColors.Secondary)
                    }
                    shown.forEach { u ->
                        Row(
                            Modifier.fillMaxWidth().clickable { toggle(u.id) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = u.id in picked, onCheckedChange = { toggle(u.id) })
                            Avatar(u.name, 32)
                            Spacer(Modifier.width(10.dp))
                            Text(u.name)
                        }
                    }
                }
                if (group) {
                    OutlinedTextField(
                        title, { title = it }, label = { Text("Nom du groupe") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    when {
                        picked.isEmpty() -> "Choisissez une personne, ou plusieurs pour créer un groupe."
                        picked.size == 1 -> "Conversation directe."
                        else -> "Groupe de ${picked.size + 1} personnes (vous compris)."
                    },
                    color = NColors.Secondary, fontSize = 12.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canCreate,
                onClick = { if (group) onGroup(title.trim(), picked.toList()) else onDirect(picked.first()) },
            ) { Text(if (group) "Créer le groupe" else "Ouvrir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Renommer un groupe. */
@Composable
internal fun RenameGroupDialog(current: String, onDismiss: () -> Unit, onRename: (title: String) -> Unit) {
    var title by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renommer le groupe") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Nom du groupe") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                NoticeInline()
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && title.trim() != current, onClick = { onRename(title.trim()) }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
