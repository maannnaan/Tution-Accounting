package com.batchledger.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batchledger.app.ui.components.BigActionButton
import com.batchledger.app.ui.settings.ReliabilityChecklist
import com.batchledger.app.ui.settings.ReliabilityStatus
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.util.rememberHaptics

private const val STEPS = 3

@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) { step-- }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(STEPS) { i ->
                    Box(
                        Modifier.weight(1f).height(4.dp).clip(CircleShape)
                            .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
            }
            AnimatedContent(step, transitionSpec = { fadeIn() togetherWith fadeOut() }, modifier = Modifier.weight(1f), label = "onboarding") { s ->
                when (s) {
                    0 -> WelcomeStep { step = 1 }
                    1 -> ProfileStep(vm) { step = 2 }
                    else -> PermissionStep(onDone)
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("Batch Ledger", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text("Every taka from every student, accounted for.", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(32.dp))
        Point(Icons.Filled.Sms, "bKash & Nagad, booked automatically", "When a guardian sends money with the student's ref code (like M10-04), the payment is credited and a receipt SMS goes out — no typing.")
        Point(Icons.Filled.Verified, "Know who owes what in one glance", "Month-by-month fee matrix, defaulter lists and one-tap reminders.")
        Point(Icons.Filled.CloudOff, "Works without internet", "Everything is saved on the phone first and synced when you're online.")
        Spacer(Modifier.weight(1f))
        BigActionButton("Get started", onNext, modifier = Modifier.padding(vertical = 24.dp))
    }
}

@Composable
private fun Point(icon: ImageVector, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Finance.paid.container), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Finance.paid.content)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProfileStep(vm: OnboardingViewModel, onNext: () -> Unit) {
    val p by vm.profile.collectAsStateWithLifecycle()
    val phoneKb = KeyboardOptions(keyboardType = KeyboardType.Phone)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Text("Your coaching centre", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Shown on receipts and in the SMS guardians receive. You can change this later in Settings.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        OutlinedTextField(p.centerName, { v -> vm.update { it.copy(centerName = v) } }, label = { Text("Centre / tutor name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(p.bkash, { v -> vm.update { it.copy(bkash = v) } }, label = { Text("bKash number guardians pay to") }, singleLine = true, keyboardOptions = phoneKb, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        OutlinedTextField(p.nagad, { v -> vm.update { it.copy(nagad = v) } }, label = { Text("Nagad number (optional)") }, singleLine = true, keyboardOptions = phoneKb, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        p.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.weight(1f))
        BigActionButton("Continue", { vm.saveProfile(onNext) }, modifier = Modifier.padding(vertical = 24.dp))
    }
}

@Composable
private fun PermissionStep(onDone: () -> Unit) {
    val haptics = rememberHaptics()
    var status by remember { mutableStateOf<ReliabilityStatus?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Text("Never miss a payment", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Android is strict about apps working in the background. Allow these so a bKash SMS that arrives at midnight is booked before you wake up.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        ReliabilityChecklist(showTips = false, onStatus = { status = it })
        Spacer(Modifier.weight(1f))
        val ok = status?.essentialsOk == true
        if (!ok) {
            Text(
                "You can skip this, but mobile-money payments will then need to be entered by hand.",
                style = MaterialTheme.typography.bodySmall, color = Finance.partial.content, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        }
        BigActionButton(
            text = if (ok) "Start using Batch Ledger" else "Continue anyway",
            onClick = { haptics.confirm(); onDone() },
            modifier = Modifier.padding(top = 12.dp),
            icon = if (ok) Icons.Filled.AutoAwesome else null,
        )
        Spacer(Modifier.height(24.dp))
    }
}
