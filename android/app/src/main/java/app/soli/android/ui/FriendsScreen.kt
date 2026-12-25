package app.soli.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.soli.android.data.DmConversation
import app.soli.android.data.Friend
import app.soli.android.data.FriendRequest
import kotlinx.coroutines.launch

@Composable
fun FriendsScreen(state: UiState, vm: AppViewModel) {
    val dm = state.openDmId?.let { id -> state.dms.firstOrNull { it.id == id } }
    if (dm != null) DmChat(state, vm, dm) else FriendsHome(state, vm)
}

@Composable
private fun FriendsHome(state: UiState, vm: AppViewModel) {
    var query by remember { mutableStateOf("") }
    var homeTab by rememberSaveable { mutableStateOf("conversas") }
    var removeTarget by remember { mutableStateOf<Friend?>(null) }

    val pendingCount = state.incomingRequests.size + state.outgoingRequests.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Amigos", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "Converse em privado com quem você confia.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            IconButton(onClick = { vm.loadFriends() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Atualizar")
            }
        }

        // ------------------------- Adicionar amigo -------------------------
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                vm.searchUsers(it)
            },
            label = { Text("Adicionar amigo pelo @usuário") },
            placeholder = { Text("ex.: john") },
            leadingIcon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = {
                        query = ""
                        vm.searchUsers("")
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Limpar busca")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        if (query.isNotBlank()) {
            when {
                state.searchLoading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Buscando…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                state.userSearch.isNotEmpty() -> {
                    SectionCard(title = "Resultados") {
                        state.userSearch.forEach { u ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Avatar(u.displayName, 38.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(u.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "@${u.username}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                when (u.relation) {
                                    "none" -> Button(
                                        onClick = { vm.sendFriendRequest(u.username) },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                    ) { Text("Adicionar") }

                                    "outgoing" -> Text(
                                        text = "Pedido enviado",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )

                                    "incoming" -> TextButton(onClick = { homeTab = "pedidos" }) {
                                        Text("Te adicionou — ver")
                                    }

                                    else -> Text(
                                        text = "Amigos",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }

                else -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Nenhum usuário encontrado para \"${query.trim().removePrefix("@")}\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.sendFriendRequest(query) }) { Text("Enviar pedido") }
                }
            }
        }

        // ---------------------------- Abas internas ------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = homeTab == "conversas",
                onClick = { homeTab = "conversas" },
                label = { Text("Conversas" + if (state.dms.isNotEmpty()) " · ${state.dms.size}" else "") },
            )
            FilterChip(
                selected = homeTab == "amigos",
                onClick = { homeTab = "amigos" },
                label = { Text("Amigos" + if (state.friends.isNotEmpty()) " · ${state.friends.size}" else "") },
            )
            FilterChip(
                selected = homeTab == "pedidos",
                onClick = { homeTab = "pedidos" },
                label = { Text("Pedidos" + if (pendingCount > 0) " · $pendingCount" else "") },
            )
        }

        when (homeTab) {
            "conversas" -> ConversationsSection(state) { dmId -> vm.openDm(dmId) }
            "amigos" -> FriendsSection(
                state = state,
                onChat = { userId -> vm.openDmWithUser(userId) },
                onRemove = { friend -> removeTarget = friend },
            )
            else -> RequestsSection(
                state = state,
                onAccept = { id -> vm.acceptFriendRequest(id) },
                onDecline = { id -> vm.declineFriendRequest(id) },
                onCancel = { id -> vm.declineFriendRequest(id, wasOutgoing = true) },
            )
        }
    }

    removeTarget?.let { f ->
        ConfirmDialog(
            title = "Desfazer amizade?",
            text = "Você deixará de poder trocar mensagens diretas com ${f.displayName}. O histórico antigo continua salvo.",
            confirmLabel = "Desfazer",
            destructive = true,
            onConfirm = {
                vm.removeFriend(f.id)
                removeTarget = null
            },
            onDismiss = { removeTarget = null },
        )
    }
}

@Composable
private fun ConversationsSection(state: UiState, onOpen: (String) -> Unit) {
    if (state.dms.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.ChatBubbleOutline,
            title = "Nenhuma conversa ainda",
            description = "Aceite um amigo e toque em \"Conversar\" para começar.",
        )
        return
    }
    state.dms.forEach { dm ->
        val other = dm.user ?: return@forEach
        val unread = state.dmUnread[dm.id] ?: 0
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpen(dm.id) },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(other.displayName, 46.dp)
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = other.displayName,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (unread > 0) {
                            Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape) {
                                Text(
                                    text = unread.toString(),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = dm.lastMessage?.let { m ->
                            val prefix = if (m.author.id == state.user?.id) "Você: " else ""
                            prefix + m.content.ifBlank { "[imagem]" }
                        } ?: "Toque para conversar",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (unread > 0) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                dm.lastMessage?.let {
                    Text(
                        text = formatTime(it.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendsSection(state: UiState, onChat: (String) -> Unit, onRemove: (Friend) -> Unit) {
    if (state.friends.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.People,
            title = "Nenhum amigo ainda",
            description = "Busque uma pessoa pelo @usuário acima e envie um pedido de amizade.",
        )
        return
    }
    state.friends.forEach { f ->
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Avatar(f.displayName, 42.dp)
                Column(Modifier.weight(1f)) {
                    Text(f.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "@${f.username}" + if (f.since > 0) " • amigos desde ${formatDate(f.since)}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = { onChat(f.id) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) { Text("Conversar") }
                IconButton(onClick = { onRemove(f) }) {
                    Icon(
                        Icons.Default.PersonRemove,
                        contentDescription = "Desfazer amizade com ${f.displayName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun RequestCard(req: FriendRequest, incoming: Boolean, onAccept: () -> Unit, onDecline: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Avatar(req.user.displayName, 42.dp)
                Column(Modifier.weight(1f)) {
                    Text(req.user.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "@${req.user.username}" + if (req.createdAt > 0) " • ${formatTime(req.createdAt)}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (incoming) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAccept,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) { Text("Aceitar") }
                    OutlinedButton(
                        onClick = onDecline,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 6.dp),
                    ) { Text("Recusar") }
                }
            } else {
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) { Text("Cancelar pedido") }
            }
        }
    }
}

@Composable
private fun RequestsSection(
    state: UiState,
    onAccept: (String) -> Unit,
    onDecline: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    if (state.incomingRequests.isEmpty() && state.outgoingRequests.isEmpty()) {
        EmptyState(
            icon = Icons.Default.PersonAdd,
            title = "Nenhum pedido",
            description = "Pedidos que você enviar ou receber aparecem aqui.",
        )
        return
    }
    if (state.incomingRequests.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Pedidos recebidos",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), shape = RoundedCornerShape(50)) {
                Text(
                    text = state.incomingRequests.size.toString(),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        state.incomingRequests.forEach { req ->
            RequestCard(
                req = req,
                incoming = true,
                onAccept = { onAccept(req.id) },
                onDecline = { onDecline(req.id) },
            )
        }
    }
    if (state.outgoingRequests.isNotEmpty()) {
        Text(
            text = "Pedidos enviados",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = if (state.incomingRequests.isNotEmpty()) 4.dp else 0.dp),
        )
        state.outgoingRequests.forEach { req ->
            RequestCard(
                req = req,
                incoming = false,
                onAccept = {},
                onDecline = { onCancel(req.id) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DmChat(state: UiState, vm: AppViewModel, dm: DmConversation) {
    val other = dm.user ?: return
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val headerCount = if (state.hasMoreDmMessages && state.dmMessages.isNotEmpty()) 1 else 0
    val lastId = state.dmMessages.lastOrNull()?.id
    val loadingFirst = state.loadingDmMessages && state.dmMessages.isEmpty()

    LaunchedEffect(lastId, dm.id) {
        if (lastId != null && state.dmMessages.isNotEmpty()) {
            listState.scrollToItem(headerCount + state.dmMessages.size - 1)
        }
    }
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) {
        if (imeVisible && state.dmMessages.isNotEmpty()) {
            listState.scrollToItem(headerCount + state.dmMessages.size - 1)
        }
    }
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }

    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.closeDm() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar para amigos")
                }
                Avatar(other.displayName, 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = other.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "@${other.username} • mensagem direta",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (loadingFirst) {
                LoadingBubbles()
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.hasMoreDmMessages && state.dmMessages.isNotEmpty()) {
                        item(key = "load-more") {
                            TextButton(
                                onClick = { vm.loadOlderDmMessages() },
                                enabled = !state.loadingDmMessages,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.loadingDmMessages) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (state.loadingDmMessages) "Carregando…" else "Carregar mensagens anteriores")
                            }
                        }
                    }
                    if (state.dmMessages.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                icon = Icons.Outlined.ChatBubbleOutline,
                                title = "Comece a conversa",
                                description = "Mande um oi para ${other.displayName} 👋",
                                modifier = Modifier.padding(top = 32.dp),
                            )
                        }
                    }
                    itemsIndexed(state.dmMessages, key = { _, m -> m.id }) { index, msg ->
                        val prev = state.dmMessages.getOrNull(index - 1)
                        val showDate = prev == null || !isSameDay(prev.createdAt, msg.createdAt)
                        val showHeader = showDate ||
                            prev == null ||
                            prev.author.id != msg.author.id ||
                            (msg.createdAt - prev.createdAt) > 5 * 60_000
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (showDate) DaySeparator(formatDayLabel(msg.createdAt))
                            val mine = msg.author.id == state.user?.id
                            MessageRow(
                                author = msg.author,
                                content = msg.content,
                                attachmentUrl = msg.attachmentUrl,
                                createdAt = msg.createdAt,
                                baseUrl = state.baseUrl,
                                isMine = mine,
                                canDelete = mine,
                                showHeader = showHeader,
                                pending = msg.pending,
                                failed = msg.failed,
                                localImage = msg.localImage,
                                editedAt = msg.editedAt,
                                reactions = msg.reactions,
                                myId = state.user?.id,
                                canEdit = mine,
                                onDelete = { vm.deleteDmMessage(msg.id) },
                                onRetry = { vm.retryDmMessage(msg.id) },
                                onEdit = { vm.editDmMessage(msg.id, it) },
                                onReaction = { vm.toggleDmReaction(msg.id, it) },
                            )
                        }
                    }
                }
            }
            if (!atBottom && state.dmMessages.isNotEmpty() && !loadingFirst) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem(headerCount + state.dmMessages.size - 1)
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Ir para o fim")
                }
            }
        }

        state.dmTyping?.let { name -> TypingBubble(name) }
        MessageInput(
            resetKey = dm.id,
            placeholder = "Mensagem para ${other.displayName}",
            onSend = { text, img -> vm.sendDm(dm.id, text, img) },
            onTyping = { vm.sendDmTyping(dm.id) },
        )
    }
}
