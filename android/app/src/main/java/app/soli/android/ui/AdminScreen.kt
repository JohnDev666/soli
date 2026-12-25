package app.soli.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.soli.android.data.Payment

@Composable
fun AdminScreen(state: UiState, vm: AppViewModel) {
    val pending = state.adminPayments.filter { it.status == "pending" }
    val others = state.adminPayments.filter { it.status != "pending" }
    var action by remember { mutableStateOf<Pair<Payment, String>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Pagamentos Pix",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Confirme somente depois de conferir o extrato.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.loadAdmin() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Atualizar")
            }
        }

        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 2.dp),
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Confira o valor e o txid no extrato ou comprovante do Pix no app do seu banco antes de confirmar. " +
                    "A confirmação libera o benefício na hora e não pode ser desfeita.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Aguardando confirmação",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Surface(
                color = if (pending.isNotEmpty()) MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    text = pending.size.toString(),
                    color = if (pending.isNotEmpty()) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                )
            }
        }

        if (pending.isNotEmpty()) {
            val total = pending.sumOf { it.amountCents }
            Surface(
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${pending.size} pagamento(s) aguardando • total ${formatBRL(total)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        if (pending.isEmpty()) {
            SectionCard {
                EmptyState(
                    icon = Icons.Outlined.CheckCircle,
                    title = "Nenhum pagamento pendente",
                    description = "Quando alguém gerar um Pix, a cobrança aparece aqui para você conferir.",
                )
            }
        }
        pending.forEach { p ->
            AdminPaymentCard(
                p = p,
                onConfirm = { action = p to "confirm" },
                onCancel = { action = p to "cancel" },
            )
        }

        Text(
            text = "Histórico",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (others.isEmpty()) {
            SectionCard {
                EmptyState(
                    icon = Icons.Outlined.ReceiptLong,
                    title = "Nada por aqui ainda",
                    description = "Pagamentos confirmados, cancelados ou expirados ficam neste histórico.",
                )
            }
        }
        others.forEach { p -> PaymentCard(p, showUser = true) }
    }

    action?.let { (p, kind) ->
        val who = "${p.user?.displayName ?: "Usuário"} (@${p.user?.username ?: "?"})"
        if (kind == "confirm") {
            ConfirmDialog(
                title = "Confirmar pagamento?",
                text = "Confirmar ${formatBRL(p.amountCents)} de $who. " +
                    "O benefício do Soli+ é liberado na hora e essa ação não pode ser desfeita.",
                confirmLabel = "Confirmar pagamento",
                onConfirm = {
                    vm.confirmPayment(p.id)
                    action = null
                },
                onDismiss = { action = null },
            )
        } else {
            ConfirmDialog(
                title = "Cancelar cobrança?",
                text = "A cobrança de ${formatBRL(p.amountCents)} de $who será cancelada e não poderá mais ser paga.",
                confirmLabel = "Cancelar cobrança",
                dismissLabel = "Voltar",
                destructive = true,
                onConfirm = {
                    vm.cancelPayment(p.id)
                    action = null
                },
                onDismiss = { action = null },
            )
        }
    }
}

@Composable
private fun AdminPaymentCard(p: Payment, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Avatar(p.user?.displayName ?: "?", 38.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = p.user?.displayName ?: "Usuário",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = "@${p.user?.username ?: "?"} • ${p.planName ?: p.planCode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = formatBRL(p.amountCents),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "txid: ${p.txid}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = "Criado em ${formatDateTime(p.createdAt)} • expira em ${formatDateTime(p.expiresAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Confirmar")
                }
                OutlinedButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) { Text("Cancelar") }
            }
        }
    }
}
