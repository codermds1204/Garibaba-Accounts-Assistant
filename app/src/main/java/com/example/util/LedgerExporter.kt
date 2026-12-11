package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.CurrencyCatalog
import com.example.data.DaySession
import com.example.data.DaySessionStatus
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs

object LedgerExporter {

    private const val COLOR_BG = 0xFF0B0F14.toInt()
    private const val COLOR_SURFACE = 0xFF121921.toInt()
    private const val COLOR_SURFACE_ALT = 0xFF1A232E.toInt()
    private const val COLOR_BORDER = 0xFF24303D.toInt()
    private const val COLOR_ACCENT = 0xFF00BABA.toInt()
    private const val COLOR_INCOME = 0xFF2DD4BF.toInt()
    private const val COLOR_EXPENSE = 0xFFFB7185.toInt()
    private const val COLOR_TEXT_PRIMARY = 0xFFE6EDF3.toInt()
    private const val COLOR_TEXT_MUTED = 0xFF8B99A8.toInt()
    private const val COLOR_VAULT_START = 0xFF0F252F.toInt()
    private const val COLOR_VAULT_END = 0xFF0A141C.toInt()

    fun suggestedCsvFilename(periodLabel: String): String {
        val cleanPeriod = periodLabel.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")
        return "garibaba_finance_sheet_${cleanPeriod}_${LedgerDateUtils.todayIso()}.csv"
    }

    fun suggestedReportImageFilename(periodLabel: String): String {
        val cleanPeriod = periodLabel.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")
        return "garibaba_daily_report_${cleanPeriod}_${LedgerDateUtils.todayIso()}.png"
    }

    fun suggestedReceiptImageFilename(entry: LedgerEntry): String {
        val src = entry.parsedSource.name.lowercase(Locale.US)
        val datePart = entry.entryDate.ifBlank { LedgerDateUtils.todayIso() }
        return "garibaba_receipt_${datePart}_${src}.png"
    }

    fun buildCsv(entries: List<LedgerEntry>): String {
        val sb = StringBuilder()
        // UTF-8 BOM ensures seamless currency symbol import into Google Sheets & Excel
        sb.append('\uFEFF')
        sb.appendLine("Date,Type,Source,Document Type,Reference ID,Amount,Currency,Origin,Merchant / Note,Last Edited By")
        entries.forEach { entry ->
            val signedAmount = if (entry.parsedType == EntryType.INCOME) entry.amount else -entry.amount
            sb.append(escapeCsv(entry.entryDate)).append(',')
            sb.append(escapeCsv(entry.parsedType.label)).append(',')
            sb.append(escapeCsv(entry.parsedSource.displayName)).append(',')
            sb.append(escapeCsv(entry.parsedDocumentType.label)).append(',')
            sb.append(escapeCsv(entry.referenceLabel)).append(',')
            sb.append(String.format(Locale.US, "%.2f", signedAmount)).append(',')
            sb.append(escapeCsv(entry.currencyCode)).append(',')
            sb.append(escapeCsv(entry.parsedOrigin.label)).append(',')
            sb.append(escapeCsv(entry.merchantOrNote)).append(',')
            sb.appendLine(escapeCsv(entry.lastEditedByName.ifBlank { entry.lastEditedByEmail }))
        }
        return sb.toString()
    }

    fun buildTextSummary(
        businessName: String,
        periodLabel: String,
        currencyCode: String,
        entries: List<LedgerEntry>,
        todaySession: DaySession?
    ): String {
        val totalIncome = entries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
        val totalExpense = entries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
        val netBalance = totalIncome - totalExpense

        return buildString {
            appendLine("${businessName.ifBlank { "Garibaba Finance" }} — Accounting Report")
            appendLine("Period: $periodLabel | Generated: ${LedgerDateUtils.todayIso()}")
            appendLine("----------------------------------------")
            appendLine("Total Income:   ${CurrencyCatalog.formatAmount(totalIncome, currencyCode)}")
            appendLine("Total Expenses: ${CurrencyCatalog.formatAmount(totalExpense, currencyCode)}")
            appendLine("Net Balance:    ${CurrencyCatalog.formatAmount(netBalance, currencyCode, showSign = netBalance > 0)}")

            if (todaySession != null) {
                appendLine()
                appendLine("Daily Cash Register (${todaySession.sessionDate} · ${todaySession.parsedStatus.label})")
                appendLine("  Opening Float: ${CurrencyCatalog.formatAmount(todaySession.openingBalance, todaySession.currencyCode)}")
                if (todaySession.startedByName.isNotBlank()) {
                    appendLine("  Started By:    ${todaySession.startedByName}")
                }
                if (todaySession.parsedStatus == DaySessionStatus.CLOSED) {
                    appendLine("  Expected Close: ${CurrencyCatalog.formatAmount(todaySession.expectedClosingBalance, todaySession.currencyCode)}")
                    appendLine("  Actual Close:   ${CurrencyCatalog.formatAmount(todaySession.actualClosingBalance, todaySession.currencyCode)}")
                    appendLine("  Variance:       ${CurrencyCatalog.formatAmount(todaySession.variance, todaySession.currencyCode, showSign = todaySession.variance > 0)}")
                    if (todaySession.closedByName.isNotBlank()) {
                        appendLine("  Closed By:      ${todaySession.closedByName}")
                    }
                }
            }

            appendLine()
            appendLine("Income Channels:")
            EntrySource.incomeSources.forEach { src ->
                val sum = entries.filter { it.parsedSource == src }.sumOf { it.amount }
                if (sum > 0.0) {
                    appendLine("  • ${src.displayName}: ${CurrencyCatalog.formatAmount(sum, currencyCode)}")
                }
            }

            appendLine()
            appendLine("Expense Channels:")
            EntrySource.expenseSources.forEach { src ->
                val sum = entries.filter { it.parsedSource == src }.sumOf { it.amount }
                if (sum > 0.0) {
                    appendLine("  • ${src.displayName}: ${CurrencyCatalog.formatAmount(sum, currencyCode)}")
                }
            }

            if (entries.isNotEmpty()) {
                appendLine()
                appendLine("Entries (${entries.size}):")
                entries.take(25).forEach { e ->
                    val signed = if (e.parsedType == EntryType.INCOME) e.amount else -e.amount
                    val amt = CurrencyCatalog.formatAmount(signed, e.currencyCode, showSign = signed > 0)
                    val refPart = if (e.referenceLabel.isNotBlank()) " [#${e.referenceLabel}]" else ""
                    val note = if (e.merchantOrNote.isNotBlank()) " — ${e.merchantOrNote}" else ""
                    appendLine("  [${e.entryDate}] ${e.parsedSource.displayName} (${e.parsedDocumentType.shortLabel})$refPart: $amt$note")
                }
                if (entries.size > 25) {
                    appendLine("  ...and ${entries.size - 25} more entries (export Google Sheet CSV for full ledger)")
                }
            }
        }
    }

    fun renderDailyReportBitmap(
        businessName: String,
        periodLabel: String,
        currencyCode: String,
        entries: List<LedgerEntry>,
        todaySession: DaySession?
    ): Bitmap {
        val totalIncome = entries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
        val totalExpense = entries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
        val netBalance = totalIncome - totalExpense
        val activeChannels = EntrySource.entries
            .map { src -> src to entries.filter { it.parsedSource == src }.sumOf { it.amount } }
            .filter { it.second > 0.0 }
        val previewEntries = entries.take(8)

        val width = 1080
        var height = 560
        if (todaySession != null) height += 230
        if (activeChannels.isNotEmpty()) height += 100 + activeChannels.size * 56
        if (previewEntries.isNotEmpty()) height += 110 + previewEntries.size * 72
        height += 110

        val bitmap = Bitmap.createBitmap(width, height.coerceAtLeast(920), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BG)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pad = 56f
        val contentWidth = width - pad * 2f

        // Top #00BABA accent bar
        paint.color = COLOR_ACCENT
        canvas.drawRect(0f, 0f, width.toFloat(), 14f, paint)

        var y = 72f

        // Header title & period
        paint.color = COLOR_ACCENT
        paint.textSize = 26f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText("GARIBABA FINANCE · DAILY REPORT", pad, y, paint)

        y += 46f
        paint.color = COLOR_TEXT_PRIMARY
        paint.textSize = 48f
        canvas.drawText(businessName.ifBlank { "Garibaba Finance" }.take(28), pad, y, paint)

        y += 34f
        paint.color = COLOR_TEXT_MUTED
        paint.textSize = 26f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        canvas.drawText("Period: $periodLabel  •  Generated ${LedgerDateUtils.todayIso()}  •  ${entries.size} entries", pad, y, paint)

        y += 38f

        // Hero Net Balance Card
        val heroRect = RectF(pad, y, pad + contentWidth, y + 260f)
        paint.shader = LinearGradient(
            heroRect.left, heroRect.top, heroRect.right, heroRect.bottom,
            COLOR_VAULT_START, COLOR_VAULT_END, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(heroRect, 28f, 28f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = COLOR_ACCENT
        canvas.drawRoundRect(heroRect, 28f, 28f, paint)
        paint.style = Paint.Style.FILL

        paint.color = COLOR_TEXT_MUTED
        paint.textSize = 24f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText("NET BALANCE", heroRect.left + 32f, heroRect.top + 48f, paint)

        paint.color = COLOR_TEXT_PRIMARY
        paint.textSize = 62f
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        canvas.drawText(
            CurrencyCatalog.formatAmount(netBalance, currencyCode, showSign = netBalance > 0),
            heroRect.left + 32f,
            heroRect.top + 122f,
            paint
        )

        val halfW = (contentWidth - 88f) / 2f
        drawStatSubCard(
            canvas,
            RectF(heroRect.left + 32f, heroRect.top + 150f, heroRect.left + 32f + halfW, heroRect.top + 234f),
            "TOTAL INCOME",
            CurrencyCatalog.formatAmount(totalIncome, currencyCode),
            COLOR_INCOME
        )
        drawStatSubCard(
            canvas,
            RectF(heroRect.left + 56f + halfW, heroRect.top + 150f, heroRect.right - 32f, heroRect.top + 234f),
            "TOTAL EXPENSES",
            CurrencyCatalog.formatAmount(totalExpense, currencyCode),
            COLOR_EXPENSE
        )

        y = heroRect.bottom + 32f

        // Daily Cash Register Block
        if (todaySession != null) {
            val regRect = RectF(pad, y, pad + contentWidth, y + 196f)
            drawCard(canvas, regRect)
            val isClosed = todaySession.parsedStatus == DaySessionStatus.CLOSED
            paint.color = if (isClosed) COLOR_INCOME else COLOR_ACCENT
            paint.textSize = 24f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            canvas.drawText(
                "DAILY REGISTER (${todaySession.sessionDate}) · ${todaySession.parsedStatus.label.uppercase(Locale.US)}",
                regRect.left + 28f,
                regRect.top + 44f,
                paint
            )
            val sessCur = todaySession.currencyCode.ifBlank { currencyCode }
            val thirdW = (contentWidth - 80f) / 3f
            drawStatSubCard(
                canvas,
                RectF(regRect.left + 28f, regRect.top + 68f, regRect.left + 28f + thirdW, regRect.top + 166f),
                "OPENING FLOAT",
                CurrencyCatalog.formatAmount(todaySession.openingBalance, sessCur),
                COLOR_TEXT_PRIMARY
            )
            val secondVal = if (isClosed) todaySession.actualClosingBalance else (todaySession.openingBalance + totalIncome - totalExpense)
            drawStatSubCard(
                canvas,
                RectF(regRect.left + 40f + thirdW, regRect.top + 68f, regRect.left + 40f + thirdW * 2f, regRect.top + 166f),
                if (isClosed) "ACTUAL CLOSE" else "LIVE DRAWER",
                CurrencyCatalog.formatAmount(secondVal, sessCur),
                COLOR_ACCENT
            )
            val varianceText = if (!isClosed) {
                "Open"
            } else if (abs(todaySession.variance) < 0.01) {
                "Balanced"
            } else {
                CurrencyCatalog.formatAmount(todaySession.variance, sessCur, showSign = todaySession.variance > 0)
            }
            drawStatSubCard(
                canvas,
                RectF(regRect.left + 52f + thirdW * 2f, regRect.top + 68f, regRect.right - 28f, regRect.top + 166f),
                "VARIANCE",
                varianceText,
                if (!isClosed || abs(todaySession.variance) < 0.01) COLOR_INCOME else COLOR_EXPENSE
            )
            y = regRect.bottom + 32f
        }

        // Channel Breakdown
        if (activeChannels.isNotEmpty()) {
            val chHeight = 76f + activeChannels.size * 56f
            val chRect = RectF(pad, y, pad + contentWidth, y + chHeight)
            drawCard(canvas, chRect)
            paint.color = COLOR_TEXT_PRIMARY
            paint.textSize = 26f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            canvas.drawText("CHANNEL BREAKDOWN", chRect.left + 28f, chRect.top + 46f, paint)

            var rowY = chRect.top + 96f
            activeChannels.forEach { (source, amount) ->
                val isInc = source.entryType == EntryType.INCOME
                paint.color = COLOR_TEXT_PRIMARY
                paint.textSize = 26f
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                canvas.drawText(source.displayName, chRect.left + 28f, rowY, paint)

                val amtText = CurrencyCatalog.formatAmount(if (isInc) amount else -amount, currencyCode, showSign = true)
                paint.color = if (isInc) COLOR_INCOME else COLOR_EXPENSE
                paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(amtText, chRect.right - 28f, rowY, paint)
                paint.textAlign = Paint.Align.LEFT
                rowY += 54f
            }
            y = chRect.bottom + 32f
        }

        // Recent Entries Table
        if (previewEntries.isNotEmpty()) {
            val tblHeight = 80f + previewEntries.size * 72f
            val tblRect = RectF(pad, y, pad + contentWidth, y + tblHeight)
            drawCard(canvas, tblRect)
            paint.color = COLOR_TEXT_PRIMARY
            paint.textSize = 26f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            canvas.drawText("RECENT TRANSACTIONS", tblRect.left + 28f, tblRect.top + 46f, paint)

            var rowY = tblRect.top + 96f
            previewEntries.forEach { entry ->
                val isInc = entry.parsedType == EntryType.INCOME
                paint.color = COLOR_TEXT_PRIMARY
                paint.textSize = 25f
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                val title = "${entry.parsedSource.displayName} · ${entry.parsedDocumentType.shortLabel}"
                canvas.drawText(title.take(36), tblRect.left + 28f, rowY, paint)

                paint.color = COLOR_TEXT_MUTED
                paint.textSize = 21f
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                val sub = buildString {
                    append(entry.entryDate)
                    if (entry.referenceLabel.isNotBlank()) append(" • #${entry.referenceLabel}")
                    if (entry.merchantOrNote.isNotBlank()) append(" • ${entry.merchantOrNote}")
                }
                canvas.drawText(sub.take(54), tblRect.left + 28f, rowY + 26f, paint)

                val amtStr = CurrencyCatalog.formatAmount(
                    if (isInc) entry.amount else -entry.amount,
                    entry.currencyCode,
                    showSign = true
                )
                paint.color = if (isInc) COLOR_INCOME else COLOR_EXPENSE
                paint.textSize = 26f
                paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(amtStr, tblRect.right - 28f, rowY + 8f, paint)
                paint.textAlign = Paint.Align.LEFT

                rowY += 70f
            }
            y = tblRect.bottom + 32f
        }

        // Footer
        paint.color = COLOR_TEXT_MUTED
        paint.textSize = 22f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        canvas.drawText("Verified by Garibaba Finance • Exported ${LedgerDateUtils.todayIso()}", pad, bitmap.height - 40f, paint)

        return bitmap
    }

    fun renderEntryReceiptBitmap(
        businessName: String,
        entry: LedgerEntry
    ): Bitmap {
        val width = 1080
        val height = 1180
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BG)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pad = 64f
        val contentW = width - pad * 2f
        val isIncome = entry.parsedType == EntryType.INCOME

        // Top #00BABA accent stripe
        paint.color = COLOR_ACCENT
        canvas.drawRect(0f, 0f, width.toFloat(), 16f, paint)

        // Outer Receipt Card
        val cardRect = RectF(pad, 64f, pad + contentW, height - 64f)
        drawCard(canvas, cardRect)

        var y = cardRect.top + 68f
        paint.color = COLOR_ACCENT
        paint.textSize = 26f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText(
            if (isIncome) "SALES / PAYOUT RECEIPT" else "EXPENSE VOUCHER",
            cardRect.left + 44f,
            y,
            paint
        )

        y += 52f
        paint.color = COLOR_TEXT_PRIMARY
        paint.textSize = 46f
        canvas.drawText(businessName.ifBlank { "Garibaba Finance" }.take(26), cardRect.left + 44f, y, paint)

        y += 44f
        // Highlighted amount banner
        val amountRect = RectF(cardRect.left + 44f, y, cardRect.right - 44f, y + 172f)
        paint.shader = LinearGradient(
            amountRect.left, amountRect.top, amountRect.right, amountRect.bottom,
            COLOR_VAULT_START, COLOR_VAULT_END, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(amountRect, 22f, 22f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = if (isIncome) COLOR_INCOME else COLOR_EXPENSE
        canvas.drawRoundRect(amountRect, 22f, 22f, paint)
        paint.style = Paint.Style.FILL

        paint.color = COLOR_TEXT_MUTED
        paint.textSize = 24f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText(entry.parsedSource.displayName.uppercase(Locale.US), amountRect.left + 32f, amountRect.top + 48f, paint)

        val signed = if (isIncome) entry.amount else -entry.amount
        paint.color = if (isIncome) COLOR_INCOME else COLOR_EXPENSE
        paint.textSize = 64f
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        canvas.drawText(
            CurrencyCatalog.formatAmount(signed, entry.currencyCode, showSign = true),
            amountRect.left + 32f,
            amountRect.top + 132f,
            paint
        )

        y = amountRect.bottom + 54f
        val rows = listOf(
            "Transaction Date" to LedgerDateUtils.formatReadableDate(entry.entryDate),
            "Entry Type" to entry.parsedType.label,
            "Channel / Source" to entry.parsedSource.displayName,
            "Document Source" to entry.parsedDocumentType.label,
            "Reference / Batch ID" to entry.referenceLabel.ifBlank { "—" },
            "Merchant / Note" to entry.merchantOrNote.ifBlank { "—" },
            "Recorded / Edited By" to entry.lastEditedByName.ifBlank { entry.lastEditedByEmail.ifBlank { "Store Owner" } }
        )

        rows.forEach { (label, value) ->
            paint.color = COLOR_TEXT_MUTED
            paint.textSize = 24f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            canvas.drawText(label, cardRect.left + 44f, y, paint)

            paint.color = COLOR_TEXT_PRIMARY
            paint.textSize = 26f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(value.take(34), cardRect.right - 44f, y, paint)
            paint.textAlign = Paint.Align.LEFT

            y += 22f
            paint.color = COLOR_BORDER
            canvas.drawLine(cardRect.left + 44f, y, cardRect.right - 44f, y, paint)
            y += 46f
        }

        paint.color = COLOR_ACCENT
        paint.textSize = 22f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText("GARIBABA FINANCE · DIGITAL ACCOUNTING RECEIPT", cardRect.left + 44f, cardRect.bottom - 40f, paint)

        return bitmap
    }

    private fun drawCard(canvas: Canvas, rect: RectF) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = COLOR_SURFACE
        canvas.drawRoundRect(rect, 26f, 26f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = COLOR_BORDER
        canvas.drawRoundRect(rect, 26f, 26f, paint)
    }

    private fun drawStatSubCard(
        canvas: Canvas,
        rect: RectF,
        label: String,
        value: String,
        valueColor: Int
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = COLOR_SURFACE_ALT
        canvas.drawRoundRect(rect, 18f, 18f, paint)

        paint.color = COLOR_TEXT_MUTED
        paint.textSize = 20f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText(label, rect.left + 20f, rect.top + 32f, paint)

        paint.color = valueColor
        paint.textSize = 28f
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        canvas.drawText(value.take(18), rect.left + 20f, rect.top + 70f, paint)
    }

    fun writeCsvToUri(context: Context, uri: Uri, csvContent: String): Result<Unit> {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(csvContent.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: error("Unable to open destination file.")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun writeBitmapPngToUri(context: Context, uri: Uri, bitmap: Bitmap): Result<Unit> {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "Failed to encode PNG image."
                }
                stream.flush()
            } ?: error("Unable to open destination image file.")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun shareCsvForGoogleSheets(context: Context, filename: String, csvContent: String): Result<Unit> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, filename)
            file.writeText(csvContent, Charsets.UTF_8)
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, filename)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Open / Share to Google Sheets")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareBitmapPng(context: Context, filename: String, bitmap: Bitmap, chooserTitle: String): Result<Unit> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, filename)
            FileOutputStream(file).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Failed to write PNG." }
                out.flush()
            }
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, filename)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle)
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun shareTextSummary(context: Context, subject: String, summaryText: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, summaryText)
        }
        val chooser = Intent.createChooser(sendIntent, "Share Garibaba Finance Report")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun sendDailyCloseReportToPartners(
        context: Context,
        businessName: String,
        currencyCode: String,
        sessionDate: String,
        dayEntries: List<LedgerEntry>,
        closedSession: DaySession?,
        dayAttendance: List<com.example.data.AttendanceRecord>,
        partnerEmails: List<String> = com.example.data.PartnerConfig.PARTNER_EMAILS
    ): Result<Unit> {
        var reportImage: Bitmap? = null
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val pngFile = File(exportDir, "garibaba_close_$sessionDate.png")
            val csvFile = File(exportDir, "garibaba_close_$sessionDate.csv")

            reportImage = renderDailyReportBitmap(
                businessName = businessName,
                periodLabel = "Daily Close ($sessionDate)",
                currencyCode = currencyCode,
                entries = dayEntries,
                todaySession = closedSession
            )
            FileOutputStream(pngFile).use { stream ->
                check(reportImage.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "Could not save PNG report."
                }
                stream.flush()
            }
            csvFile.writeText(buildCsv(dayEntries), Charsets.UTF_8)

            val authority = "${context.packageName}.fileprovider"
            val pngUri = FileProvider.getUriForFile(context, authority, pngFile)
            val csvUri = FileProvider.getUriForFile(context, authority, csvFile)

            val reportBody = buildString {
                append(
                    buildTextSummary(
                        businessName = businessName,
                        periodLabel = "Daily Close ($sessionDate)",
                        currencyCode = currencyCode,
                        entries = dayEntries,
                        todaySession = closedSession
                    )
                )
                appendLine()
                appendLine("Workspace Attendance ($sessionDate):")
                if (dayAttendance.isEmpty()) {
                    appendLine("  - No shifts recorded.")
                } else {
                    dayAttendance.forEach { rec ->
                        val startStr = LedgerDateUtils.formatClockTime(rec.clockInAt)
                        val endStr = if (rec.parsedStatus == com.example.data.AttendanceStatus.CLOCKED_OUT) {
                            "${LedgerDateUtils.formatClockTime(rec.clockOutAt)} (${LedgerDateUtils.formatDurationMinutes(rec.durationMinutes)})"
                        } else {
                            "Active on shift"
                        }
                        appendLine("  - ${rec.memberName} (${rec.parsedRole.label}): $startStr to $endStr | ${rec.workspaceNote}")
                    }
                }
            }

            val uris = ArrayList<Uri>(listOf(pngUri, csvUri))
            val emailSubject = "${businessName.ifBlank { "Garibaba Finance" }} Daily Close Report - $sessionDate"

            val emailIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "message/rfc822"
                putExtra(Intent.EXTRA_EMAIL, partnerEmails.toTypedArray())
                putExtra(Intent.EXTRA_SUBJECT, emailSubject)
                putExtra(Intent.EXTRA_TEXT, reportBody)
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("Report PNG", pngUri).apply {
                    addItem(ClipData.Item(csvUri))
                }
            }

            val gmailDirect = Intent(emailIntent).apply { setPackage("com.google.android.gm") }
            val launchIntent = if (gmailDirect.resolveActivity(context.packageManager) != null) {
                gmailDirect.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } else {
                emailIntent.type = "*/*"
                Intent.createChooser(emailIntent, "Email Daily Report to Partners")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(launchIntent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (reportImage != null && !reportImage.isRecycled) {
                reportImage.recycle()
            }
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
