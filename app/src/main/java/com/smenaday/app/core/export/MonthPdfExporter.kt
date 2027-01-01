package com.smenaday.app.core.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

/** Одна ячейка дня для PDF-экспорта (нейтральная модель, без UI-зависимостей). */
data class PdfDayCell(
    val dayOfMonth: Int,
    val inMonth: Boolean,
    val isToday: Boolean,
    val isWeekend: Boolean,
    /** ARGB-цвет фона смены или null. */
    val shiftColor: Int?,
    /** true — категория «Выходной» (серый фон). */
    val isOff: Boolean,
    /** Количество рабочих слотов дня (бейдж рисуется, если > 1). */
    val slotCount: Int = 0
)

/** Элемент легенды: цвет + название типа смены. */
data class PdfLegendItem(
    val color: Int,
    val name: String
)

/**
 * Генерация PDF (A4, книжная) с календарём месяца через android.graphics.pdf.PdfDocument.
 * Без сторонних библиотек.
 */
object MonthPdfExporter {

    private const val PAGE_W = 595   // A4 @ 72 dpi
    private const val PAGE_H = 842
    private const val MARGIN = 40f
    private const val COLS = 7
    private const val BADGE_RADIUS = 8f
    private const val BADGE_OFFSET = 13f
    private const val BADGE_TEXT_SIZE = 9f
    private const val BADGE_BASELINE_OFFSET = 16f

    fun buildPdf(
        monthTitle: String,
        profileName: String,
        weekdayLabels: List<String>,
        days: List<PdfDayCell>,
        legend: List<PdfLegendItem>,
        statsLine: String?,
        appName: String
    ): ByteArray {
        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        // --- Краски ---
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 30, 40)
            textSize = 22f
            isFakeBoldText = true
        }
        val monthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(60, 60, 80)
            textSize = 15f
            isFakeBoldText = true
        }
        val profilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 120, 140)
            textSize = 11f
        }
        val weekdayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(130, 130, 150)
            textSize = 11f
            textAlign = Paint.Align.CENTER
        }
        val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 30, 40)
            textSize = 12f
        }
        val dayPaintDim = Paint(dayPaint).apply { color = Color.rgb(190, 190, 200) }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = BADGE_TEXT_SIZE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(60, 60, 80)
            textSize = 10f
        }
        val statsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 110, 130)
            textSize = 10f
            textAlign = Paint.Align.CENTER
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(170, 170, 190)
            textSize = 8f
            textAlign = Paint.Align.CENTER
        }
        val cellFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val cellStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val rect = RectF()

        // --- Шапка ---
        var y = MARGIN + 20f
        canvas.drawText(appName, MARGIN, y, titlePaint)
        y += 20f
        canvas.drawText(monthTitle, MARGIN, y, monthPaint)
        if (profileName.isNotBlank()) {
            canvas.drawText(profileName, MARGIN, y + 15f, profilePaint)
        }

        // --- Сетка календаря ---
        val gridTop = y + 34f
        val gridWidth = PAGE_W - 2 * MARGIN
        val cellW = gridWidth / COLS
        val rows = ceil(days.size.toDouble() / COLS).toInt().coerceAtLeast(1)
        val cellH = 58f

        // Подписи дней недели
        val weekdayY = gridTop - 8f
        weekdayLabels.take(COLS).forEachIndexed { i, label ->
            canvas.drawText(
                label,
                MARGIN + cellW * i + cellW / 2f,
                weekdayY,
                weekdayPaint
            )
        }

        days.chunked(COLS).forEachIndexed { rowIdx, row ->
            row.forEachIndexed { colIdx, day ->
                val left = MARGIN + cellW * colIdx + 2f
                val top = gridTop + cellH * rowIdx + 2f
                val right = left + cellW - 4f
                val bottom = top + cellH - 4f
                rect.set(left, top, right, bottom)

                // Фон ячейки
                when {
                    !day.inMonth -> {
                        cellFill.color = Color.TRANSPARENT
                        canvas.drawRoundRect(rect, 6f, 6f, cellFill)
                    }
                    day.isToday -> {
                        cellFill.color = Color.rgb(227, 242, 253)
                        canvas.drawRoundRect(rect, 6f, 6f, cellFill)
                        cellStroke.color = Color.rgb(25, 118, 210)
                        canvas.drawRoundRect(rect, 6f, 6f, cellStroke)
                    }
                    day.shiftColor != null -> {
                        cellFill.color = withAlpha(day.shiftColor, 70)
                        canvas.drawRoundRect(rect, 6f, 6f, cellFill)
                        cellStroke.color = withAlpha(day.shiftColor, 220)
                        canvas.drawRoundRect(rect, 6f, 6f, cellStroke)
                    }
                    day.isOff -> {
                        cellFill.color = Color.rgb(238, 238, 242)
                        canvas.drawRoundRect(rect, 6f, 6f, cellFill)
                    }
                    day.isWeekend -> {
                        cellFill.color = Color.rgb(245, 245, 248)
                        canvas.drawRoundRect(rect, 6f, 6f, cellFill)
                    }
                    else -> {
                        cellFill.color = Color.WHITE
                        canvas.drawRoundRect(rect, 6f, 6f, cellFill)
                    }
                }

                // Число дня
                val numPaint = when {
                    !day.inMonth -> dayPaintDim
                    day.isToday -> dayPaint.apply { isFakeBoldText = true }
                    else -> dayPaint
                }
                canvas.drawText(
                    day.dayOfMonth.toString(),
                    left + 8f,
                    top + 17f,
                    numPaint
                )
                if (day.inMonth && day.slotCount > 1) {
                    val cx = right - BADGE_OFFSET
                    val cy = top + BADGE_OFFSET
                    cellFill.color = Color.rgb(25, 118, 210)
                    canvas.drawCircle(cx, cy, BADGE_RADIUS, cellFill)
                    canvas.drawText(
                        day.slotCount.toString(),
                        cx,
                        top + BADGE_BASELINE_OFFSET,
                        badgePaint
                    )
                }
            }
        }

        // --- Легенда ---
        var legendY = gridTop + cellH * rows + 26f
        var legendX = MARGIN
        legend.forEach { item ->
            val swatch = RectF(legendX, legendY - 8f, legendX + 10f, legendY + 2f)
            cellFill.color = item.color
            canvas.drawRoundRect(swatch, 2f, 2f, cellFill)
            canvas.drawText(item.name, legendX + 15f, legendY, legendPaint)
            legendX += 15f + legendPaint.measureText(item.name) + 22f
            if (legendX > PAGE_W - MARGIN - 80f) {
                legendX = MARGIN
                legendY += 16f
            }
        }

        // --- Статистика и подвал ---
        if (!statsLine.isNullOrBlank()) {
            canvas.drawText(statsLine, PAGE_W / 2f, PAGE_H - 46f, statsPaint)
        }
        canvas.drawText(appName, PAGE_W / 2f, PAGE_H - 24f, footerPaint)

        document.finishPage(page)

        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    /** ARGB-цвет с заменённой альфой (0..255). */
    private fun withAlpha(argb: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(argb), Color.green(argb), Color.blue(argb))
}
