package app.soli.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.soli.android.data.DmConversation
import app.soli.android.data.Friend

@Composable
fun FriendsScreen(state: UiState, vm: AppViewModel) {
    val dm = state.openDmId?.let { id -> state.dms.firstOrNull { it.id == id } }
    if (dm != null) DmChat(state, vm, dm) else FriendsHome(state, vm)
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun FriendsHome(state: UiState, vm: AppViewModel) {
    var query by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<Friend?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.searchLoading) {
            Text(
                text = "Buscando…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.userSearch.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.userSearch.forEach { u ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Avatar(u.displayName, 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(u.displayName, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "@${u.username}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            when (u.relation) {
                                "none" -> Button(
                                    onClick = { vm.sendFriendRequest(u.username) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) { Text("Adicionar") }

                                "outgoing" -> Text(
                                    text = "Pedido enviado",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                "incoming" -> Text(
                                    text = "Te adicionou",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )

                                else -> Text(
                                    text = "Amigos",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
            }
        } else if (query.isNotBlank() && !state.searchLoading) {
            Row(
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

        // ------------------------- Pedidos recebidos -----------------------
        if (state.incomingRequests.isNotEmpty()) {
            SectionTitle("Pedidos recebidos (${state.incomingRequests.size})")
            state.incomingRequests.forEach { req ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Avatar(req.user.displayName, 38.dp)
                        Column(Modifier.weight(1f)) {
                            Text(req.user.displayName, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "@${req.user.username}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = { vm.acceptFriendRequest(req.id) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) { Text("Aceitar") }
                        TextButton(onClick = { vm.declineFriendRequest(req.id) }) { Text("Recusar") }
                    }
                }
            }
        }

        // ------------------------- Pedidos enviados ------------------------
        if (state.outgoingRequests.isNotEmpty()) {
            SectionTitle("Pedidos enviados")
            state.outgoingRequests.forEach { req ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Avatar(req.user.displayName, 34.dp)
                    Column(Modifier.weight(1f)) {
                        Text(req.user.displayName, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "@${req.user.username} • aguardando resposta",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { vm.declineFriendRequest(req.id, wasOutgoing = true) }) {
                        Text("Cancelar")
                    }
                }
            }
        }

        // ------------------------- Conversas diretas -----------------------
        SectionTitle("Conversas")
        if (state.dms.isEmpty()) {
            Text(
                text = "Nenhuma conversa ainda. Aceite um amigo e toque em \"Conversar\".",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            state.dms.forEach { dm ->
                val other = dm.user ?: return@forEach
                val unread = state.dmUnread[dm.id] ?: 0
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.openDm(dm.id) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Avatar(other.displayName, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(other.displayName, fontWeight = FontWeight.SemiBold)
                                if (unread > 0) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = unread.toString(),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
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

        // ------------------------------ Amigos -----------------------------
        SectionTitle("Amigos (${state.friends.size})")
        if (state.friends.isEmpty()) {
            Text(
                text = "Você ainda não tem amigos. Busque pelo @usuário acima e envie um pedido.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            state.friends.forEach { f ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Avatar(f.displayName, 38.dp)
                    Column(Modifier.weight(1f)) {
                        Text(f.displayName, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "@${f.username}" + if (f.since > 0) " • amigos desde ${formatDate(f.since)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { vm.openDmWithUser(f.id) }) { Text("Conversar") }
                    IconButton(onClick = { confirmRemove = f }) {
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

    confirmRemove?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Desfazer amizade?") },
            text = { Text("Você deixará de poder trocar mensagens diretas com ${f.displayName}.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.removeFriend(f.id)
                    confirmRemove = null
                }) { Text("Desfazer") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun DmChat(state: UiState, vm: AppViewModel, dm: DmConversation) {
    val other = dm.user ?: return
    val listState = rememberLazyListState()
    val lastId = state.dmMessages.lastOrNull()?.id

    LaunchedEffect(lastId, dm.id) {
        if (lastId != null) {
            val header = if (state.hasMoreDmMessages) 1 else 0
            listState.animateScrollToItem(header + state.dmMessages.size - 1)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.closeDm() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar para amigos")
            }
            Avatar(other.displayName, 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = other.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "@${other.username} • mensagem direta",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.hasMoreDmMessages && state.dmMessages.isNotEmpty()) {
                item(key = "load-more") {
                    TextButton(
                        onClick = { vm.loadOlderDmMessages() },
                        enabled = !state.loadingDmMessages,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.loadingDmMessages) "Carregando…" else "Carregar mensagens anteriores")
                    }
                }
            }
            if (state.dmMessages.isEmpty() && !state.loadingDmMessages) {
                item(key = "empty") {
                    Text(
                        text = "Comece a conversa com ${other.displayName} 👋",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            items(state.dmMessages, key = { it.id }) { msg ->
                MessageRow(
                    author = msg.author,
                    content = msg.content,
                    attachmentUrl = msg.attachmentUrl,
                    createdAt = msg.createdAt,
                    baseUrl = state.baseUrl,
                    isMine = msg.author.id == state.user?.id,
                    canDelete = msg.author.id == state.user?.id,
                    onDelete = { vm.deleteDmMessage(msg.id) },
                )
            }
        }

        state.dmTyping?.let { name ->
            Text(
                text = "$name está digitando…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        MessageInput(
            resetKey = dm.id,
            placeholder = "Mensagem para ${other.displayName}",
            onSend = { text, img -> vm.sendDm(dm.id, text, img) },
            onTyping = { vm.sendDmTyping(dm.id) },
        )
    }
}
