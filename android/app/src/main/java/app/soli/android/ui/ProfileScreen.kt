package app.soli.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ProfileScreen(state: UiState, vm: AppViewModel) {
    val user = state.user ?: return
    var confirmLogout by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Cabeçalho com a identidade da marca
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(SoliBrandBrush)
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(user.displayName, 72.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = user.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "@${user.username}",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (user.isAdmin) {
                            Surface(
                                color = Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    text = "Administrador",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }
                        if (state.entitlements.isNotEmpty()) {
                            Surface(
                                color = Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    text = "Soli+",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Aparência
        SectionCard(title = "Aparência", trailing = {
            Icon(
                Icons.Outlined.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }) {
            Text(
                text = "Escolha como o Soli deve aparecer. \"Sistema\" segue o tema do celular.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.themeMode == "system",
                    onClick = { vm.setThemeMode("system") },
                    label = { Text("Sistema") },
                )
                FilterChip(
                    selected = state.themeMode == "dark",
                    onClick = { vm.setThemeMode("dark") },
                    label = { Text("Escuro") },
                )
                FilterChip(
                    selected = state.themeMode == "light",
                    onClick = { vm.setThemeMode("light") },
                    label = { Text("Claro") },
                )
            }
        }

        // Plano
        SectionCard(title = "Plano e benefícios") {
            if (state.entitlements.isEmpty()) {
                Text(
                    text = "Plano gratuito: até 5 servidores e 20 cargos por servidor. Assine o Soli+ na aba Soli+.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(
                    text = "Plano Soli+: até 25 servidores, 200 cargos por servidor e uploads de 25 MB.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.entitlements.forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.CheckCircle,
                        null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("${e.planName} — ativo até ${formatDate(e.endsAt)}")
                }
            }
        }

        // Aplicativo
        val updateAvailable = isUpdateAvailable(state)
        val latest = state.updateInfo
        LaunchedEffect(Unit) {
            if (latest == null && !state.checkingUpdate) vm.checkForUpdate(silent = true)
        }
        SectionCard(title = "Aplicativo", trailing = {
            Icon(
                Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = if (updateAvailable) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }) {
            Text(
                text = "Versão instalada: ${state.currentVersion} (código ${state.currentVersionCode})",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = when {
                    state.checkingUpdate -> "Verificando atualizações…"
                    latest == null -> "Não foi possível verificar atualizações agora."
                    updateAvailable -> "Nova versão ${latest.version} disponível no servidor."
                    else -> "Você está na versão mais recente (${latest.version})."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (updateAvailable) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (updateAvailable) FontWeight.SemiBold else FontWeight.Normal,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { vm.openUpdateDialog() },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(if (updateAvailable) "Ver novidades e atualizar" else "Ver novidades")
                }
                TextButton(
                    onClick = { vm.checkForUpdate(silent = false) },
                    enabled = !state.checkingUpdate,
                ) { Text("Verificar") }
            }
        }

        // Conexão
        SectionCard(title = "Conexão") {
            Text("Servidor: ${state.baseUrl}", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = if (state.connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.size(8.dp),
                ) {}
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (state.connected) "Tempo real conectado" else "Tempo real desconectado (reconectando…)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(2.dp))
        OutlinedButton(
            onClick = { confirmLogout = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, null)
            Spacer(Modifier.width(8.dp))
            Text("Sair da conta")
        }
        Text(
            text = "Soli ${state.currentVersion} — app nativo Android • servidor local",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "Sair da conta?",
            text = "Você precisará entrar de novo com usuário e senha. Suas conversas continuam salvas no servidor.",
            confirmLabel = "Sair",
            destructive = true,
            onConfirm = {
                confirmLogout = false
                vm.logout()
            },
            onDismiss = { confirmLogout = false },
        )
    }
}
