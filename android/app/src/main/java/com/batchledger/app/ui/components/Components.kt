package com.batchledger.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.data.local.relation.TransactionWithStudent
import com.batchledger.app.domain.model.DueStatus
import com.batchledger.app.domain.model.MonthStatus
import com.batchledger.app.domain.model.PaymentChannel
import com.batchledger.app.domain.model.Verification
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.FinanceColors
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.theme.Tone

// ------------------------------------------------------------------ money

@Composable
fun MoneyText(
    poisha: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = MoneyStyles.medium,
    color: Color = Color.Unspecified,
    strike: Boolean = false,
) {
    Text(
        text = Money.format(poisha),
        modifier = modifier,
        style = style,
        color = color,
        maxLines = 1,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
    )
}

// ------------------------------------------------------------------ status semantics

fun FinanceColors.forDue(status: DueStatus): Tone = when (status) {
    DueStatus.PAID -> paid
    DueStatus.PARTIAL -> partial
    DueStatus.DUE -> overdue
    DueStatus.ADVANCE -> advance
    DueStatus.NO_CHARGES -> neutral
}

fun FinanceColors.forMonth(status: MonthStatus): Tone = when (status) {
    MonthStatus.PAID, MonthStatus.WAIVED -> paid
    MonthStatus.PARTIAL -> partial
    MonthStatus.UNPAID -> overdue
    MonthStatus.ADVANCE -> advance
    MonthStatus.UPCOMING, MonthStatus.NO_FEE, MonthStatus.NOT_ENROLLED -> neutral
}

@Composable
fun StatusPill(text: String, tone: Tone, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tone.container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = tone.content, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, color = tone.content, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** Live due badge: "Due ৳1,500" coral · "Partial ৳500" amber · "Paid" emerald · "Adv ৳200" indigo. */
@Composable
fun DueBadge(balancePaisa: Long, status: DueStatus, modifier: Modifier = Modifier) {
    val tone = Finance.forDue(status)
    val text = when (status) {
        DueStatus.PAID -> "Paid"
        DueStatus.PARTIAL -> "Partial · ${Money.format(balancePaisa)}"
        DueStatus.DUE -> "Due ${Money.format(balancePaisa)}"
        DueStatus.ADVANCE -> "Adv ${Money.format(-balancePaisa)}"
        DueStatus.NO_CHARGES -> "No dues"
    }
    StatusPill(text, tone, modifier)
}

// ------------------------------------------------------------------ avatar

private val AvatarPalette = listOf(
    Color(0xFF3A5583), Color(0xFF0F766E), Color(0xFF7C3AED), Color(0xFFB45309),
    Color(0xFFBE185D), Color(0xFF0369A1), Color(0xFF4D7C0F), Color(0xFF9F1239),
)

@Composable
fun InitialsAvatar(name: String, modifier: Modifier = Modifier, size: Dp = 44.dp, ring: Color? = null) {
    val initials = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }.ifEmpty { "?" }
    val bg = AvatarPalette[(name.hashCode() and 0x7fffffff) % AvatarPalette.size]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
    }
}

// ------------------------------------------------------------------ layout helpers

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            FilledTonalButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(actionLabel) }
        }
    }
}

// ------------------------------------------------------------------ skeleton loading

@Composable
fun shimmerBrush(): Brush {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlight = MaterialTheme.colorScheme.surfaceContainerLow
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -400f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer-x",
    )
    return Brush.linearGradient(listOf(base, highlight, base), start = Offset(x, 0f), end = Offset(x + 400f, 200f))
}

@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, brush: Brush = shimmerBrush()) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(brush))
}

@Composable
fun SkeletonList(rows: Int = 6, modifier: Modifier = Modifier) {
    val brush = shimmerBrush()
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(rows) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(brush))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    SkeletonBlock(Modifier.fillMaxWidth(0.6f).height(14.dp), brush)
                    Spacer(Modifier.height(8.dp))
                    SkeletonBlock(Modifier.fillMaxWidth(0.35f).height(11.dp), brush)
                }
                SkeletonBlock(Modifier.width(64.dp).height(22.dp), brush)
            }
        }
    }
}

// ------------------------------------------------------------------ metric + banner

@Composable
fun MetricTile(
    label: String,
    poisha: Long,
    tone: Tone,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    caption: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.heightIn(min = 104.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        onClick = onClick ?: {},
        enabled = onClick != null,
    ) {
        Column(Modifier.padding(12.dp)) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(tone.container),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = tone.content, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(Money.format(poisha), style = MoneyStyles.medium, color = tone.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (caption != null) {
                Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
fun AlertBanner(
    icon: ImageVector,
    title: String,
    message: String,
    tone: Tone,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = tone.container,
        onClick = onClick,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tone.content)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = tone.content)
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
            Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = tone.content)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = tone.content)
        }
    }
}

// ------------------------------------------------------------------ transactions

@Composable
fun ChannelIcon(channel: PaymentChannel, modifier: Modifier = Modifier) {
    val (icon, color) = when (channel) {
        PaymentChannel.BKASH -> Icons.Filled.PhoneAndroid to Color(0xFFE2136E)
        PaymentChannel.NAGAD -> Icons.Filled.PhoneAndroid to Color(0xFFF26522)
        PaymentChannel.ROCKET -> Icons.Filled.PhoneAndroid to Color(0xFF8C3494)
        PaymentChannel.BANK -> Icons.Filled.AccountBalance to MaterialTheme.colorScheme.secondary
        PaymentChannel.CASH, PaymentChannel.OTHER -> Icons.Filled.Payments to Finance.paid.content
    }
    Box(
        modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = channel.label, tint = color, modifier = Modifier.size(22.dp)) }
}

@Composable
fun TransactionRow(
    item: TransactionWithStudent,
    onClick: () -> Unit,
    onShare: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val tx = item.tx
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelIcon(tx.channel)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.studentName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val verified = when (tx.verification) {
                Verification.AUTO_VERIFIED -> " · Auto ✓"
                Verification.MANUALLY_MATCHED -> " · Matched"
                Verification.MANUAL_ENTRY -> ""
            }
            Text(
                "${item.refCode} · ${tx.channel.label}$verified · ${Periods.formatDateTime(tx.receivedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        MoneyText(
            tx.amountPaisa,
            style = MoneyStyles.medium,
            color = if (tx.voided) MaterialTheme.colorScheme.onSurfaceVariant else Finance.paid.content,
            strike = tx.voided,
        )
        if (onShare != null) {
            IconButton(onClick = onShare) {
                Icon(Icons.Outlined.Share, contentDescription = "Share receipt", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ------------------------------------------------------------------ primary action

@Composable
fun BigActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), color = content, strokeWidth = 2.5.dp)
        } else {
            if (icon != null) {
                Icon(icon, null)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}
