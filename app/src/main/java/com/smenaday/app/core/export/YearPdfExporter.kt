package com.smenaday.app.core.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/** Строка таблицы годового отчёта: месяц + итоги. */
data class YearMonthRow(
    val monthName: String,
    val shifts: Int,
    val hours: Double,
    val netPay: Double
)

/**
 * Генерация годового PDF-отчёта (A4, книжная) через android.graphics.pdf.PdfDocument.
 * Без сторонних библиотек: шапка + таблица по месяцам + итоговая строка.
 */
object YearPdfExporter {

    private const val PAGE_W = 595   // A4 @ 72 dpi
    private const val PAGE_H = 842
    private const val MARGIN = 48f

    fun buildPdf(
        year: Int,
        profileName: String,
        rows: List<YearMonthRow>,
        currency: String,
        appName: String,
        labels: YearPdfLabels
    ): ByteArray {
        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 30, 40)
            textSize = 22f
            isFakeBoldText = true
        }
        val profilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 120, 140)
            textSize = 11f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(60, 60, 80)
            textSize = 11f
            isFakeBoldText = true
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 40, 50)
            textSize = 11f
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 20, 30)
            textSize = 12f
            isFakeBoldText = true
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(200, 200, 210)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val headerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(240, 242, 248)
            style = Paint.Style.FILL
        }
        val totalBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(232, 236, 246)
            style = Paint.Style.FILL
        }
        val rect = RectF()

        // --- Шапка ---
        var y = MARGIN + 24f
        canvas.drawText(labels.title.format(year), MARGIN, y, titlePaint)
        y += 20f
        if (profileName.isNotBlank()) {
            canvas.drawText(profileName, MARGIN, y, profilePaint)
            y += 14f
        }

        // --- Таблица ---
        val tableTop = y + 18f
        val colMonth = MARGIN
        val colShifts = MARGIN + 230f
        val colHours = MARGIN + 320f
        val colNet = MARGIN + 400f
        val tableRight = PAGE_W - MARGIN
        val rowH = 30f

        // Заголовок таблицы
        rect.set(MARGIN, tableTop, tableRight, tableTop + rowH)
        canvas.drawRect(rect, headerBg)
        canvas.drawText(labels.colMonth, colMonth + 8f, tableTop + 20f, headerPaint)
        canvas.drawText(labels.colShifts, colShifts, tableTop + 20f, headerPaint)
        canvas.drawText(labels.colHours, colHours, tableTop + 20f, headerPaint)
        canvas.drawText(labels.colNet, colNet, tableTop + 20f, headerPaint)
        canvas.drawLine(MARGIN, tableTop + rowH, tableRight, tableTop + rowH, linePaint)

        var rowY = tableTop + rowH
        rows.forEach { row ->
            canvas.drawText(row.monthName, colMonth + 8f, rowY + 20f, cellPaint)
            canvas.drawText(row.shifts.toString(), colShifts, rowY + 20f, cellPaint)
            canvas.drawText(formatHours(row.hours), colHours, rowY + 20f, cellPaint)
            canvas.drawText(formatMoney(row.netPay, currency), colNet, rowY + 20f, cellPaint)
            canvas.drawLine(MARGIN, rowY + rowH, tableRight, rowY + rowH, linePaint)
            rowY += rowH
        }

        // --- Итоговая строка ---
        val totalShifts = rows.sumOf { it.shifts }
        val totalHours = rows.sumOf { it.hours }
        val totalNet = rows.sumOf { it.netPay }
        rect.set(MARGIN, rowY, tableRight, rowY + rowH + 4f)
        canvas.drawRect(rect, totalBg)
        canvas.drawText(
            labels.totalLabel.format(totalShifts, formatHours(totalHours), formatMoney(totalNet, currency)),
            colMonth + 8f, rowY + 22f, totalPaint
        )

        // --- Подвал ---
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(170, 170, 190)
            textSize = 8f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(appName, PAGE_W / 2f, PAGE_H - 24f, footerPaint)

        document.finishPage(page)

        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    private fun formatHours(hours: Double): String {
        val rounded = kotlin.math.round(hours * 10) / 10.0
        return if (rounded == rounded.toLong().toDouble()) {
            "${rounded.toLong()} ч"
        } else {
            String.format(java.util.Locale.US, "%.1f ч", rounded)
        }
    }

    private fun formatMoney(value: Double, currency: String): String {
        val rounded = kotlin.math.round(value).toLong()
        val formatted = String.format(java.util.Locale("ru"), "%,d", rounded)
            .replace(',', ' ')
        return "$formatted $currency"
    }
}

/** Локализованные подписи годового отчёта. */
data class YearPdfLabels(
    val title: String,          // "Годовой отчет: %1\$d"
    val colMonth: String,
    val colShifts: String,
    val colHours: String,
    val colNet: String,
    val totalLabel: String      // "ВСЕГО ЗА ГОД: %1\$d смен, %2\$s, %3\$s"
)
