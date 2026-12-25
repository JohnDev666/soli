package app.soli.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.soli.android.data.Author
import app.soli.android.data.Guild
import app.soli.android.data.Member
import coil.compose.AsyncImage

@Composable
fun ChatScreen(state: UiState, vm: AppViewModel) {
    val guild = state.guilds.firstOrNull { it.id == state.selectedGuildId }
    val channel = guild?.channels?.firstOrNull { it.id == state.selectedChannelId }
    var showGuildMenu by remember { mutableStateOf(false) }
    var showCreateGuild by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var showCreateChannel by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var showRoles by remember { mutableStateOf(false) }
    var managingMember by remember { mutableStateOf<Member?>(null) }

    Column(Modifier.fillMaxSize()) {
        // Barra superior: seletor de servidor + ações
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                TextButton(onClick = { showGuildMenu = true }) {
                    Text(
                        text = guild?.name ?: "Sem servidor",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Trocar de servidor")
                }
                DropdownMenu(expanded = showGuildMenu, onDismissRequest = { showGuildMenu = false }) {
                    state.guilds.forEach { g ->
                        DropdownMenuItem(
                            text = { Text(g.name) },
                            onClick = {
                                showGuildMenu = false
                                vm.selectGuild(g.id)
                            },
                        )
                    }
                    if (state.guilds.isNotEmpty()) HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Criar servidor") },
                        leadingIcon = { Icon(Icons.Default.Add, null) },
                        onClick = {
                            showGuildMenu = false
                            showCreateGuild = true
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Entrar com convite") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Login, null) },
                        onClick = {
                            showGuildMenu = false
                            showJoin = true
                        },
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (guild != null) {
                IconButton(onClick = {
                    managingMember = null
                    showMembers = true
                }) {
                    Icon(Icons.Outlined.People, contentDescription = "Membros")
                }
                if (guild.ownerId == state.user?.id) {
                    IconButton(onClick = { showRoles = true }) {
                        Icon(Icons.Outlined.Badge, contentDescription = "Cargos")
                    }
                    IconButton(onClick = { showCreateChannel = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Novo canal")
                    }
                    IconButton(onClick = { vm.createInvite() }) {
                        Icon(Icons.Outlined.Link, contentDescription = "Convidar")
                    }
                }
            }
        }

        if (guild == null) {
            EmptyGuilds(
                onCreate = { showCreateGuild = true },
                onJoin = { showJoin = true },
            )
        } else {
            // Canais
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(guild.channels, key = { it.id }) { ch ->
                    val unread = state.unread[ch.id] ?: 0
                    FilterChip(
                        selected = ch.id == state.selectedChannelId,
                        onClick = { vm.selectChannel(ch.id) },
                        label = { Text("# ${ch.name}" + if (unread > 0) " ($unread)" else "") },
                        leadingIcon = { Icon(Icons.Outlined.Tag, null, Modifier.size(16.dp)) },
                    )
                }
            }

            if (channel == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (state.loadingMessages) "Carregando…" else "Escolha um canal",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                MessageList(state, vm, Modifier.weight(1f))
                TypingIndicator(state.typingUsers)
                MessageInput(
                    resetKey = state.selectedChannelId,
                    placeholder = "Mensagem em #${channel.name}",
                    onSend = { text, img -> vm.sendMessage(text, img) },
                    onTyping = { vm.sendTyping() },
                )
            }
        }
    }

    if (showCreateGuild) {
        TextInputDialog(
            title = "Criar servidor",
            label = "Nome do servidor",
            confirmLabel = "Criar",
            onDismiss = { showCreateGuild = false },
            onConfirm = {
                vm.createGuild(it)
                showCreateGuild = false
            },
        )
    }
    if (showJoin) {
        TextInputDialog(
            title = "Entrar com convite",
            label = "Código do convite (ex.: soli)",
            confirmLabel = "Entrar",
            onDismiss = { showJoin = false },
            onConfirm = {
                vm.joinInvite(it)
                showJoin = false
            },
        )
    }
    if (showCreateChannel) {
        TextInputDialog(
            title = "Novo canal",
            label = "Nome do canal (ex.: memes)",
            confirmLabel = "Criar",
            onDismiss = { showCreateChannel = false },
            onConfirm = {
                vm.createChannel(it)
                showCreateChannel = false
            },
        )
    }
    if (showMembers && guild != null) {
        val target = managingMember
        if (target != null) {
            val current = guild.members.firstOrNull { it.id == target.id } ?: target
            MemberRolesDialog(
                guild = guild,
                member = current,
                onToggle = { roleId, assign -> vm.toggleMemberRole(current.id, roleId, assign) },
                onDismiss = { managingMember = null },
            )
        } else {
            MembersDialog(
                guild = guild,
                isOwner = guild.ownerId == state.user?.id,
                onManageRoles = { managingMember = it },
                onDismiss = { showMembers = false },
            )
        }
    }
    if (showRoles && guild != null) {
        RolesDialog(
            guild = guild,
            onDismiss = { showRoles = false },
            onCreate = { name, color -> vm.createRole(name, color) },
            onDelete = { vm.deleteRole(it) },
        )
    }
    state.inviteCode?.let { code ->
        InviteDialog(code = code, onDismiss = { vm.clearInviteCode() })
    }
}

@Composable
private fun EmptyGuilds(onCreate: () -> Unit, onJoin: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.ChatBubbleOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text("Nenhum servidor ainda", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            text = "Crie o seu ou entre com um código de convite.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        OutlinedButton(onClick = onJoin, modifier = Modifier.fillMaxWidth()) { Text("Entrar com convite") }
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) { Text("Criar servidor") }
    }
}

@Composable
private fun MessageList(state: UiState, vm: AppViewModel, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val lastId = state.messages.lastOrNull()?.id
    LaunchedEffect(lastId, state.selectedChannelId) {
        if (lastId != null) listState.animateScrollToItem(state.messages.size - 1)
    }

    val guild = state.guilds.firstOrNull { it.id == state.selectedGuildId }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.hasMoreMessages && state.messages.isNotEmpty()) {
            item(key = "load-more") {
                TextButton(
                    onClick = { vm.loadOlderMessages() },
                    enabled = !state.loadingMessages,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (state.loadingMessages) "Carregando…" else "Carregar mensagens anteriores")
                }
            }
        }
        if (state.messages.isEmpty() && !state.loadingMessages) {
            item(key = "empty") {
                Text(
                    text = "Nenhuma mensagem ainda. Diga um oi! 👋",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        items(state.messages, key = { it.id }) { msg ->
            MessageRow(
                author = msg.author,
                content = msg.content,
                attachmentUrl = msg.attachmentUrl,
                createdAt = msg.createdAt,
                baseUrl = state.baseUrl,
                isMine = msg.author.id == state.user?.id,
                canDelete = !msg.author.isBot &&
                    (msg.author.id == state.user?.id || guild?.ownerId == state.user?.id),
                onDelete = { vm.deleteMessage(msg.id) },
            )
        }
    }
}

@Composable
fun MessageRow(
    author: Author,
    content: String,
    attachmentUrl: String?,
    createdAt: Long,
    baseUrl: String,
    isMine: Boolean,
    canDelete: Boolean,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = author.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (author.isBot) MaterialTheme.colorScheme.secondary
                    else authorColor(author.id),
                    fontWeight = FontWeight.SemiBold,
                )
                if (author.isBot) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = "BOT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = formatTime(createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isMine) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (attachmentUrl != null) {
                        AsyncImage(
                            model = baseUrl + attachmentUrl,
                            contentDescription = "Imagem enviada",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .heightIn(max = 280.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    if (content.isNotBlank()) {
                        Text(
                            text = content,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = if (attachmentUrl != null) Modifier.padding(top = 6.dp) else Modifier,
                        )
                    }
                }
            }
            if (canDelete) {
                TextButton(
                    onClick = { confirmDelete = true },
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.height(28.dp),
                ) {
                    Text(
                        text = "apagar",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Apagar mensagem?") },
            text = { Text("Essa ação não pode ser desfeita.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun TypingIndicator(names: List<String>) {
    if (names.isEmpty()) return
    val text = when (names.size) {
        1 -> "${names[0]} está digitando…"
        2 -> "${names[0]} e ${names[1]} estão digitando…"
        else -> "Várias pessoas estão digitando…"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
    )
}

@Composable
fun MessageInput(
    resetKey: Any?,
    placeholder: String,
    onSend: (String, Pair<ByteArray, String>?) -> Unit,
    onTyping: () -> Unit,
) {
    val context = LocalContext.current
    var text by rememberSaveable(resetKey) { mutableStateOf("") }
    var pendingImage by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }
    var lastTyping by remember { mutableStateOf(0L) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) pendingImage = bytes to mime
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        pendingImage?.let { img ->
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Imagem anexada (${img.first.size / 1024} KB)",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                )
                IconButton(onClick = { pendingImage = null }) {
                    Icon(Icons.Default.Close, contentDescription = "Remover imagem")
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) {
                Icon(Icons.Outlined.Image, contentDescription = "Anexar imagem")
            }
            OutlinedTextField(
                value = text,
                onValueChange = { v ->
                    text = v
                    val now = System.currentTimeMillis()
                    if (now - lastTyping > 2500) {
                        lastTyping = now
                        onTyping()
                    }
                },
                modifier = Modifier.weight(1f),
                placeholder = { Text(placeholder) },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
            )
            IconButton(
                onClick = {
                    val img = pendingImage
                    if (text.isNotBlank() || img != null) {
                        onSend(text.trim(), img)
                        text = ""
                        pendingImage = null
                    }
                },
                enabled = text.isNotBlank() || pendingImage != null,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Enviar",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun TextInputDialog(
    title: String,
    label: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (value.isNotBlank()) onConfirm(value.trim()) },
                enabled = value.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun InviteDialog(code: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Convidar para o servidor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Compartilhe este código. A pessoa entra em \"Entrar com convite\".")
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = code,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { copyToClipboard(context, "Convite Soli", code) }) { Text("Copiar código") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

@Composable
private fun MembersDialog(
    guild: Guild,
    isOwner: Boolean,
    onManageRoles: (Member) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Membros (${guild.members.size})") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                guild.members.forEach { m ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Avatar(m.displayName, 34.dp)
                        Column(Modifier.weight(1f)) {
                            Text(m.displayName, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "@${m.username}" + if (m.id == guild.ownerId) " • dono" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (m.roles.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(top = 3.dp),
                                ) {
                                    m.roles.take(4).forEach { role ->
                                        val c = parseColor(role.color)
                                        Surface(color = c.copy(alpha = 0.18f), shape = RoundedCornerShape(4.dp)) {
                                            Text(
                                                text = role.name,
                                                color = c,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                    if (m.roles.size > 4) {
                                        Text(
                                            text = "+${m.roles.size - 4}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        if (guild.online.contains(m.id)) {
                            Text(
                                text = "online",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        if (isOwner) {
                            TextButton(onClick = { onManageRoles(m) }) { Text("Cargos") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

@Composable
private fun RolesDialog(
    guild: Guild,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(ROLE_COLORS[0]) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cargos do servidor") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${guild.roles.size} de ${guild.roleLimit ?: "?"} cargos usados",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (guild.roles.isEmpty()) {
                    Text("Nenhum cargo ainda. Crie o primeiro abaixo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                guild.roles.forEach { role ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(parseColor(role.color)),
                        )
                        Text(role.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { onDelete(role.id) }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Apagar cargo ${role.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                HorizontalDivider()
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do novo cargo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ROLE_COLORS.forEach { c ->
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(parseColor(c))
                                .then(
                                    if (c == color) Modifier.border(2.dp, Color.White, CircleShape) else Modifier,
                                )
                                .clickable { color = c },
                        )
                    }
                }
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreate(name.trim(), color)
                            name = ""
                        }
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Criar cargo") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

@Composable
private fun MemberRolesDialog(
    guild: Guild,
    member: Member,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cargos de ${member.displayName}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (guild.roles.isEmpty()) {
                    Text(
                        text = "Crie cargos primeiro no botão de cargos do servidor.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                guild.roles.forEach { role ->
                    val has = member.roles.any { it.id == role.id }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(role.id, !has) },
                    ) {
                        Checkbox(checked = has, onCheckedChange = { onToggle(role.id, it) })
                        Box(
                            Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(parseColor(role.color)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(role.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Pronto") } },
    )
}
