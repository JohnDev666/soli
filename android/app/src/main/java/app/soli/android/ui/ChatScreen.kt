package app.soli.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.soli.android.data.Guild
import app.soli.android.data.Message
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
                IconButton(onClick = { showMembers = true }) {
                    Icon(Icons.Outlined.People, contentDescription = "Membros")
                }
                if (guild.ownerId == state.user?.id) {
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
                TypingIndicator(state)
                MessageInput(state, vm, channel.name)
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
        MembersDialog(guild = guild, onDismiss = { showMembers = false })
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
                msg = msg,
                baseUrl = state.baseUrl,
                isMine = msg.author.id == state.user?.id,
                canDelete = msg.author.id == state.user?.id || guild?.ownerId == state.user?.id,
                onDelete = { vm.deleteMessage(msg.id) },
            )
        }
    }
}

@Composable
private fun MessageRow(
    msg: Message,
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
                    text = msg.author.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = authorColor(msg.author.id),
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = formatTime(msg.createdAt),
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
                    if (msg.attachmentUrl != null) {
                        AsyncImage(
                            model = baseUrl + msg.attachmentUrl,
                            contentDescription = "Imagem enviada",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .heightIn(max = 280.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    if (msg.content.isNotBlank()) {
                        Text(
                            text = msg.content,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = if (msg.attachmentUrl != null) Modifier.padding(top = 6.dp) else Modifier,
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
private fun TypingIndicator(state: UiState) {
    if (state.typingUsers.isEmpty()) return
    val text = when (state.typingUsers.size) {
        1 -> "${state.typingUsers[0]} está digitando…"
        2 -> "${state.typingUsers[0]} e ${state.typingUsers[1]} estão digitando…"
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
private fun MessageInput(state: UiState, vm: AppViewModel, channelName: String) {
    val context = LocalContext.current
    var text by rememberSaveable(state.selectedChannelId) { mutableStateOf("") }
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
                        vm.sendTyping()
                    }
                },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Mensagem em #$channelName") },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
            )
            IconButton(
                onClick = {
                    val img = pendingImage
                    if (text.isNotBlank() || img != null) {
                        vm.sendMessage(text.trim(), img)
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
private fun MembersDialog(guild: Guild, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Membros (${guild.members.size})") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        }
                        if (guild.online.contains(m.id)) {
                            Text(
                                text = "online",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
