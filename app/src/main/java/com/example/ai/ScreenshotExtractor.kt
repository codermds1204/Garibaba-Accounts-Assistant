package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.data.DocumentType
import com.example.data.EntryOrigin
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.ExtractedEntryDraft
import com.example.data.ExtractionBatchResult
import com.example.data.LedgerDateUtils
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max

private const val TAG = "ScreenshotExtractor"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_IMAGE_DIMENSION = 1280

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class ScreenshotExtractor {

    private val entryItemSchema = Schema.obj(
        properties = mapOf(
            "date" to Schema.string(
                description = "Transaction date formatted strictly as YYYY-MM-DD. If no date is shown, use the provided fallback date."
            ),
            "dateDetected" to Schema.boolean(
                description = "True if an explicit date was visible in the image, false if the fallback date was used."
            ),
            "type" to Schema.enumeration(
                values = listOf("INCOME", "EXPENSE"),
                description = "INCOME for sales/COD payouts, EXPENSE for outgoing costs/ads/vendor payments/withdrawals."
            ),
            "source" to Schema.enumeration(
                values = listOf(
                    "ONLINE_SALES",
                    "COURIER_COD",
                    "IN_SHOP_SALES",
                    "VENDOR_PAYMENTS",
                    "META_ADS",
                    "DELIVERY_INTEGRATION",
                    "INSTALLATION_CHARGES",
                    "PARTNER_WITHDRAWALS"
                ),
                description = "Exact e-commerce source category matching type."
            ),
            "documentType" to Schema.enumeration(
                values = listOf("RECEIPT_SCREENSHOT", "PAYOUT_STATEMENT"),
                description = "PAYOUT_STATEMENT for courier COD settlement sheets, bank/gateway payout statements, or multi-order remittance reports; RECEIPT_SCREENSHOT for individual sales, ad receipts, or payment screenshots."
            ),
            "referenceLabel" to Schema.string(
                description = "Statement ID, payout batch number, invoice #, or order ID if visible (empty string if none)."
            ),
            "amount" to Schema.double(
                description = "Positive numeric transaction amount without currency symbols or commas."
            ),
            "currencyCode" to Schema.string(
                description = "3-letter ISO currency code detected in the image (e.g., USD, BDT, INR, EUR, GBP, AED, PKR), or fallback currency."
            ),
            "merchantOrNote" to Schema.string(
                description = "Short descriptive reference extracted from the screenshot (e.g., courier name, vendor name, ad campaign, payout batch, partner name)."
            ),
            "confidence" to Schema.enumeration(
                values = listOf("HIGH", "MEDIUM", "LOW"),
                description = "Extraction confidence level based on image legibility."
            )
        )
    )

    private val extractionResponseSchema = Schema.obj(
        properties = mapOf(
            "entries" to Schema.array(
                items = entryItemSchema,
                description = "All individual income and expense transactions extracted from the provided screenshot(s) or payout statement(s)."
            ),
            "summaryNote" to Schema.string(
                description = "One-sentence accounting summary of what was read from the image(s)."
            )
        )
    )

    private val systemPrompt = content {
        text(
            """
            You are a precise e-commerce accounting assistant for Garibaba Finance.
            Analyze the provided daily transaction screenshot(s) or courier/payment payout statement(s).
            Extract EVERY distinct monetary transaction visible (ignore subtotal/grand-total rows if individual line items are already listed, unless only a single settlement summary total is shown).

            Classify documentType:
            - PAYOUT_STATEMENT: courier COD payout reports, settlement statements, payment gateway disbursement summaries, bank remittance tables.
            - RECEIPT_SCREENSHOT: individual transaction screenshots, POS slips, Meta Ads billing receipts, vendor transfer screenshots, wallet notifications.

            Map each transaction strictly into these categories:
            INCOME sources (type = "INCOME"):
            - ONLINE_SALES: website/Shopify/WooCommerce/Facebook/Instagram/marketplace orders, online payment gateways (Stripe, bKash, Nagad, SSLCommerz, UPI, PayPal).
            - COURIER_COD: cash-on-delivery settlements, courier payout reports (Steadfast, Pathao, RedX, FedEx, DHL, Delhivery, etc.).
            - IN_SHOP_SALES: retail store counter sales, POS register receipts, walk-in cash/card sales.

            EXPENSE sources (type = "EXPENSE"):
            - VENDOR_PAYMENTS: supplier invoices, wholesale stock purchases, factory/vendor payouts.
            - META_ADS: Facebook Ads, Instagram Ads, Meta Business Suite ad spend/billing receipts.
            - DELIVERY_INTEGRATION: courier shipping fees, delivery API charges, packaging/logistics platform fees.
            - INSTALLATION_CHARGES: technician fees, setup/fitting/installation charges for products or equipment.
            - PARTNER_WITHDRAWALS: owner draw, co-founder/partner payout or personal withdrawal from business funds.

            Always ensure INCOME pairs ONLY with an INCOME source, and EXPENSE pairs ONLY with an EXPENSE source.
            Always output positive amounts (> 0). Never fabricate transactions not visible in the image(s).
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = extractionResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun extractFromUris(
        context: Context,
        imageUris: List<Uri>,
        defaultCurrency: String,
        preferredDocType: DocumentType = DocumentType.RECEIPT_SCREENSHOT
    ): ExtractionBatchResult {
        require(imageUris.isNotEmpty()) { "Please choose at least one image." }

        val bitmaps = withContext(Dispatchers.IO) {
            imageUris.mapNotNull { uri -> decodeScaledBitmap(context, uri) }
        }
        if (bitmaps.isEmpty()) {
            throw IllegalStateException("Could not read the selected image(s). Please try another image.")
        }

        val todayIso = LedgerDateUtils.todayIso()
        val modeHint = if (preferredDocType == DocumentType.PAYOUT_STATEMENT) {
            "User uploaded courier or payment gateway payout statement(s). Extract payout/settlement line items and statement reference IDs."
        } else {
            "User uploaded daily transaction screenshot(s). Extract each sales or expense entry and receipt reference."
        }

        val promptContent = content {
            text(
                "$modeHint Attached ${bitmaps.size} image(s). " +
                    "Fallback date if omitted: $todayIso. Fallback currency code if omitted: $defaultCurrency."
            )
            bitmaps.forEach { bitmap -> image(bitmap) }
        }

        val rawJson = try {
            runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
        } finally {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("The AI returned an empty response. Please try again.")
        }

        return parseExtractionJson(rawJson, todayIso, defaultCurrency, preferredDocType)
    }

    private fun parseExtractionJson(
        rawJson: String,
        fallbackDate: String,
        fallbackCurrency: String,
        preferredDocType: DocumentType
    ): ExtractionBatchResult {
        val root = JSONObject(rawJson)
        val summary = root.optString("summaryNote", "").trim()
        val entriesArray = root.optJSONArray("entries")
        val drafts = mutableListOf<ExtractedEntryDraft>()

        if (entriesArray != null) {
            for (i in 0 until entriesArray.length()) {
                val obj = entriesArray.optJSONObject(i) ?: continue
                val rawAmount = obj.optDouble("amount", 0.0)
                if (rawAmount <= 0.0 || rawAmount.isNaN() || rawAmount.isInfinite()) continue

                val rawDate = obj.optString("date", fallbackDate).trim()
                val validDate = if (LedgerDateUtils.isValidIsoDate(rawDate)) rawDate else fallbackDate
                val dateDetected = obj.optBoolean("dateDetected", rawDate == validDate)

                val rawSource = obj.optString("source", "")
                val rawType = EntryType.fromRaw(obj.optString("type", "INCOME"))
                val parsedSource = EntrySource.fromRaw(rawSource, rawType)
                val alignedType = parsedSource.entryType

                val rawDocType = obj.optString("documentType", preferredDocType.name)
                val parsedDocType = DocumentType.fromRaw(rawDocType, EntryOrigin.SCREENSHOT)
                val referenceLabel = obj.optString("referenceLabel", "").trim().take(120)

                val currency = obj.optString("currencyCode", fallbackCurrency)
                    .trim()
                    .uppercase(Locale.US)
                    .ifEmpty { fallbackCurrency }
                    .take(8)

                val note = obj.optString("merchantOrNote", "").trim().take(300)
                val confidence = obj.optString("confidence", "MEDIUM").trim().uppercase(Locale.US)

                val amountFormatted = if (rawAmount == rawAmount.toLong().toDouble()) {
                    rawAmount.toLong().toString()
                } else {
                    String.format(Locale.US, "%.2f", rawAmount)
                }

                drafts.add(
                    ExtractedEntryDraft(
                        entryDate = validDate,
                        dateDetected = dateDetected,
                        type = alignedType,
                        source = parsedSource,
                        amountText = amountFormatted,
                        currencyCode = currency,
                        merchantOrNote = note,
                        documentType = parsedDocType,
                        referenceLabel = referenceLabel,
                        confidence = confidence
                    )
                )
            }
        }

        return ExtractionBatchResult(
            entries = drafts,
            summaryNote = summary.ifBlank {
                if (drafts.isEmpty()) "No monetary entries were detected in the image."
                else "Extracted ${drafts.size} ${if (drafts.size == 1) "entry" else "entries"} ready for review."
            }
        )
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

            var sampleSize = 1
            val longestSide = max(boundsOptions.outWidth, boundsOptions.outHeight)
            while (longestSide / sampleSize > MAX_IMAGE_DIMENSION * 2) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            val maxDim = max(decoded.width, decoded.height)
            if (maxDim <= MAX_IMAGE_DIMENSION) {
                decoded
            } else {
                val scale = MAX_IMAGE_DIMENSION.toFloat() / maxDim.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode screenshot bitmap from $uri", e)
            null
        }
    }
}
