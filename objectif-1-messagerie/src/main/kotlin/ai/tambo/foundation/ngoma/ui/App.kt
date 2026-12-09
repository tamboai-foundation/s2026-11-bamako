package ai.tambo.foundation.ngoma.ui

import ai.tambo.foundation.ngoma.bridge.*
import ai.tambo.foundation.ngoma.bridge.tm.BridgeException
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date

private enum class Phase { Splash, Auth, Home }

@Composable
fun NGomaApp(account: AccountBridge, messaging: MessagingBridge, video: VideoBridge) {
    NGomaTheme {
        val feedback = remember { Feedback() }
        var phase by remember { mutableStateOf(Phase.Splash) }
        LaunchedEffect(Unit) {
            phase = try {
                if (account.restoreSession() != null) Phase.Home else Phase.Auth
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Session illisible : on repart de l'écran de connexion plutôt que de rester sur le chargement.
                e.printStackTrace()
                Phase.Auth
            }
        }
        CompositionLocalProvider(LocalFeedback provides feedback) {
            Box(Modifier.fillMaxSize()) {
                when (phase) {
                    Phase.Splash -> SplashScreen()
                    Phase.Auth -> AuthScreen(account) { phase = Phase.Home }
                    Phase.Home -> NGomaShell(account, messaging, video) { phase = Phase.Auth }
                }
                FeedbackBanner(feedback, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
fun SplashScreen() {
    Box(Modifier.fillMaxSize().background(NColors.Brand), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("NGoma", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
            Spacer(Modifier.height(12.dp))
            Text("Chargement…", color = Color.White.copy(alpha = 0.85f))
        }
    }
}

/** Connexion et inscription. Un refus du pont (mot de passe incorrect, identifiant pris...) s'affiche sous le formulaire. */
@Composable
fun AuthScreen(account: AccountBridge, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }
    var pwd by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val ready = id.isNotBlank() && pwd.isNotEmpty() && (!register || name.isNotBlank())

    fun submit() {
        if (busy || !ready) return
        busy = true
        error = null
        scope.launch {
            try {
                if (register) account.register(name, id, pwd) else account.login(id, pwd)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e !is BridgeException) e.printStackTrace()
                error = Feedback.messageOf(e)
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(NColors.Bg), contentAlignment = Alignment.Center) {
        Card(Modifier.width(400.dp), shape = RoundedCornerShape(20.dp), elevation = 4.dp) {
            Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("NGoma", color = NColors.Brand, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(if (register) "Créer un compte" else "Connexion", color = NColors.Secondary)
                if (register) {
                    OutlinedTextField(name, { name = it }, label = { Text("Nom") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(id, { id = it }, label = { Text("Téléphone ou e-mail") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    pwd, { pwd = it }, label = { Text("Mot de passe") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                )
                if (register) Text("6 caractères au moins.", color = NColors.Grey, fontSize = 12.sp)
                error?.let { Text(it, color = NColors.Negative, fontSize = 13.sp) }
                Button(
                    enabled = !busy && ready,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    onClick = ::submit,
                ) { Text(if (register) "S'inscrire" else "Se connecter") }
                TextButton(
                    onClick = { register = !register; error = null },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(if (register) "J'ai déjà un compte" else "Créer un compte")
                }
            }
        }
    }
}

private enum class Filter(val label: String) { All("Toutes"), Unread("Non lues"), Pinned("Épinglées"), Archived("Archivées") }

@Composable
fun HomeScreen(
    account: AccountBridge, messaging: MessagingBridge, onLogout: () -> Unit,
    openChatWith: Int? = null, onChatOpened: () -> Unit = {},
) {
    val actions = rememberActions()
    val me = LocalMe.current
    val user by account.user.collectAsState()
    val users by account.users.collectAsState()
    val convs by messaging.conversations.collectAsState()
    var selected by remember { mutableStateOf<Long?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter.All) }
    var newDialog by remember { mutableStateOf(false) }

    // « Écrire un message » depuis l'écran Personnes : ouvre la conversation directe avec cette personne (la crée si besoin).
    LaunchedEffect(openChatWith) {
        val userId = openChatWith ?: return@LaunchedEffect
        val id = actions.attempt { messaging.openDirect(userId) }
        if (id != null) {
            selected = id
            actions.run { messaging.markRead(id) }
        }
        onChatOpened()
    }

    val shown = convs
        .filter { c ->
            when (filter) {
                Filter.All -> !c.archived
                Filter.Unread -> !c.archived && c.unread > 0
                Filter.Pinned -> !c.archived && c.pinned
                Filter.Archived -> c.archived
            }
        }
        .filter { it.title.contains(query, ignoreCase = true) }
        .sortedByDescending { it.pinned }

    Row(Modifier.fillMaxSize().background(NColors.Bg)) {
        Column(Modifier.width(360.dp).fillMaxHeight().background(MaterialTheme.colors.surface)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(user?.name ?: "?", 36)
                Spacer(Modifier.width(10.dp))
                Text("Messages", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { newDialog = true }) { Text("+ Nouveau") }
                TextButton(onClick = { actions.launch { if (actions.attemptSuspend { account.logout() } != null) onLogout() } }) { Text("Quitter") }
            }
            OutlinedTextField(
                query, { query = it }, placeholder = { Text("Rechercher") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Filter.values().forEach { f ->
                    val on = f == filter
                    Text(
                        f.label,
                        color = if (on) Color.White else NColors.Secondary,
                        fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(if (on) NColors.Brand else NColors.Muted)
                            .clickable { filter = f }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Divider(color = NColors.Hairline)
            LazyColumn(Modifier.weight(1f)) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (convs.isEmpty()) "Aucune conversation. Appuyez sur « + Nouveau » pour écrire à quelqu'un." else "Aucune conversation ne correspond.",
                            color = NColors.Secondary, modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                items(shown, key = { it.id }) { c ->
                    ConversationRow(c, messaging, c.id == selected) {
                        selected = c.id
                        actions.run { messaging.markRead(c.id) }
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val id = selected
            val conv = convs.firstOrNull { it.id == id }
            if (conv == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NGoma", color = NColors.Brand, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("Sélectionnez une conversation", color = NColors.Secondary)
                }
            } else {
                ConversationScreen(conv, messaging, account) { selected = null }
            }
        }
    }

    if (newDialog) {
        NewConversationDialog(
            users = users, me = me,
            onDismiss = { newDialog = false },
            onDirect = { userId ->
                newDialog = false
                actions.launch {
                    val id = actions.attempt { messaging.openDirect(userId) }
                    if (id != null) {
                        selected = id
                        actions.run { messaging.markRead(id) }
                    }
                }
            },
            onGroup = { title, memberIds ->
                newDialog = false
                actions.launch {
                    val id = actions.attempt { messaging.createGroup(title, memberIds) }
                    if (id != null) selected = id
                }
            },
        )
    }
}

@Composable
internal fun Avatar(name: String, size: Int) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(NColors.Brand100),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), color = NColors.Brand700, fontWeight = FontWeight.Bold, fontSize = (size / 2.4).sp)
    }
}

internal fun hour(t: Long): String = SimpleDateFormat("HH:mm").format(Date(t))

@Composable
private fun ConversationRow(c: Conversation, messaging: MessagingBridge, selected: Boolean, onClick: () -> Unit) {
    // Le dernier message se lit dans le flux des messages : la liste des conversations, elle, ne change pas quand
    // un message arrive dans la conversation déjà en tête.
    val messages by messaging.messages(c.id).collectAsState()
    val last = messages.lastOrNull { !it.deleted }
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) NColors.Brand50 else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(c.title, 46)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(
                    (if (c.pinned) "📌 " else "") + c.title,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (last != null) Text(hour(last.time), color = NColors.Grey, fontSize = 12.sp)
            }
            Text(
                last?.text ?: "Aucun message",
                color = NColors.Secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (c.muted) Text("🔕", modifier = Modifier.padding(start = 6.dp))
        if (c.unread > 0) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(CircleShape).background(NColors.Brand).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text("${c.unread}", color = Color.White, fontSize = 12.sp)
            }
        }
    }
    Divider(color = NColors.Hairline)
}

/**
 * Une conversation : messages (envoyer, répondre, modifier, supprimer, réagir) et réglages (épingler, sourdine,
 * archiver, renommer un groupe, supprimer la conversation). [onDeleted] est appelé quand elle a été supprimée.
 */
@Composable
fun ConversationScreen(conv: Conversation, messaging: MessagingBridge, account: AccountBridge, onDeleted: () -> Unit = {}) {
    val actions = rememberActions()
    val me = LocalMe.current
    val users by account.users.collectAsState()
    val messages by messaging.messages(conv.id).collectAsState()
    var input by remember(conv.id) { mutableStateOf("") }
    var replyTo by remember(conv.id) { mutableStateOf<Message?>(null) }
    var editing by remember(conv.id) { mutableStateOf<Message?>(null) }
    var menuFor by remember(conv.id) { mutableStateOf<Long?>(null) }
    var headerMenu by remember(conv.id) { mutableStateOf(false) }
    var renaming by remember(conv.id) { mutableStateOf(false) }
    var confirmDelete by remember(conv.id) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    fun nameOf(userId: Int) = users.firstOrNull { it.id == userId }?.name ?: "Utilisateur supprimé"

    LaunchedEffect(messages.size, conv.id) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    fun submit() {
        val text = input.trim()
        if (text.isEmpty()) return
        val target = editing
        val quoted = replyTo?.id
        input = ""; replyTo = null; editing = null
        actions.launch {
            val done = actions.attempt {
                if (target != null) messaging.edit(target.id, text) else messaging.send(conv.id, text, quoted)
            }
            // Refusé par le pont : on rend son texte à la personne, sauf si elle a déjà commencé autre chose.
            if (done == null && input.isEmpty()) input = text
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colors.surface).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(conv.title, 40)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(conv.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (conv.group) Text("Groupe", color = NColors.Secondary, fontSize = 12.sp)
            }
            Box {
                TextButton(onClick = { headerMenu = true }) { Text("⋮", fontSize = 20.sp) }
                DropdownMenu(headerMenu, { headerMenu = false }) {
                    DropdownMenuItem({ actions.run { messaging.setPinned(conv.id, !conv.pinned) }; headerMenu = false }) {
                        Text(if (conv.pinned) "Désépingler" else "Épingler")
                    }
                    DropdownMenuItem({ actions.run { messaging.setMuted(conv.id, !conv.muted) }; headerMenu = false }) {
                        Text(if (conv.muted) "Réactiver les notifications" else "Mettre en sourdine")
                    }
                    DropdownMenuItem({ actions.run { messaging.setArchived(conv.id, !conv.archived) }; headerMenu = false }) {
                        Text(if (conv.archived) "Désarchiver" else "Archiver")
                    }
                    if (conv.group) {
                        DropdownMenuItem({ headerMenu = false; renaming = true }) { Text("Renommer le groupe") }
                    }
                    DropdownMenuItem({ headerMenu = false; confirmDelete = true }) {
                        Text("Supprimer la conversation", color = NColors.Negative)
                    }
                }
            }
        }
        Divider(color = NColors.Hairline)

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            if (messages.isEmpty()) {
                item { Text("Aucun message. Écrivez le premier !", color = NColors.Secondary) }
            }
            items(messages, key = { it.id }) { m ->
                val mine = m.authorId == me
                val quoted = m.replyToId?.let { rid -> messages.firstOrNull { it.id == rid } }
                Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        Column(
                            Modifier.widthIn(max = 460.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (mine) NColors.Brand else MaterialTheme.colors.surface)
                                .clickable(enabled = !m.deleted) { menuFor = m.id }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            val fg = if (mine) Color.White else MaterialTheme.colors.onSurface
                            // Dans un groupe, on dit qui parle.
                            if (conv.group && !mine) {
                                Text(nameOf(m.authorId), color = NColors.Brand700, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            if (quoted != null) {
                                Text(
                                    quoted.text.ifEmpty { "Message supprimé" },
                                    color = fg.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            if (m.deleted) {
                                Text("Message supprimé", color = fg.copy(alpha = 0.6f), fontSize = 14.sp)
                            } else {
                                Text(m.text, color = fg)
                            }
                            Text(
                                hour(m.time) + if (m.edited) " · modifié" else "",
                                color = fg.copy(alpha = 0.65f), fontSize = 11.sp,
                                modifier = Modifier.align(Alignment.End),
                            )
                        }
                        if (m.reactions.isNotEmpty()) {
                            Text(
                                m.reactions.entries.joinToString("  ") { "${it.key} ${it.value}" },
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(50))
                                    .background(NColors.Muted).padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        DropdownMenu(menuFor == m.id, { menuFor = null }) {
                            Row(Modifier.padding(horizontal = 8.dp)) {
                                listOf("👍", "❤️", "😂", "😮").forEach { e ->
                                    TextButton(onClick = { actions.run { messaging.react(m.id, e) }; menuFor = null }) { Text(e) }
                                }
                            }
                            DropdownMenuItem({ replyTo = m; editing = null; menuFor = null }) { Text("Répondre") }
                            if (mine) {
                                DropdownMenuItem({ editing = m; replyTo = null; input = m.text; menuFor = null }) { Text("Modifier") }
                                DropdownMenuItem({ actions.run { messaging.delete(m.id) }; menuFor = null }) { Text("Supprimer") }
                            }
                        }
                    }
                }
            }
        }

        val banner = editing?.let { "Modification du message" } ?: replyTo?.let { "Réponse à : ${it.text}" }
        if (banner != null) {
            Row(
                Modifier.fillMaxWidth().background(NColors.Brand50).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(banner, color = NColors.Brand700, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { editing = null; replyTo = null; input = "" }) { Text("✕") }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colors.surface).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                input, { input = it }, placeholder = { Text("Message") },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = ::submit, shape = CircleShape, modifier = Modifier.size(48.dp), contentPadding = PaddingValues(0.dp)) {
                Text(if (editing != null) "✓" else "➤")
            }
        }
    }

    if (renaming) {
        RenameGroupDialog(
            current = conv.title,
            onDismiss = { renaming = false },
            onRename = { title ->
                actions.launch { if (actions.attempt { messaging.rename(conv.id, title) } != null) renaming = false }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer la conversation ?") },
            text = {
                Text(
                    "« ${conv.title} » disparaît de votre liste et votre historique est effacé. " +
                        "Les autres membres la gardent ; elle revient si un nouveau message arrive.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    actions.launch { if (actions.attempt { messaging.deleteConversation(conv.id) } != null) onDeleted() }
                }) { Text("Supprimer", color = NColors.Negative) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}
