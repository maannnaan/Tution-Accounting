package com.batchledger.app.export

import android.content.Context
import android.graphics.Paint
import com.batchledger.app.core.Csv
import com.batchledger.app.core.Money
import com.batchledger.app.core.Periods
import com.batchledger.app.core.Phone
import com.batchledger.app.data.local.relation.StudentAccount
import com.batchledger.app.data.local.relation.TransactionWithStudent
import com.batchledger.app.data.prefs.AppSettings
import com.batchledger.app.data.prefs.SettingsRepository
import com.batchledger.app.data.repository.BatchSheet
import com.batchledger.app.data.repository.PnlReport
import com.batchledger.app.domain.engine.FeeAllocator
import com.batchledger.app.domain.engine.LedgerBuilder
import com.batchledger.app.domain.engine.LedgerType
import com.batchledger.app.domain.engine.MonthCell
import com.batchledger.app.domain.model.MonthStatus
import com.batchledger.app.export.PdfCanvas.Col
import com.batchledger.app.export.XlsxWriter.Cell
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Produces shareable PDF / XLSX / CSV files in cache/exports (exposed via FileProvider). */
@Singleton
class ReportExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    private val stamp get() = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US))

    private fun out(name: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        // Old exports are disposable; keep the folder from growing forever.
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3L * 24 * 3600 * 1000 }?.forEach { it.delete() }
        return File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
    }

    private fun tone(status: MonthStatus): Pair<Int, Int> = when (status) {
        MonthStatus.PAID, MonthStatus.WAIVED -> PdfCanvas.EMERALD to PdfCanvas.EMERALD_BG
        MonthStatus.PARTIAL -> PdfCanvas.AMBER to PdfCanvas.AMBER_BG
        MonthStatus.UNPAID -> PdfCanvas.CORAL to PdfCanvas.CORAL_BG
        MonthStatus.ADVANCE -> PdfCanvas.INDIGO to PdfCanvas.INDIGO_BG
        else -> PdfCanvas.MUTED to PdfCanvas.SLATE_BG
    }

    private fun PdfCanvas.letterhead(s: AppSettings, title: String, subtitle: String) {
        rect(left, y, right, y + 64f, PdfCanvas.NAVY, 8f)
        val white = paint(17f, bold = true, color = android.graphics.Color.WHITE)
        text(s.centerName, left + 14f, y + 26f, white, width * 0.6f)
        val small = paint(9f, color = android.graphics.Color.rgb(205, 215, 235))
        text(listOf(s.centerAddress, s.centerPhone).filter { it.isNotBlank() }.joinToString(" · "), left + 14f, y + 44f, small, width * 0.6f)
        val t = paint(12f, bold = true, color = android.graphics.Color.WHITE, align = Paint.Align.RIGHT)
        text(title, right - 14f, y + 26f, t, width * 0.4f)
        text(subtitle, right - 14f, y + 44f, paint(9f, color = android.graphics.Color.rgb(205, 215, 235), align = Paint.Align.RIGHT), width * 0.4f)
        y += 78f
    }

    // ---------------------------------------------------------------- student statement

    suspend fun studentStatement(account: StudentAccount, months: List<MonthCell>): File = withContext(Dispatchers.IO) {
        val s = settingsRepository.current()
        val student = account.student
        val charges = account.liveFees.map { it.toCharge() }
        val payments = account.liveTransactions.map { it.toPaymentLine() }
        val ledger = LedgerBuilder.build(charges, payments)
        val alloc = FeeAllocator.allocate(charges, account.creditPaisa)

        val pdf = PdfCanvas(PdfCanvas.A4_W, PdfCanvas.A4_H, footer = "${s.centerName} · Statement for ${student.name} (${student.refCode})")
        pdf.newPage()
        pdf.letterhead(s, "PAYMENT STATEMENT", "Generated ${Periods.formatDate(Periods.today())}")

        // Student block
        val label = pdf.paint(8.5f, color = PdfCanvas.MUTED)
        val value = pdf.paint(10.5f, bold = true)
        val colW = pdf.width / 3
        val facts = listOf(
            "Student" to student.name, "Reference code" to student.refCode, "Batch" to (account.batch?.let { "${it.batchCode} · ${it.name}" } ?: "-"),
            "Guardian" to student.guardianName.ifBlank { "-" }, "Guardian phone" to Phone.pretty(student.guardianPhone), "Admitted" to Periods.formatDate(student.admissionDate),
        )
        facts.chunked(3).forEach { row ->
            row.forEachIndexed { i, (k, v) ->
                pdf.text(k, pdf.left + i * colW, pdf.y + 9f, label, colW - 8f)
                pdf.text(v, pdf.left + i * colW, pdf.y + 23f, value, colW - 8f)
            }
            pdf.y += 32f
        }
        pdf.y += 4f

        // Summary tiles
        val tiles = listOf(
            Triple("Total charged", Money.format(alloc.totalChargedPaisa), PdfCanvas.NAVY to PdfCanvas.SLATE_BG),
            Triple("Total paid", Money.format(alloc.totalCreditPaisa), PdfCanvas.EMERALD to PdfCanvas.EMERALD_BG),
            when {
                alloc.duePaisa > 0 -> Triple("Current due", Money.format(alloc.duePaisa), PdfCanvas.CORAL to PdfCanvas.CORAL_BG)
                alloc.advancePaisa > 0 -> Triple("Advance", Money.format(alloc.advancePaisa), PdfCanvas.INDIGO to PdfCanvas.INDIGO_BG)
                else -> Triple("Balance", "Settled", PdfCanvas.EMERALD to PdfCanvas.EMERALD_BG)
            },
        )
        val tileW = (pdf.width - 16f) / 3
        tiles.forEachIndexed { i, (k, v, c) ->
            val l = pdf.left + i * (tileW + 8f)
            pdf.rect(l, pdf.y, l + tileW, pdf.y + 46f, c.second)
            pdf.text(k, l + 10f, pdf.y + 16f, pdf.paint(8.5f, color = PdfCanvas.MUTED), tileW - 16f)
            pdf.text(v, l + 10f, pdf.y + 36f, pdf.paint(15f, bold = true, color = c.first), tileW - 16f)
        }
        pdf.y += 60f

        // Month matrix
        if (months.isNotEmpty()) {
            pdf.text("Month-by-month", pdf.left, pdf.y + 10f, pdf.paint(11f, bold = true))
            pdf.y += 18f
            val perRow = 6
            val cellW = (pdf.width - (perRow - 1) * 6f) / perRow
            months.chunked(perRow).forEach { row ->
                pdf.ensure(44f)
                row.forEachIndexed { i, m ->
                    val (fg, bg) = tone(m.status)
                    val l = pdf.left + i * (cellW + 6f)
                    pdf.rect(l, pdf.y, l + cellW, pdf.y + 38f, bg, 5f)
                    pdf.text(Periods.label(m.month), l + 7f, pdf.y + 13f, pdf.paint(8.5f, bold = true), cellW - 12f)
                    pdf.text(m.status.name.replace('_', ' '), l + 7f, pdf.y + 24f, pdf.paint(7.5f, bold = true, color = fg), cellW - 12f)
                    val amt = if (m.netPaisa > 0) "${Money.format(m.paidPaisa)} / ${Money.format(m.netPaisa)}" else ""
                    pdf.text(amt, l + 7f, pdf.y + 34f, pdf.paint(7.5f, color = PdfCanvas.MUTED), cellW - 12f)
                }
                pdf.y += 44f
            }
            pdf.y += 6f
        }

        // Ledger
        pdf.ensure(40f)
        pdf.text("Ledger", pdf.left, pdf.y + 10f, pdf.paint(11f, bold = true))
        pdf.y += 16f
        val rows = ledger.map { e ->
            listOf(
                Periods.formatDate(e.at),
                e.title + (if (e.subtitle.isNotBlank()) " — ${e.subtitle}" else ""),
                if (e.debitPaisa > 0) Money.format(e.debitPaisa) else "",
                if (e.creditPaisa > 0) Money.format(e.creditPaisa) else "",
                LedgerBuilder.describeBalance(e.balanceAfterPaisa),
            )
        }
        pdf.table(
            listOf(Col("Date", 1.1f), Col("Description", 3.6f), Col("Charge", 1.1f, Paint.Align.RIGHT), Col("Paid", 1.1f, Paint.Align.RIGHT), Col("Balance", 1.4f, Paint.Align.RIGHT)),
            rows,
            textColor = { r, c ->
                val e = ledger[r]
                when {
                    e.voided -> PdfCanvas.MUTED
                    c == 3 && e.type == LedgerType.PAYMENT -> PdfCanvas.EMERALD
                    c == 4 && e.balanceAfterPaisa > 0 -> PdfCanvas.CORAL
                    c == 4 && e.balanceAfterPaisa < 0 -> PdfCanvas.INDIGO
                    else -> PdfCanvas.INK
                }
            },
        )
        pdf.y += 14f
        pdf.ensure(30f)
        pdf.text(
            "Pay by bKash/Nagad Send Money to ${s.bkashNumber.ifBlank { "-" }} with Reference ${student.refCode}. Payments are confirmed automatically by SMS.",
            pdf.left, pdf.y + 10f, pdf.paint(8.5f, color = PdfCanvas.MUTED),
        )
        pdf.save(out("Statement_${student.refCode}_$stamp.pdf"))
    }

    // ---------------------------------------------------------------- receipt (80 mm)

    suspend fun receipt(item: TransactionWithStudent): File = withContext(Dispatchers.IO) {
        val s = settingsRepository.current()
        val tx = item.tx
        val w = 227 // 80 mm thermal roll
        val lines = buildList {
            add("Student" to item.studentName)
            add("ID" to item.refCode)
            add("Batch" to item.batchCode)
            add("Date" to Periods.formatDateTime(tx.receivedAt))
            add("Paid via" to tx.channel.label)
            tx.trxId?.let { add("TrxID" to it) }
            if (tx.allocationSummary.isNotBlank()) add("For" to tx.allocationSummary)
        }
        val h = 210 + lines.size * 16 + (if (tx.voided) 20 else 0)
        val pdf = PdfCanvas(w, h, margin = 12f, footer = "Receipt ${tx.receiptNo}")
        pdf.newPage()
        val c = Paint.Align.CENTER
        pdf.text(s.centerName, w / 2f, pdf.y + 14f, pdf.paint(12f, bold = true, align = c))
        if (s.centerPhone.isNotBlank()) pdf.text(s.centerPhone, w / 2f, pdf.y + 27f, pdf.paint(8f, color = PdfCanvas.MUTED, align = c))
        pdf.y += 36f
        pdf.rect(pdf.left, pdf.y, pdf.right, pdf.y + 20f, PdfCanvas.NAVY, 4f)
        pdf.text("MONEY RECEIPT · ${tx.receiptNo}", w / 2f, pdf.y + 13.5f, pdf.paint(9f, bold = true, color = android.graphics.Color.WHITE, align = c))
        pdf.y += 30f
        for ((k, v) in lines) {
            pdf.text(k, pdf.left, pdf.y + 9f, pdf.paint(8f, color = PdfCanvas.MUTED), 50f)
            pdf.text(v, pdf.left + 52f, pdf.y + 9f, pdf.paint(8.5f, bold = true), pdf.width - 52f)
            pdf.y += 16f
        }
        pdf.y += 6f
        pdf.rect(pdf.left, pdf.y, pdf.right, pdf.y + 40f, if (tx.voided) PdfCanvas.SLATE_BG else PdfCanvas.EMERALD_BG, 6f)
        pdf.text("Amount paid", w / 2f, pdf.y + 13f, pdf.paint(8f, color = PdfCanvas.MUTED, align = c))
        pdf.text(Money.format(tx.amountPaisa), w / 2f, pdf.y + 32f, pdf.paint(16f, bold = true, color = if (tx.voided) PdfCanvas.MUTED else PdfCanvas.EMERALD, align = c))
        pdf.y += 50f
        val bal = when {
            tx.balanceAfterPaisa > 0 -> "Remaining due ${Money.format(tx.balanceAfterPaisa)}"
            tx.balanceAfterPaisa < 0 -> "Advance ${Money.format(-tx.balanceAfterPaisa)}"
            else -> "All dues cleared"
        }
        pdf.text(bal, w / 2f, pdf.y + 10f, pdf.paint(9f, bold = true, color = if (tx.balanceAfterPaisa > 0) PdfCanvas.CORAL else PdfCanvas.EMERALD, align = c))
        pdf.y += 18f
        if (tx.voided) {
            pdf.text("VOIDED: ${tx.voidReason.orEmpty()}", w / 2f, pdf.y + 10f, pdf.paint(9f, bold = true, color = PdfCanvas.CORAL, align = c))
            pdf.y += 18f
        }
        pdf.text("Thank you.", w / 2f, pdf.y + 12f, pdf.paint(8.5f, color = PdfCanvas.MUTED, align = c))
        pdf.save(out("Receipt_${tx.receiptNo}.pdf"))
    }

    // ---------------------------------------------------------------- P&L

    suspend fun pnlPdf(r: PnlReport): File = withContext(Dispatchers.IO) {
        val s = settingsRepository.current()
        val pdf = PdfCanvas(PdfCanvas.A4_W, PdfCanvas.A4_H, footer = "${s.centerName} · Profit & Loss ${Periods.label(r.month)}")
        pdf.newPage()
        pdf.letterhead(s, "PROFIT & LOSS", Periods.label(r.month))
        val tiles = listOf(
            Triple("Collections", r.totalIncomePaisa, PdfCanvas.EMERALD to PdfCanvas.EMERALD_BG),
            Triple("Expenses", r.totalExpensePaisa, PdfCanvas.CORAL to PdfCanvas.CORAL_BG),
            Triple(if (r.netPaisa >= 0) "Net profit" else "Net loss", r.netPaisa, (if (r.netPaisa >= 0) PdfCanvas.INDIGO to PdfCanvas.INDIGO_BG else PdfCanvas.CORAL to PdfCanvas.CORAL_BG)),
        )
        val tileW = (pdf.width - 16f) / 3
        tiles.forEachIndexed { i, (k, v, c) ->
            val l = pdf.left + i * (tileW + 8f)
            pdf.rect(l, pdf.y, l + tileW, pdf.y + 50f, c.second)
            pdf.text(k, l + 10f, pdf.y + 17f, pdf.paint(9f, color = PdfCanvas.MUTED), tileW - 16f)
            pdf.text(Money.format(v), l + 10f, pdf.y + 39f, pdf.paint(16f, bold = true, color = c.first), tileW - 16f)
        }
        pdf.y += 62f
        pdf.text("Billed this month: ${Money.format(r.billedPaisa)} · Collection rate ${(r.collectionRate * 100).toInt()}%", pdf.left, pdf.y + 10f, pdf.paint(9.5f, color = PdfCanvas.MUTED))
        pdf.y += 24f

        pdf.text("Income by channel", pdf.left, pdf.y + 10f, pdf.paint(11f, bold = true)); pdf.y += 16f
        pdf.table(
            listOf(Col("Channel", 3f), Col("Payments", 1f, Paint.Align.RIGHT), Col("Amount", 1.5f, Paint.Align.RIGHT)),
            r.income.map { listOf(it.channel.label, it.count.toString(), Money.format(it.totalPaisa)) } +
                listOf(listOf("Total", r.income.sumOf { it.count }.toString(), Money.format(r.totalIncomePaisa))),
        )
        pdf.y += 16f
        pdf.text("Expenses by category", pdf.left, pdf.y + 10f, pdf.paint(11f, bold = true)); pdf.y += 16f
        pdf.table(
            listOf(Col("Category", 3f), Col("Entries", 1f, Paint.Align.RIGHT), Col("Amount", 1.5f, Paint.Align.RIGHT)),
            r.expenses.map { listOf(it.category.label, it.count.toString(), Money.format(it.totalPaisa)) } +
                listOf(listOf("Total", r.expenses.sumOf { it.count }.toString(), Money.format(r.totalExpensePaisa))),
        )
        if (r.expenseItems.isNotEmpty()) {
            pdf.y += 16f
            pdf.ensure(40f)
            pdf.text("Expense details", pdf.left, pdf.y + 10f, pdf.paint(11f, bold = true)); pdf.y += 16f
            pdf.table(
                listOf(Col("Date", 1.2f), Col("Category", 1.6f), Col("Note", 3f), Col("Amount", 1.3f, Paint.Align.RIGHT)),
                r.expenseItems.map { listOf(Periods.formatDate(it.spentOn), it.category.label, listOf(it.paidTo, it.note).filter { t -> t.isNotBlank() }.joinToString(" · "), Money.format(it.amountPaisa)) },
            )
        }
        pdf.save(out("PnL_${Periods.key(r.month)}_$stamp.pdf"))
    }

    suspend fun pnlXlsx(r: PnlReport): File = withContext(Dispatchers.IO) {
        val summary = XlsxWriter.Sheet(
            "Summary",
            listOf(
                listOf(Cell.Text("Item"), Cell.Text("Amount (Tk)")),
                listOf(Cell.Text("Month"), Cell.Text(Periods.label(r.month))),
                listOf(Cell.Text("Collections"), num(r.totalIncomePaisa)),
                listOf(Cell.Text("Expenses"), num(r.totalExpensePaisa)),
                listOf(Cell.Text("Net", bold = true), num(r.netPaisa, bold = true)),
                listOf(Cell.Text("Billed this month"), num(r.billedPaisa)),
            ),
            listOf(26.0, 18.0),
        )
        val income = XlsxWriter.Sheet(
            "Collections",
            listOf(listOf("Date", "Receipt", "Student", "Ref", "Batch", "Channel", "TrxID", "Amount", "Voided").map { Cell.Text(it) }) +
                r.payments.map { p ->
                    listOf(
                        Cell.Text(Periods.formatDateTime(p.tx.receivedAt)), Cell.Text(p.tx.receiptNo), Cell.Text(p.studentName), Cell.Text(p.refCode),
                        Cell.Text(p.batchCode), Cell.Text(p.tx.channel.label), Cell.Text(p.tx.trxId.orEmpty()), num(p.tx.amountPaisa),
                        Cell.Text(if (p.tx.voided) "Yes" else ""),
                    )
                },
            listOf(20.0, 13.0, 24.0, 11.0, 9.0, 10.0, 14.0, 13.0, 8.0),
        )
        val expenses = XlsxWriter.Sheet(
            "Expenses",
            listOf(listOf("Date", "Category", "Paid to", "Note", "Amount").map { Cell.Text(it) }) +
                r.expenseItems.map { e ->
                    listOf(Cell.Text(e.spentOn.toString()), Cell.Text(e.category.label), Cell.Text(e.paidTo), Cell.Text(e.note), num(e.amountPaisa))
                },
            listOf(12.0, 22.0, 20.0, 34.0, 13.0),
        )
        val file = out("PnL_${Periods.key(r.month)}_$stamp.xlsx")
        file.outputStream().use { XlsxWriter().write(listOf(summary, income, expenses), it) }
        file
    }

    // ---------------------------------------------------------------- batch collection / due sheet

    private fun num(poisha: Long, bold: Boolean = false) = Cell.Num(poisha / 100.0, money = true, bold = bold)

    private fun sheetHeader(sheet: BatchSheet) =
        listOf("Roll", "Ref code", "Student", "Guardian phone") + sheet.months.map { Periods.label(it) } + listOf("Total paid", "Due", "Advance")

    suspend fun batchXlsx(sheet: BatchSheet): File = withContext(Dispatchers.IO) {
        val rows = mutableListOf<List<Cell>>()
        rows += sheetHeader(sheet).map { Cell.Text(it) }
        for (r in sheet.rows) {
            rows += listOf(
                Cell.Num(r.student.student.rollNumber.toDouble(), money = false),
                Cell.Text(r.student.student.refCode),
                Cell.Text(r.student.student.name),
                Cell.Text(r.student.student.guardianPhone),
            ) + r.cells.map { c ->
                when (c.status) {
                    MonthStatus.NO_FEE -> Cell.Text("-")
                    MonthStatus.WAIVED -> Cell.Text("Waived")
                    else -> Cell.Text("${Money.plain(c.paidPaisa)} / ${Money.plain(c.netPaisa)}")
                }
            } + listOf(
                num(r.student.paidPaisa),
                num(r.student.balancePaisa.coerceAtLeast(0)),
                num((-r.student.balancePaisa).coerceAtLeast(0)),
            )
        }
        rows += List(4 + sheet.months.size) { i -> if (i == 0) Cell.Text("TOTAL", bold = true) else Cell.Empty } +
            listOf(num(sheet.totalPaidPaisa, true), num(sheet.totalDuePaisa, true), num(sheet.rows.sumOf { (-it.student.balancePaisa).coerceAtLeast(0) }, true))

        val widths = listOf(6.0, 11.0, 24.0, 15.0) + sheet.months.map { 14.0 } + listOf(13.0, 13.0, 12.0)
        val file = out("Batch_${sheet.batch.batchCode}_$stamp.xlsx")
        file.outputStream().use { XlsxWriter().write(listOf(XlsxWriter.Sheet(sheet.batch.batchCode + " dues", rows, widths)), it) }
        file
    }

    suspend fun batchCsv(sheet: BatchSheet): File = withContext(Dispatchers.IO) {
        val rows = mutableListOf(sheetHeader(sheet))
        for (r in sheet.rows) {
            rows += listOf(r.student.student.rollNumber.toString(), r.student.student.refCode, r.student.student.name, r.student.student.guardianPhone) +
                r.cells.map { c -> if (c.status == MonthStatus.NO_FEE) "-" else "${Money.editable(c.paidPaisa).ifEmpty { "0" }}/${Money.editable(c.netPaisa).ifEmpty { "0" }}" } +
                listOf(Money.editable(r.student.paidPaisa).ifEmpty { "0" }, Money.editable(r.student.balancePaisa.coerceAtLeast(0)).ifEmpty { "0" }, Money.editable((-r.student.balancePaisa).coerceAtLeast(0)).ifEmpty { "0" })
        }
        val file = out("Batch_${sheet.batch.batchCode}_$stamp.csv")
        file.writeText(Csv.write(rows))
        file
    }

    suspend fun batchPdf(sheet: BatchSheet): File = withContext(Dispatchers.IO) {
        val s = settingsRepository.current()
        val pdf = PdfCanvas(PdfCanvas.A4_H, PdfCanvas.A4_W, margin = 28f, footer = "${s.centerName} · ${sheet.batch.batchCode} collection sheet") // landscape
        pdf.newPage()
        pdf.letterhead(s, "COLLECTION SHEET · ${sheet.batch.batchCode}", "${sheet.batch.name} · ${Periods.label(sheet.months.first())} – ${Periods.label(sheet.months.last())}")
        val cols = listOf(Col("Roll", 0.6f), Col("Student", 2.4f)) + sheet.months.map { Col(Periods.shortLabel(it), 1f, Paint.Align.CENTER) } +
            listOf(Col("Paid", 1.2f, Paint.Align.RIGHT), Col("Due", 1.2f, Paint.Align.RIGHT))
        val rows = sheet.rows.map { r ->
            listOf(r.student.student.rollNumber.toString(), r.student.student.name) + r.cells.map { c ->
                when (c.status) {
                    MonthStatus.PAID -> "✓"
                    MonthStatus.WAIVED -> "W"
                    MonthStatus.PARTIAL -> Money.plain(c.remainingPaisa)
                    MonthStatus.UNPAID -> Money.plain(c.netPaisa)
                    else -> "–"
                }
            } + listOf(Money.format(r.student.paidPaisa), Money.format(r.student.balancePaisa.coerceAtLeast(0)))
        }
        val monthStart = 2
        pdf.table(cols, rows, textColor = { r, c ->
            val cell = sheet.rows[r].cells.getOrNull(c - monthStart)
            when {
                cell == null && c == cols.lastIndex && sheet.rows[r].student.balancePaisa > 0 -> PdfCanvas.CORAL
                cell == null -> PdfCanvas.INK
                else -> tone(cell.status).first
            }
        })
        pdf.y += 12f
        pdf.ensure(20f)
        pdf.text("Total collected ${Money.format(sheet.totalPaidPaisa)} · Total due ${Money.format(sheet.totalDuePaisa)} · ✓ paid, W waived, amount = still due for that month",
            pdf.left, pdf.y + 10f, pdf.paint(9f, color = PdfCanvas.MUTED))
        pdf.save(out("Batch_${sheet.batch.batchCode}_$stamp.pdf"))
    }
}

