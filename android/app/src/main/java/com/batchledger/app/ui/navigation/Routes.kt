package com.batchledger.app.ui.navigation

import kotlinx.serialization.Serializable

@Serializable data object DashboardRoute
@Serializable data object BatchesRoute
@Serializable data object SmsInboxRoute
@Serializable data object ExpensesRoute
@Serializable data class BatchRosterRoute(val batchId: String)
@Serializable data class StudentRoute(val studentId: String)
@Serializable data class StudentEditRoute(val studentId: String? = null, val batchId: String? = null)
@Serializable data class DuesRoute(val batchId: String? = null)
@Serializable data object ReportsRoute
@Serializable data object SettingsRoute
