package app.soli.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.soli.android.data.Payment
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val PT_BR = Locale("pt", "BR")

private val AUTHOR_COLORS = listOf(
    Color(0xFF7C6CFF),
    Color(0xFF4ADE80),
    Color(0xFFFBBF24),
    Color(0xFFF472B6),
    Color(0xFF38BDF8),
    Color(0xFFFB923C),
    Color(0xFFA78BFA),
    Color(0xFF2DD4BF),
)

fun authorColor(key: String): Color = AUTHOR_COLORS[(key.hashCode() and 0x7fffffff) % AUTHOR_COLORS.size]

/** Cores disponíveis para cargos. */
val ROLE_COLORS = listOf(
    "#7C6CFF", "#4ADE80", "#FBBF24", "#F472B6", "#38BDF8",
    "#FB923C", "#F87171", "#A78BFA", "#2DD4BF", "#9CA3AF",
)

fun parseColor(hex: String): Color =
    runCatching { Color(AndroidColor.parseColor(hex)) }.getOrDefault(Color(0xFF7C6CFF))

fun formatBRL(cents: Int): String = NumberFormat.getCurrencyInstance(PT_BR).format(cents / 100.0)

fun formatTime(ms: Long): String {
    val cal = Calendar.getInstance()
    val today = cal.get(Calendar.YEAR) to cal.get(Calendar.DAY_OF_YEAR)
    cal.timeInMillis = ms
    val sameDay = today == (cal.get(Calendar.YEAR) to cal.get(Calendar.DAY_OF_YEAR))
    val pattern = if (sameDay) "HH:mm" else "dd/MM HH:mm"
    return SimpleDateFormat(pattern, PT_BR).format(Date(ms))
}

fun formatDateTime(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", PT_BR).format(Date(ms))

fun formatDate(ms: Long): String = SimpleDateFormat("dd/MM/yyyy", PT_BR).format(Date(ms))

@Composable
fun Avatar(name: String, size: Dp = 40.dp, color: Color = authorColor(name)) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifEmpty { "?" },
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.42f).sp,
        )
    }
}

@Composable
fun StatusChip(status: String) {
    val (label, color) = when (status) {
        "paid" -> "Pago" to Color(0xFF4ADE80)
        "pending" -> "Aguardando" to Color(0xFFFBBF24)
        "expired" -> "Expirado" to Color(0xFF9CA3AF)
        "canceled" -> "Cancelado" to Color(0xFFF87171)
        else -> status to Color(0xFF9CA3AF)
    }
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun PaymentCard(p: Payment, showUser: Boolean = false) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = p.planName ?: p.planCode,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(p.status)
            }
            if (showUser && p.user != null) {
                Text(
                    text = "${p.user.displayName} (@${p.user.username})",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                text = "${formatBRL(p.amountCents)} • txid ${p.txid}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Criado em ${formatDateTime(p.createdAt)}" +
                    (p.paidAt?.let { " • pago em ${formatDateTime(it)}" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun generateQrBitmap(content: String, size: Int = 720): Bitmap? = try {
    val hints = mapOf(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.CHARACTER_SET to "UTF-8",
    )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val offset = y * size
        for (x in 0 until size) {
            pixels[offset + x] = if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
} catch (e: Exception) {
    null
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S) {
        Toast.makeText(context, "Copiado!", Toast.LENGTH_SHORT).show()
    }
}
