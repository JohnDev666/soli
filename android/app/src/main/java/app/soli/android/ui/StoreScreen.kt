package app.soli.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.soli.android.data.Payment

@Composable
fun StoreScreen(state: UiState, vm: AppViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Soli+", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Apoie o projeto e ganhe benefícios.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { vm.loadStore() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Atualizar")
            }
        }

        val active = state.entitlements.firstOrNull { it.planCode == "soli_plus" }
        if (active != null) {
            Surface(color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f), shape = RoundedCornerShape(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text("Soli+ ativo até ${formatDate(active.endsAt)}", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Benefícios do Soli+", fontWeight = FontWeight.Bold)
                BenefitLine("Até 25 servidores (grátis: 5)")
                BenefitLine("Até 200 cargos por servidor (grátis: 20)")
                BenefitLine("Uploads de até 25 MB (grátis: 8 MB)")
                BenefitLine("Selo Soli+ no perfil")
            }
        }

        if (state.plans.isEmpty()) {
            Text("Carregando planos…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.plans.forEach { plan ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = plan.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${formatBRL(plan.priceCents)} / ${plan.durationDays} dias",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Text(plan.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = { vm.startPayment(plan.code) },
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.QrCode2, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pagar com Pix")
                    }
                }
            }
        }

        Text("Minhas cobranças", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (state.myPayments.isEmpty()) {
            Text("Nenhuma cobrança ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.myPayments.forEach { p -> PaymentCard(p) }

        Text(
            text = "Pagamento manual: depois de pagar o QR Code no app do seu banco, " +
                "o administrador confere o recebimento e confirma. A liberação chega na hora.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    state.activePayment?.let { payment -> PixDialog(payment, vm) }
}

@Composable
private fun BenefitLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PixDialog(payment: Payment, vm: AppViewModel) {
    val context = LocalContext.current
    val qr = remember(payment.qrPayload) { generateQrBitmap(payment.qrPayload, 720) }
    val paid = payment.status == "paid"
    val dead = payment.status == "expired" || payment.status == "canceled"

    AlertDialog(
        onDismissRequest = { vm.dismissPayment() },
        title = { Text(if (paid) "Pagamento confirmado 🎉" else "Pagar com Pix") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${payment.planName ?: payment.planCode} • ${formatBRL(payment.amountCents)}",
                    fontWeight = FontWeight.Bold,
                )
                if (paid) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(64.dp),
                    )
                    Text(
                        text = "Recebemos a confirmação do administrador. Benefício liberado!",
                        textAlign = TextAlign.Center,
                    )
                } else {
                    if (qr != null) {
                        Image(
                            bitmap = qr.asImageBitmap(),
                            contentDescription = "QR Code Pix",
                            modifier = Modifier
                                .size(240.dp)
                                .background(Color.White, RoundedCornerShape(8.dp))
                                .padding(8.dp),
                        )
                    }
                    Text(
                        text = "1. Abra o app do seu banco → Pix → Pagar com QR Code (ou Copia e Cola).\n" +
                            "2. Confira o valor e o recebedor.\n" +
                            "3. Toque em \"Já paguei\". O admin confere e libera na hora.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = payment.qrPayload,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .heightIn(max = 84.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { copyToClipboard(context, "Pix copia e cola", payment.qrPayload) }) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copiar código")
                        }
                        OutlinedButton(onClick = { vm.refreshActivePayment() }) {
                            Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Já paguei")
                        }
                    }
                    Text(
                        text = "txid: ${payment.txid} • expira ${formatDateTime(payment.expiresAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (dead) {
                        Text(
                            text = "Esta cobrança expirou ou foi cancelada. Gere uma nova na loja.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.dismissPayment() }) { Text("Fechar") } },
    )
}
