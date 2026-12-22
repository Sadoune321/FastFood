package com.example.fastfood.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.fastfood.R
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates a structured A4 PDF report containing formatted tables for:
 * 1. Initial Goods & Remaining Stock
 * 2. Goods Bought During Service
 * 3. Sales Details (Foods & Drinks)
 * 4. Complete Financial Summary
 */
object PdfTicketGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN

    private val COLOR_PRIMARY_RED = Color.rgb(196, 43, 34)
    private val COLOR_HEADER_DARK = Color.rgb(34, 34, 38)
    private val COLOR_STRIPE = Color.rgb(248, 247, 244)
    private val COLOR_SUBTOTAL_BG = Color.rgb(240, 238, 233)
    private val COLOR_BORDER = Color.rgb(210, 207, 200)
    private val COLOR_TEXT_MAIN = Color.rgb(24, 24, 24)
    private val COLOR_TEXT_MUTED = Color.rgb(100, 98, 94)
    private val COLOR_PROFIT_GREEN = Color.rgb(27, 122, 61)

    fun generateTicketPdf(context: Context, ticket: ServiceTicket): File {
        val pdf = PdfDocument()
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
            .format(Date(ticket.generatedAtMillis))
        val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            .format(Date(ticket.generatedAtMillis))

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas
        var y = MARGIN

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = COLOR_BORDER
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MAIN
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MAIN
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > PAGE_HEIGHT - MARGIN) {
                pdf.finishPage(page)
                pageNumber += 1
                page = pdf.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                )
                canvas = page.canvas
                y = MARGIN
            }
        }

        // Top Title Banner
        fillPaint.color = COLOR_PRIMARY_RED
        val bannerRect = RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + 54f)
        canvas.drawRoundRect(bannerRect, 8f, 8f, fillPaint)

        val bannerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bannerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10f
            textAlign = Paint.Align.CENTER
        }
        val centerX = MARGIN + CONTENT_WIDTH / 2f
        canvas.drawText(
            "${context.getString(R.string.restaurant_title).uppercase(Locale.getDefault())} — ${context.getString(R.string.ticket_header_title)}",
            centerX,
            y + 23f,
            bannerTitlePaint
        )
        canvas.drawText(
            context.getString(R.string.ticket_date_fmt, dateStr),
            centerX,
            y + 41f,
            bannerSubPaint
        )
        y += 68f

        fun drawSectionTitle(title: String) {
            ensureSpace(44f)
            val secPaint = Paint(boldPaint).apply {
                color = COLOR_PRIMARY_RED
                textSize = 11f
            }
            canvas.drawText(title, MARGIN, y + 12f, secPaint)
            y += 18f
        }

        fun drawTableRow(
            columns: List<String>,
            weights: FloatArray,
            bgColor: Int,
            txtColor: Int,
            isBold: Boolean,
            rowHeight: Float = 21f
        ) {
            ensureSpace(rowHeight + 2f)
            fillPaint.color = bgColor
            val rowRect = RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + rowHeight)
            canvas.drawRect(rowRect, fillPaint)
            canvas.drawRect(rowRect, strokePaint)

            val totalWeight = weights.sum()
            var colX = MARGIN
            val activePaint = Paint(if (isBold) boldPaint else textPaint).apply {
                color = txtColor
            }

            for (i in columns.indices) {
                val colW = CONTENT_WIDTH * (weights[i] / totalWeight)
                if (i > 0) {
                    canvas.drawLine(colX, y, colX, y + rowHeight, strokePaint)
                }
                val cellText = fitTextToWidth(columns[i], activePaint, colW - 10f)
                val textY = y + (rowHeight / 2f) - ((activePaint.descent() + activePaint.ascent()) / 2f)
                if (i == columns.lastIndex) {
                    activePaint.textAlign = Paint.Align.RIGHT
                    canvas.drawText(cellText, colX + colW - 6f, textY, activePaint)
                } else {
                    activePaint.textAlign = Paint.Align.LEFT
                    canvas.drawText(cellText, colX + 6f, textY, activePaint)
                }
                colX += colW
            }
            y += rowHeight
        }

        // =====================================================================
        // TABLE 1: INITIAL GOODS & REMAINING STOCK
        // =====================================================================
        drawSectionTitle(context.getString(R.string.ticket_sec1_goods))
        val goodsWeights = floatArrayOf(2.2f, 2.0f, 1.3f, 1.3f, 1.5f)
        drawTableRow(
            columns = listOf(
                context.getString(R.string.pdf_col_item),
                context.getString(R.string.pdf_col_initial),
                context.getString(R.string.pdf_col_used),
                context.getString(R.string.pdf_col_remaining),
                context.getString(R.string.pdf_col_cost)
            ),
            weights = goodsWeights,
            bgColor = COLOR_HEADER_DARK,
            txtColor = Color.WHITE,
            isBold = true,
            rowHeight = 22f
        )

        ticket.goodsDetails.forEachIndexed { idx, gd ->
            val g = gd.item
            val initialCol: String
            val usedCol: String
            val leftCol: String

            when (g.mode) {
                GoodsInputMode.PLASTIC_CASE -> {
                    initialCol = "${Formatters.formatNumber(g.casesCount)} × ${g.unitsPerCase} = ${Formatters.formatUnits(context, g.totalUnits)}"
                    usedCol = if (gd.hasAutoDeduction) Formatters.formatUnits(context, gd.usedUnitsOrKg) else "—"
                    leftCol = if (gd.hasAutoDeduction) Formatters.formatUnits(context, gd.remainingUnitsOrKg) else Formatters.formatUnits(context, g.totalUnits)
                }
                GoodsInputMode.BY_UNITY -> {
                    initialCol = Formatters.formatUnits(context, g.totalUnits)
                    usedCol = if (gd.hasAutoDeduction) Formatters.formatUnits(context, gd.usedUnitsOrKg) else "—"
                    leftCol = if (gd.hasAutoDeduction) Formatters.formatUnits(context, gd.remainingUnitsOrKg) else Formatters.formatUnits(context, g.totalUnits)
                }
                GoodsInputMode.MEAT_KG_BOULES -> {
                    initialCol = "${Formatters.formatKg(context, g.quantity)} (${g.boulesCount} b.)"
                    usedCol = "${gd.usedBoules} b."
                    leftCol = "${gd.remainingBoules} b."
                }
                GoodsInputMode.WEIGHT_KG -> {
                    initialCol = Formatters.formatKg(context, g.quantity)
                    if (g.key == GoodsKeys.MARINI) {
                        usedCol = Formatters.formatKg(context, gd.usedUnitsOrKg)
                        leftCol = Formatters.formatKg(context, gd.remainingUnitsOrKg)
                    } else {
                        usedCol = "—"
                        leftCol = Formatters.formatKg(context, g.quantity)
                    }
                }
            }

            drawTableRow(
                columns = listOf(
                    g.localizedName(context),
                    initialCol,
                    usedCol,
                    leftCol,
                    Formatters.formatDa(context, g.totalCost)
                ),
                weights = goodsWeights,
                bgColor = if (idx % 2 == 0) Color.WHITE else COLOR_STRIPE,
                txtColor = COLOR_TEXT_MAIN,
                isBold = false
            )
        }

        drawTableRow(
            columns = listOf(
                context.getString(R.string.ticket_subtotal_goods),
                "",
                "",
                "",
                Formatters.formatDa(context, ticket.initialGoodsCost)
            ),
            weights = goodsWeights,
            bgColor = COLOR_SUBTOTAL_BG,
            txtColor = COLOR_TEXT_MAIN,
            isBold = true,
            rowHeight = 22f
        )
        y += 14f

        // =====================================================================
        // TABLE 2: PURCHASES DURING THE SERVICE
        // =====================================================================
        drawSectionTitle(context.getString(R.string.ticket_sec2_purchases))
        val purchaseWeights = floatArrayOf(3.2f, 1.4f, 1.7f, 1.7f)
        drawTableRow(
            columns = listOf(
                context.getString(R.string.pdf_col_item),
                context.getString(R.string.pdf_col_qty),
                context.getString(R.string.pdf_col_unit_price),
                context.getString(R.string.pdf_col_total)
            ),
            weights = purchaseWeights,
            bgColor = COLOR_HEADER_DARK,
            txtColor = Color.WHITE,
            isBold = true,
            rowHeight = 22f
        )

        ticket.purchases.forEachIndexed { idx, p ->
            drawTableRow(
                columns = listOf(
                    p.localizedName(context),
                    Formatters.formatNumber(p.quantity),
                    Formatters.formatDa(context, p.unitPrice),
                    Formatters.formatDa(context, p.lineCost)
                ),
                weights = purchaseWeights,
                bgColor = if (idx % 2 == 0) Color.WHITE else COLOR_STRIPE,
                txtColor = if (p.quantity > 0.0) COLOR_TEXT_MAIN else COLOR_TEXT_MUTED,
                isBold = p.quantity > 0.0
            )
        }

        drawTableRow(
            columns = listOf(
                context.getString(R.string.ticket_subtotal_purchases),
                "",
                "",
                Formatters.formatDa(context, ticket.servicePurchasesCost)
            ),
            weights = purchaseWeights,
            bgColor = COLOR_SUBTOTAL_BG,
            txtColor = COLOR_TEXT_MAIN,
            isBold = true,
            rowHeight = 22f
        )
        y += 14f

        // =====================================================================
        // TABLE 3: SALES DETAILS (FOODS & DRINKS)
        // =====================================================================
        drawSectionTitle(context.getString(R.string.ticket_sec3_sales))
        val salesWeights = floatArrayOf(3.2f, 1.3f, 1.7f, 1.8f)
        drawTableRow(
            columns = listOf(
                context.getString(R.string.pdf_col_item),
                context.getString(R.string.pdf_col_qty),
                context.getString(R.string.pdf_col_unit_price),
                context.getString(R.string.pdf_col_revenue)
            ),
            weights = salesWeights,
            bgColor = COLOR_HEADER_DARK,
            txtColor = Color.WHITE,
            isBold = true,
            rowHeight = 22f
        )

        val soldFoods = ticket.foods.filter { it.soldCount > 0 }
        if (soldFoods.isEmpty()) {
            drawTableRow(
                columns = listOf(context.getString(R.string.ticket_no_sales_yet), "0", "—", Formatters.formatDa(context, 0.0)),
                weights = salesWeights,
                bgColor = Color.WHITE,
                txtColor = COLOR_TEXT_MUTED,
                isBold = false
            )
        } else {
            soldFoods.forEachIndexed { idx, f ->
                drawTableRow(
                    columns = listOf(
                        f.localizedName(context),
                        f.soldCount.toString(),
                        Formatters.formatDa(context, f.price),
                        Formatters.formatDa(context, f.lineRevenue)
                    ),
                    weights = salesWeights,
                    bgColor = if (idx % 2 == 0) Color.WHITE else COLOR_STRIPE,
                    txtColor = COLOR_TEXT_MAIN,
                    isBold = false
                )
            }
        }

        drawTableRow(
            columns = listOf(
                "${context.getString(R.string.ticket_subtotal_sales)} (${context.getString(R.string.ticket_sales_counts_fmt, ticket.totalMealsSold, ticket.totalDrinksSold)})",
                (ticket.totalMealsSold + ticket.totalDrinksSold).toString(),
                "",
                Formatters.formatDa(context, ticket.totalSalesRevenue)
            ),
            weights = salesWeights,
            bgColor = COLOR_SUBTOTAL_BG,
            txtColor = COLOR_PROFIT_GREEN,
            isBold = true,
            rowHeight = 22f
        )
        y += 14f

        // =====================================================================
        // TABLE 4: FINANCIAL SUMMARY
        // =====================================================================
        drawSectionTitle(context.getString(R.string.ticket_sec4_summary))
        val sumWeights = floatArrayOf(5.0f, 2.5f)
        val summaryRows = listOf(
            Triple(context.getString(R.string.ticket_row_sales), Formatters.formatDa(context, ticket.totalSalesRevenue), false),
            Triple(context.getString(R.string.ticket_row_service_purchases), "- ${Formatters.formatDa(context, ticket.servicePurchasesCost)}", false),
            Triple(context.getString(R.string.ticket_row_net_cash), Formatters.formatDa(context, ticket.netCashAfterServicePurchases), true),
            Triple(context.getString(R.string.ticket_row_initial_goods), "- ${Formatters.formatDa(context, ticket.initialGoodsCost)}", false),
            Triple(context.getString(R.string.ticket_row_total_expenses), Formatters.formatDa(context, ticket.totalExpenses), false)
        )
        summaryRows.forEachIndexed { idx, (label, amountStr, bold) ->
            drawTableRow(
                columns = listOf(label, amountStr),
                weights = sumWeights,
                bgColor = if (idx % 2 == 0) Color.WHITE else COLOR_STRIPE,
                txtColor = COLOR_TEXT_MAIN,
                isBold = bold,
                rowHeight = 21f
            )
        }

        val profitColor = if (ticket.netProfit < -0.01) COLOR_PRIMARY_RED else COLOR_PROFIT_GREEN
        drawTableRow(
            columns = listOf(
                context.getString(R.string.ticket_row_net_profit),
                Formatters.formatDa(context, ticket.netProfit)
            ),
            weights = sumWeights,
            bgColor = COLOR_SUBTOTAL_BG,
            txtColor = profitColor,
            isBold = true,
            rowHeight = 25f
        )

        drawFooter(canvas, pageNumber)
        pdf.finishPage(page)

        val dir = File(context.cacheDir, "tickets").apply { mkdirs() }
        // Clean up old cached ticket PDFs beyond 10 files
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }

        val outFile = File(dir, "Ticket_LeBonCoin_$fileStamp.pdf")
        FileOutputStream(outFile).use { out ->
            pdf.writeTo(out)
        }
        pdf.close()
        return outFile
    }

    private fun drawFooter(canvas: Canvas, pageNumber: Int) {
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 8.5f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "Le bon coin — Page $pageNumber",
            PAGE_WIDTH / 2f,
            PAGE_HEIGHT - 14f,
            footerPaint
        )
    }

    private fun fitTextToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end -= 1
        }
        return text.substring(0, end) + ellipsis
    }
}
