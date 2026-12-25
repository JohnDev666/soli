package app.soli.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ProfileScreen(state: UiState, vm: AppViewModel) {
    val user = state.user ?: return
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(user.displayName, 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(user.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("@${user.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (user.isAdmin) {
                Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), shape = RoundedCornerShape(50)) {
                    Text(
                        text = "Administrador",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (state.entitlements.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
                    Text(
                        text = "Soli+",
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Plano e benefícios", fontWeight = FontWeight.SemiBold)
                if (state.entitlements.isEmpty()) {
                    Text(
                        text = "Plano gratuito: até 5 servidores e 20 cargos por servidor. Assine o Soli+ na aba Loja.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Plano Soli+: até 25 servidores e 200 cargos por servidor.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.entitlements.forEach { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${e.planName} — até ${formatDate(e.endsAt)}")
                    }
                }
            }
        }

        val updateAvailable = isUpdateAvailable(state)
        val latest = state.updateInfo
        LaunchedEffect(Unit) {
            if (latest == null && !state.checkingUpdate) vm.checkForUpdate(silent = true)
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Aplicativo", fontWeight = FontWeight.SemiBold)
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
                    OutlinedButton(
                        onClick = { vm.openUpdateDialog() },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(if (updateAvailable) "Ver novidades e atualizar" else "Ver novidades")
                    }
                    TextButton(
                        onClick = { vm.checkForUpdate(silent = false) },
                        enabled = !state.checkingUpdate,
                    ) { Text("Verificar") }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Conexão", fontWeight = FontWeight.SemiBold)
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
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(onClick = { vm.logout() }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.AutoMirrored.Filled.Logout, null)
            Spacer(Modifier.width(8.dp))
            Text("Sair da conta")
        }
        Text(
            text = "Soli ${state.currentVersion} — app nativo Android • servidor local",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
