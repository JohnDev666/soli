package app.soli.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.soli.android.data.UpdateLevel

/** Há uma versão mais nova no servidor do que a instalada neste app? */
fun isUpdateAvailable(state: UiState): Boolean =
    (state.updateInfo?.versionCode ?: 0) > state.currentVersionCode

private fun formatSize(bytes: Long): String =
    if (bytes <= 0) "" else "%.1f MB".format(bytes / 1024.0 / 1024.0)

/** Faixa no topo do app avisando que há atualização (opcional ou recomendada, nunca bloqueia). */
@Composable
fun UpdateBanner(state: UiState, vm: AppViewModel) {
    val info = state.updateInfo ?: return
    if (!isUpdateAvailable(state)) return
    val recommended = state.updateLevel == UpdateLevel.RECOMMENDED
    Surface(
        color = if (recommended) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { vm.openUpdateDialog() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = if (recommended) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (recommended) "Atualização recomendada: versão ${info.version}"
                    else "Novidades na versão ${info.version}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Você está na ${state.currentVersion} • toque para ver o que mudou",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Ver",
                color = if (recommended) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Diálogo com versão atual, versão mais recente, changelog e botão de atualizar. */
@Composable
fun UpdateDialog(state: UiState, vm: AppViewModel) {
    if (!state.showUpdateDialog) return
    val info = state.updateInfo
    val available = isUpdateAvailable(state)

    AlertDialog(
        onDismissRequest = { if (!state.downloadingUpdate) vm.closeUpdateDialog() },
        icon = {
            Icon(
                Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(if (available) "Atualização disponível" else "Versão do aplicativo") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row {
                            Text(
                                text = "Sua versão:",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = state.currentVersion,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Row {
                            Text(
                                text = "Versão mais recente:",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = info?.version ?: "—",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (available) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                if (!available) {
                    Text(
                        text = "Você já está na versão mais recente. Veja abaixo o que veio nas últimas atualizações.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val notes = info?.notes.orEmpty()
                if (notes.isEmpty()) {
                    Text(
                        text = "Carregando novidades…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                notes.forEachIndexed { index, note ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Versão ${note.version}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (index == 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            if (note.date.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = note.date,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (index == 0 && available) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(50),
                                ) {
                                    Text(
                                        text = "NOVA",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                        note.items.forEach { item ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text(item, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (index < notes.size - 1) HorizontalDivider()
                }

                if (available && info != null) {
                    val size = formatSize(info.sizeBytes)
                    if (state.downloadingUpdate) {
                        LinearProgressIndicator(
                            progress = { state.downloadProgress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "Baixando… ${state.downloadProgress}%" + if (size.isNotEmpty()) " de $size" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (info.apkUrl == null) {
                        Text(
                            text = "O APK desta versão ainda não foi publicado no servidor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (size.isNotEmpty()) {
                        Text(
                            text = "Tamanho do download: $size",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (available && info != null) {
                Button(
                    onClick = { vm.downloadAndInstallUpdate() },
                    enabled = !state.downloadingUpdate && info.apkUrl != null,
                ) {
                    Text(
                        when {
                            state.downloadingUpdate -> "Baixando… ${state.downloadProgress}%"
                            info.apkUrl == null -> "APK indisponível"
                            else -> "Atualizar agora"
                        }
                    )
                }
            } else {
                TextButton(onClick = { vm.closeUpdateDialog() }) { Text("Fechar") }
            }
        },
        dismissButton = {
            if (available && info != null) {
                TextButton(
                    onClick = { vm.closeUpdateDialog() },
                    enabled = !state.downloadingUpdate,
                ) { Text("Depois") }
            }
        },
    )
}

/**
 * Tela de atualização obrigatória: o app está abaixo da versão mínima e não
 * pode ser usado até atualizar. Bloqueia todo o resto do aplicativo.
 */
@Composable
fun MandatoryUpdateScreen(state: UiState, vm: AppViewModel) {
    val info = state.mandatoryUpdate ?: return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.height(56.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Atualização obrigatória",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "A versão ${info.installed ?: state.currentVersion} do Soli não é mais " +
                    "compatível com o servidor" +
                    (info.minimum?.let { " (mínima: $it)" } ?: "") +
                    ". Atualize para continuar usando.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            info.message?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            if (state.downloadingUpdate) {
                LinearProgressIndicator(
                    progress = { state.downloadProgress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Baixando… ${state.downloadProgress}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Button(onClick = { vm.downloadMandatoryUpdate() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Atualizar agora")
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { vm.retryManifest() }, enabled = !state.downloadingUpdate) {
                Text("Já atualizei — verificar de novo")
            }
            if (state.error != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.height(18.dp),
                        )
                        Text(
                            text = state.error,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}
