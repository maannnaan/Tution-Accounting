package com.batchledger.app.ui.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmsFailed
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.core.Money
import com.batchledger.app.data.repository.DashRange
import com.batchledger.app.ui.components.AlertBanner
import com.batchledger.app.ui.components.EmptyState
import com.batchledger.app.ui.components.MetricTile
import com.batchledger.app.ui.components.SectionHeader
import com.batchledger.app.ui.components.SkeletonBlock
import com.batchledger.app.ui.components.SkeletonList
import com.batchledger.app.ui.components.TransactionRow
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.theme.MoneyStyles
import com.batchledger.app.ui.theme.Navy20
import com.batchledger.app.ui.theme.Navy40
import com.batchledger.app.ui.util.Share
import kotlinx.coroutines.launch
import java.time.LocalTime

@Composable
fun DashboardScreen(
    onOpenDues: () -> Unit,
    onOpenSmsInbox: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: DashboardViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val actions = LocalAppActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        val hour = LocalTime.now().hour
                        Text(
                            when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(state.centerName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenReports) { Icon(Icons.Filled.Insights, "Reports") }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, "Settings") }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (state.loading) {
                Column(Modifier.padding(16.dp)) {
                    SkeletonBlock(Modifier.fillMaxWidth().height(170.dp))
                    Spacer(Modifier.height(12.dp))
                    SkeletonBlock(Modifier.fillMaxWidth().height(100.dp))
                    SkeletonList(rows = 5)
                }
                return@PullToRefreshBox
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                item {
                    HeroCard(state, vm::setRange, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricTile(
                            label = "Collected",
                            poisha = state.collectedPaisa,
                            tone = Finance.paid,
                            icon = Icons.Filled.Savings,
                            caption = state.range.label,
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "Pending dues",
                            poisha = state.dues.totalDuePaisa,
                            tone = Finance.overdue,
                            icon = Icons.Filled.PendingActions,
                            caption = "${state.dues.defaulterCount} students ›",
                            onClick = onOpenDues,
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "Expenses",
                            poisha = state.monthExpensePaisa,
                            tone = Finance.partial,
                            icon = Icons.Filled.ReceiptLong,
                            caption = "This month",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (state.needsReview > 0) {
                    item {
                        AlertBanner(
                            icon = Icons.Filled.MarkEmailUnread,
                            title = "${state.needsReview} unmatched payment${if (state.needsReview > 1) "s" else ""}",
                            message = "bKash/Nagad money arrived without a matching ref code",
                            tone = Finance.partial,
                            actionLabel = "Review",
                            onClick = onOpenSmsInbox,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
                if (state.failedSms > 0) {
                    item {
                        AlertBanner(
                            icon = Icons.Filled.SmsFailed,
                            title = "${state.failedSms} confirmation SMS failed",
                            message = "Guardians haven't been notified yet",
                            tone = Finance.overdue,
                            actionLabel = "Retry",
                            onClick = { vm.retryFailedSms { n -> actions.message("$n message(s) queued again", null, null) } },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
                item {
                    SectionHeader("Live activity", Modifier.padding(start = 16.dp, end = 4.dp))
                }
                if (state.recent.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Filled.Wallet,
                            title = "No payments yet",
                            message = "Collect a cash fee, or let bKash/Nagad payment SMS arrive. They'll appear here instantly.",
                            actionLabel = "Collect a fee",
                            onAction = actions.openQuickCollect,
                        )
                    }
                }
                items(state.recent, key = { it.tx.id }) { item ->
                    TransactionRow(
                        item = item,
                        onClick = { actions.openTransaction(item.tx.id) },
                        onShare = { scope.launch { Share.file(context, vm.receipt(item), "application/pdf", "Share receipt") } },
                    )
                    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun HeroCard(state: DashboardState, onRange: (DashRange) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Navy20, Navy40)))
            .padding(20.dp),
    ) {
        Column {
            Text("Net cash in hand", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.75f))
            AnimatedContent(state.netPaisa, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "net") { net ->
                Text(Money.format(net), style = MoneyStyles.hero, color = if (net < 0) Color(0xFFFFB4AB) else Color.White, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ArrowDownward, null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(16.dp))
                Text(" In ${Money.format(state.collectedPaisa)}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(16.dp))
                Icon(Icons.Filled.ArrowUpward, null, tint = Color(0xFFFF9A8F), modifier = Modifier.size(16.dp))
                Text(" Out ${Money.format(state.spentPaisa)}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(4.dp),
            ) {
                DashRange.entries.forEach { r ->
                    val selected = r == state.range
                    val alpha by animateFloatAsState(if (selected) 1f else 0f, label = "seg")
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = alpha))
                            .clickable { onRange(r) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            r.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Navy20 else Color.White,
                        )
                    }
                }
            }
        }
    }
}

