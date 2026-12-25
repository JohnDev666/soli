package app.soli.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.soli.android.data.Author
import app.soli.android.data.Guild
import app.soli.android.data.Member
import app.soli.android.data.Role
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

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
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    TextButton(onClick = { showGuildMenu = true }) {
                        Avatar(guild?.name ?: "?", 26.dp)
                        Spacer(Modifier.width(8.dp))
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
                                text = { Text(g.name, fontWeight = FontWeight.SemiBold) },
                                leadingIcon = { Avatar(g.name, 24.dp) },
                                trailingIcon = if (g.id == state.selectedGuildId) {
                                    { Icon(Icons.Default.Check, contentDescription = "Selecionado", tint = MaterialTheme.colorScheme.primary) }
                                } else null,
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
                        leadingIcon = {
                            if (unread > 0 && ch.id != state.selectedChannelId) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            } else {
                                Icon(Icons.Outlined.Tag, null, Modifier.size(16.dp))
                            }
                        },
                    )
                }
            }

            if (channel == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state.loadingMessages) {
                        LoadingBubbles()
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.Tag,
                            title = "Escolha um canal",
                            description = "Selecione um canal acima para conversar.",
                        )
                    }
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
        EmptyState(
            icon = Icons.Outlined.ChatBubbleOutline,
            title = "Nenhum servidor ainda",
            description = "Crie o seu ou entre com um código de convite.",
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) { Text("Criar servidor") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onJoin, modifier = Modifier.fillMaxWidth()) { Text("Entrar com convite") }
    }
}

@Composable
private fun MessageList(state: UiState, vm: AppViewModel, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val guild = state.guilds.firstOrNull { it.id == state.selectedGuildId }
    val headerCount = if (state.hasMoreMessages && state.messages.isNotEmpty()) 1 else 0
    val lastId = state.messages.lastOrNull()?.id
    LaunchedEffect(lastId, state.selectedChannelId) {
        if (lastId != null && state.messages.isNotEmpty()) {
            listState.animateScrollToItem(headerCount + state.messages.size - 1)
        }
    }
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }
    val loadingFirst = state.loadingMessages && state.messages.isEmpty()

    Box(modifier.fillMaxWidth()) {
        if (loadingFirst) {
            LoadingBubbles()
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.hasMoreMessages && state.messages.isNotEmpty()) {
                    item(key = "load-more") {
                        TextButton(
                            onClick = { vm.loadOlderMessages() },
                            enabled = !state.loadingMessages,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.loadingMessages) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (state.loadingMessages) "Carregando…" else "Carregar mensagens anteriores")
                        }
                    }
                }
                if (state.messages.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            title = "Nenhuma mensagem ainda",
                            description = "Diga um oi! 👋",
                            modifier = Modifier.padding(top = 32.dp),
                        )
                    }
                }
                itemsIndexed(state.messages, key = { _, m -> m.id }) { index, msg ->
                    val prev = state.messages.getOrNull(index - 1)
                    val showDate = prev == null || !isSameDay(prev.createdAt, msg.createdAt)
                    val showHeader = showDate ||
                        prev == null ||
                        prev.author.id != msg.author.id ||
                        (msg.createdAt - prev.createdAt) > 5 * 60_000
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showDate) DaySeparator(formatDayLabel(msg.createdAt))
                        MessageRow(
                            author = msg.author,
                            content = msg.content,
                            attachmentUrl = msg.attachmentUrl,
                            createdAt = msg.createdAt,
                            baseUrl = state.baseUrl,
                            isMine = msg.author.id == state.user?.id,
                            canDelete = !msg.author.isBot &&
                                (msg.author.id == state.user?.id || guild?.ownerId == state.user?.id),
                            showHeader = showHeader,
                            pending = msg.pending,
                            failed = msg.failed,
                            localImage = msg.localImage,
                            onDelete = { vm.deleteMessage(msg.id) },
                            onRetry = { vm.retryMessage(msg.id) },
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = !atBottom && state.messages.isNotEmpty() && !loadingFirst,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
        ) {
            SmallFloatingActionButton(
                onClick = {
                    scope.launch {
                        listState.animateScrollToItem(headerCount + state.messages.size - 1)
                    }
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Ir para o fim")
            }
        }
    }
}

/** Separador de data no meio da conversa ("Hoje", "Ontem", …). */
@Composable
fun DaySeparator(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(50),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageRow(
    author: Author,
    content: String,
    attachmentUrl: String?,
    createdAt: Long,
    baseUrl: String,
    isMine: Boolean,
    canDelete: Boolean,
    showHeader: Boolean = true,
    pending: Boolean = false,
    failed: Boolean = false,
    localImage: ByteArray? = null,
    onDelete: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showImage by remember { mutableStateOf(false) }

    val imageUrl = attachmentUrl?.let { baseUrl + it }
    val bubbleShape = if (isMine) {
        RoundedCornerShape(
            topStart = 18.dp,
            topEnd = if (showHeader) 18.dp else 6.dp,
            bottomEnd = 18.dp,
            bottomStart = 18.dp,
        )
    } else {
        RoundedCornerShape(
            topStart = if (showHeader) 18.dp else 6.dp,
            topEnd = 18.dp,
            bottomEnd = 18.dp,
            bottomStart = 18.dp,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!isMine) {
            if (showHeader) {
                Avatar(author.displayName, 34.dp)
            } else {
                Spacer(Modifier.size(34.dp))
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 292.dp),
        ) {
            if (showHeader) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 3.dp),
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
            }

            Box {
                val interaction = Modifier
                    .clip(bubbleShape)
                    .combinedClickable(
                        onClick = { if (failed) onRetry() },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                    )
                if (isMine) {
                    Box(
                        modifier = interaction.background(SoliBrandBrush),
                    ) {
                        BubbleContent(
                            content = content,
                            imageUrl = imageUrl,
                            localImage = localImage,
                            isMine = true,
                            pending = pending,
                            onImageClick = { if (imageUrl != null) showImage = true },
                        )
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = bubbleShape,
                        modifier = interaction,
                    ) {
                        BubbleContent(
                            content = content,
                            imageUrl = imageUrl,
                            localImage = localImage,
                            isMine = false,
                            pending = pending,
                            onImageClick = { if (imageUrl != null) showImage = true },
                        )
                    }
                }

                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (content.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text("Copiar texto") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                            onClick = {
                                menuOpen = false
                                copyToClipboard(context, "Mensagem", content)
                            },
                        )
                    }
                    if (failed) {
                        DropdownMenuItem(
                            text = { Text("Tentar de novo") },
                            leadingIcon = { Icon(Icons.Default.Refresh, null) },
                            onClick = {
                                menuOpen = false
                                onRetry()
                            },
                        )
                    }
                    if (canDelete && !pending) {
                        DropdownMenuItem(
                            text = { Text("Apagar", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                menuOpen = false
                                confirmDelete = true
                            },
                        )
                    }
                }
            }

            if (pending || failed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                ) {
                    if (pending) {
                        CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp)
                        Text(
                            text = "enviando…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "falhou • toque para tentar de novo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Apagar mensagem?",
            text = "Essa ação não pode ser desfeita.",
            confirmLabel = "Apagar",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    if (showImage && imageUrl != null) {
        ImageViewerDialog(url = imageUrl, onDismiss = { showImage = false })
    }
}

@Composable
private fun BubbleContent(
    content: String,
    imageUrl: String?,
    localImage: ByteArray?,
    isMine: Boolean,
    pending: Boolean,
    onImageClick: () -> Unit,
) {
    val localBitmap = rememberLocalBitmap(localImage)
    val hasImage = imageUrl != null || localBitmap != null
    Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
        when {
            imageUrl != null -> {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = "Imagem enviada",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .widthIn(max = 230.dp)
                        .heightIn(max = 270.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onImageClick() },
                )
            }
            localBitmap != null -> {
                Image(
                    bitmap = localBitmap,
                    contentDescription = "Prévia da imagem enviada",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .widthIn(max = 230.dp)
                        .heightIn(max = 270.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            }
        }
        if (content.isNotBlank()) {
            Text(
                text = content,
                color = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = if (hasImage) Modifier.padding(top = 6.dp) else Modifier,
            )
        }
        if (pending && localImage != null) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.25f),
            )
        }
    }
}

@Composable
fun TypingIndicator(names: List<String>) {
    if (names.isEmpty()) return
    val text = when (names.size) {
        1 -> "${names[0]} está digitando"
        2 -> "${names[0]} e ${names[1]} estão digitando"
        else -> "Várias pessoas estão digitando"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        TypingDots()
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Balãozinho "fulano está digitando…" usado nas DMs. */
@Composable
fun TypingBubble(name: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spacer(Modifier.width(42.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TypingDots()
                Text(
                    text = "$name está digitando…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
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
    val previewBitmap = rememberLocalBitmap(pendingImage?.first)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) pendingImage = bytes to mime
        }
    }

    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth()) {
            pendingImage?.let { img ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "Prévia da imagem",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    } else {
                        Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.secondary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Imagem pronta para enviar",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "${img.first.size / 1024} KB • toque em enviar",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { pendingImage = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Remover imagem")
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                IconButton(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.padding(bottom = 2.dp),
                ) {
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = "Anexar imagem",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { v ->
                        text = v
                        val now = System.currentTimeMillis()
                        if (v.isNotBlank() && now - lastTyping > 2500) {
                            lastTyping = now
                            onTyping()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                )
                Spacer(Modifier.width(6.dp))
                FilledIconButton(
                    onClick = {
                        val img = pendingImage
                        if (text.isNotBlank() || img != null) {
                            onSend(text.trim(), img)
                            text = ""
                            pendingImage = null
                        }
                    },
                    enabled = text.isNotBlank() || pendingImage != null,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Enviar",
                        modifier = Modifier.size(20.dp),
                    )
                }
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
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1800)
            copied = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Convidar para o servidor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Compartilhe este código. A pessoa entra em \"Entrar com convite\".")
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                ) {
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
            TextButton(onClick = {
                copyToClipboard(context, "Convite Soli", code)
                copied = true
            }) {
                Icon(
                    if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "Copiado!" else "Copiar código")
            }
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
                        Avatar(m.displayName, 36.dp, online = guild.online.contains(m.id))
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
    var deletingRole by remember { mutableStateOf<Role?>(null) }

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
                        IconButton(onClick = { deletingRole = role }) {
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
                                    if (c == color) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier,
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

    deletingRole?.let { role ->
        ConfirmDialog(
            title = "Apagar cargo \"${role.name}\"?",
            text = "O cargo será removido de todos os membros que o têm.",
            confirmLabel = "Apagar",
            destructive = true,
            onConfirm = {
                onDelete(role.id)
                deletingRole = null
            },
            onDismiss = { deletingRole = null },
        )
    }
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
