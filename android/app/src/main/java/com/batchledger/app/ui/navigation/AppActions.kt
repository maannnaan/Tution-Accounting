package com.batchledger.app.ui.navigation

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * App-wide actions any screen can trigger. The sheets behind them live once in AppRoot, so
 * Quick Collect, the 2-tap Collect sheet and the transaction detail sheet behave identically
 * from every entry point.
 */
class AppActions(
    val openQuickCollect: () -> Unit,
    val collect: (studentId: String, presetAmountPaisa: Long?) -> Unit,
    val openTransaction: (transactionId: String) -> Unit,
    val message: (text: String, actionLabel: String?, onAction: (() -> Unit)?) -> Unit,
)

val LocalAppActions = staticCompositionLocalOf<AppActions> { error("AppActions not provided") }
