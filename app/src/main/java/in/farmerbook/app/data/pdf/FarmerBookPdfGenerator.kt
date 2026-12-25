package `in`.farmerbook.app.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import `in`.farmerbook.app.R
import `in`.farmerbook.app.data.preferences.AppLanguage
import `in`.farmerbook.app.domain.MathAndFormat
import `in`.farmerbook.app.ui.createLocalizedContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

/**
 * Generates paginated A4 PDFs with:
 * - Devanagari + Rupee (₹) support via StaticLayout + bundled Noto Sans Devanagari font
 * - Automatic word-wrapping for long names (never clips)
 * - Optional business name & logo header
 * - Prominent "DEMO" watermark across every page when in Demo mode
 * - Per-page subtotals and final GRAND TOTAL ("KUL JOD")
 * - Safe streaming pagination handling 1,000+ rows off the main thread
 * - Automatic cleanup of stale cached PDFs
 */
object FarmerBookPdfGenerator {

    private const val PAGE_WIDTH = 595   // A4 @ 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2
    private const val FOOTER_RESERVE = 40f
    private const val SUBTOTAL_RESERVE = 28f
    private const val HEADER_GAP = 8f
    const val SHARED_PDF_DIR = "shared_pdfs"

    fun localizedLabels(baseContext: Context, language: AppLanguage): PdfLocalizedLabels {
        val ctx = createLocalizedContext(baseContext, language)
        return PdfLocalizedLabels(
            appName = ctx.getString(R.string.app_name),
            demoWatermark = ctx.getString(R.string.pdf_demo_watermark),
            parchiTitle = ctx.getString(R.string.pdf_parchi_title),
            partyReportTitle = ctx.getString(R.string.pdf_report_party_title),
            farmReportTitle = ctx.getString(R.string.pdf_report_farm_title),
            maalReportTitle = ctx.getString(R.string.pdf_report_maal_title),
            dayReportTitle = ctx.getString(R.string.pdf_report_day_title),
            monthReportTitle = ctx.getString(R.string.pdf_report_month_title),
            kharchaReportTitle = ctx.getString(R.string.pdf_report_kharcha_title),
            stockReportTitle = ctx.getString(R.string.pdf_report_stock_title),
            filterLabel = { ctx.getString(R.string.pdf_filter_label, it) },
            dateLabel = { ctx.getString(R.string.pdf_date_label, it) },
            generatedOn = { ctx.getString(R.string.pdf_generated_on, it) },
            pageLabel = { p, total -> ctx.getString(R.string.pdf_page_label, p, total) },
            pageSubtotal = ctx.getString(R.string.pdf_page_subtotal),
            grandTotal = ctx.getString(R.string.pdf_grand_total),
            colMaal = ctx.getString(R.string.pdf_col_maal),
            colPeti = ctx.getString(R.string.pdf_col_peti),
            colWajan = ctx.getString(R.string.pdf_col_wajan),
            colRate = ctx.getString(R.string.pdf_col_rate),
            colRakam = ctx.getString(R.string.pdf_col_rakam),
            colName = ctx.getString(R.string.pdf_col_name),
            colEntries = ctx.getString(R.string.pdf_col_entries),
            colMila = ctx.getString(R.string.pdf_col_mila),
            colBaaki = ctx.getString(R.string.pdf_col_baaki),
            colDate = ctx.getString(R.string.pdf_col_date),
            colFarm = ctx.getString(R.string.pdf_col_farm),
            colType = ctx.getString(R.string.pdf_col_type),
            colBhag = ctx.getString(R.string.pdf_col_bhag),
            colDetail = ctx.getString(R.string.pdf_col_detail),
            colItem = ctx.getString(R.string.pdf_col_item),
            colAaya = ctx.getString(R.string.pdf_col_aaya),
            colLaga = ctx.getString(R.string.pdf_col_laga),
            colBacha = ctx.getString(R.string.pdf_col_bacha),
            colValue = ctx.getString(R.string.pdf_col_value),
            colStatus = ctx.getString(R.string.pdf_col_status),
            emptyRows = ctx.getString(R.string.pdf_empty_rows),
            maalNoVarietyNote = ctx.getString(R.string.pdf_maal_no_variety_note),
            parchiRateLine = { ctx.getString(R.string.pdf_parchi_rate_line, it) },
            parchiChhatTag = ctx.getString(R.string.pdf_parchi_chhat_tag),
            parchiAdvance = ctx.getString(R.string.pdf_parchi_advance),
            parchiDue = ctx.getString(R.string.pdf_parchi_due),
            kharchaShesh = ctx.getString(R.string.pdf_kharcha_shesh),
            kharchaTotalParapti = ctx.getString(R.string.kharcha_total_parapti),
            kharchaTotalKharcha = ctx.getString(R.string.kharcha_total_kharcha),
            kharchaBikriNote = ctx.getString(R.string.pdf_kharcha_bikri_note),
            stockUnknownRate = ctx.getString(R.string.pdf_stock_unknown_rate),
            typeKharcha = ctx.getString(R.string.kharcha_type_kharcha),
            typeParapti = ctx.getString(R.string.kharcha_type_parapti),
            ratePerKg = ctx.getString(R.string.form_rate_per_kg),
            ratePerPeti = ctx.getString(R.string.form_rate_per_peti),
            partyLabel = ctx.getString(R.string.detail_party),
            farmLabel = ctx.getString(R.string.detail_farm),
            biltiNoLabel = ctx.getString(R.string.detail_bilti_no),
            grahakLabel = ctx.getString(R.string.detail_grahak),
            noteLabel = ctx.getString(R.string.detail_note),
            totalPetiLabel = ctx.getString(R.string.detail_total_peti),
            totalWeightLabel = ctx.getString(R.string.detail_total_weight),
            receivedLabel = ctx.getString(R.string.detail_received),
            stockHealthKhatam = ctx.getString(R.string.stock_health_khatam),
            stockHealthKam = ctx.getString(R.string.stock_health_kam),
            stockHealthTheek = ctx.getString(R.string.stock_health_theek),
        )
    }

    data class GeneratedPdfResult(
        val file: File,
        val pageCount: Int,
        val rowCount: Int,
    )

    suspend fun generatePdfFile(
        context: Context,
        spec: PdfReportSpec,
        labels: PdfLocalizedLabels,
    ): GeneratedPdfResult = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, SHARED_PDF_DIR).apply { mkdirs() }
        // Clean up stale PDFs before creating a new one
        cleanupOldPdfs(context, maxAgeMillis = 0L)

        val safeSlug = spec.fileSlug.replace(Regex("[^A-Za-z0-9_-]"), "_").take(48).ifBlank { "report" }
        val outputFile = File(dir, "FarmerBook_${safeSlug}_${System.currentTimeMillis()}.pdf")

        val baseTypeface = loadDevanagariSafeTypeface(context)
        val boldTypeface = Typeface.create(baseTypeface, Typeface.BOLD)
        val logoBitmap = loadLogoBitmap(spec.businessLogoPath)

        val paints = PdfPaints(baseTypeface, boldTypeface)
        val colWidths = computeColumnWidths(spec.columns, CONTENT_WIDTH)

        // Pre-paginate rows cleanly without keeping all canvases open at once
        val pages = paginateRows(spec, colWidths, paints)
        val totalPages = pages.size
        val pdfDoc = PdfDocument()

        try {
            pages.forEachIndexed { idx, pageSlice ->
                val pageNum = idx + 1
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas

                // White background
                canvas.drawColor(Color.WHITE)

                var y = MARGIN
                if (pageNum == 1) {
                    y = drawFirstPageHeader(canvas, spec, logoBitmap, paints, y)
                } else {
                    y = drawContinuationHeader(canvas, spec, paints, y)
                }

                // Table column header
                y = drawTableHeader(canvas, spec.columns, colWidths, paints, y)

                // Rows
                if (pageSlice.rows.isEmpty()) {
                    y = drawWrappedText(
                        canvas = canvas,
                        text = labels.emptyRows,
                        paint = paints.body,
                        x = MARGIN + 6f,
                        y = y + 10f,
                        width = (CONTENT_WIDTH - 12f).toInt(),
                        align = Layout.Alignment.ALIGN_NORMAL,
                    ) + 12f
                } else {
                    pageSlice.rows.forEachIndexed { rIdx, row ->
                        y = drawTableRow(canvas, spec.columns, colWidths, row, rIdx % 2 == 1, paints, y)
                    }
                }

                // Per-page subtotal row (for non-empty report tables)
                if (spec.subtotalLabel.isNotBlank() && pageSlice.hasSubtotalValue && !spec.isParchi) {
                    y += 4f
                    y = drawSubtotalBar(
                        canvas = canvas,
                        label = spec.subtotalLabel,
                        valueText = MathAndFormat.formatIndianRupees(pageSlice.pageSubtotal),
                        paints = paints,
                        y = y,
                    )
                }

                // Grand Total summary block on the last page
                if (pageNum == totalPages && spec.totalLines.isNotEmpty()) {
                    y += 10f
                    val boxBottomNeeded = spec.totalLines.size * 22f + 22f
                    if (y + boxBottomNeeded > PAGE_HEIGHT - MARGIN - FOOTER_RESERVE) {
                        // Draw footer and DEMO watermark on current page before finishing? Handled via pageCount reserve in paginateRows
                    }
                    drawTotalsCard(canvas, spec.totalLines, paints, y)
                }

                // Footer (generated date + page X/Y)
                drawFooter(canvas, spec.footerGeneratedText, labels.pageLabel(pageNum, totalPages), paints)

                // Prominent DEMO watermark stamped across every page
                if (spec.isDemoWatermark) {
                    drawDemoWatermark(canvas, labels.demoWatermark, paints)
                }

                pdfDoc.finishPage(page)
            }

            FileOutputStream(outputFile).use { fos ->
                pdfDoc.writeTo(fos)
            }
        } finally {
            pdfDoc.close()
            logoBitmap?.recycle()
        }

        GeneratedPdfResult(
            file = outputFile,
            pageCount = totalPages,
            rowCount = spec.rows.size,
        )
    }

    fun cleanupOldPdfs(context: Context, maxAgeMillis: Long = 10 * 60 * 1000L) {
        val dir = File(context.cacheDir, SHARED_PDF_DIR)
        if (!dir.exists()) return
        val cutoff = System.currentTimeMillis() - maxAgeMillis
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (maxAgeMillis == 0L || file.lastModified() <= cutoff)) {
                runCatching { file.delete() }
            }
        }
    }

    internal data class PageSlice(
        val rows: List<PdfTableRow>,
        val pageSubtotal: BigDecimal,
        val hasSubtotalValue: Boolean,
    )

    internal fun planPagesForVerification(spec: PdfReportSpec): List<PageSlice> {
        val colWidths = computeColumnWidths(spec.columns, CONTENT_WIDTH)
        val firstHeaderEst = 96f + spec.subtitleLines.size * 14f + (if (spec.noteLine.isNotBlank()) 24f else 0f)
        return paginateCore(spec, firstHeaderEst) { row ->
            val maxLines = spec.columns.indices.maxOfOrNull { idx ->
                val text = row.cells.getOrElse(idx) { "" }
                val charsPerLine = (colWidths[idx] / 4.8f).toInt().coerceAtLeast(6)
                ((text.length + charsPerLine - 1) / charsPerLine).coerceAtLeast(1)
            } ?: 1
            maxLines * 12f + 8f
        }
    }

    private fun paginateRows(
        spec: PdfReportSpec,
        colWidths: FloatArray,
        paints: PdfPaints,
    ): List<PageSlice> {
        val firstHeaderEst = estimateFirstPageHeaderHeight(spec, paints)
        return paginateCore(spec, firstHeaderEst) { row ->
            measureRowHeight(spec.columns, colWidths, row, paints)
        }
    }

    private fun paginateCore(
        spec: PdfReportSpec,
        firstHeaderEst: Float,
        measureRow: (PdfTableRow) -> Float,
    ): List<PageSlice> {
        if (spec.rows.isEmpty()) {
            return listOf(PageSlice(emptyList(), BigDecimal.ZERO, false))
        }

        val contHeaderEst = 44f
        val tableHeaderH = 26f
        val totalsBoxH = if (spec.totalLines.isEmpty()) 0f else spec.totalLines.size * 22f + 36f
        val maxContentBottom = PAGE_HEIGHT - MARGIN - FOOTER_RESERVE - (if (!spec.isParchi) SUBTOTAL_RESERVE else 8f)

        val slices = mutableListOf<PageSlice>()
        var currentRows = mutableListOf<PdfTableRow>()
        var currentSubtotal = BigDecimal.ZERO
        var currentHasSub = false
        var cursorY = MARGIN + firstHeaderEst + tableHeaderH

        for (row in spec.rows) {
            val rowH = measureRow(row)
            if (currentRows.isNotEmpty() && cursorY + rowH > maxContentBottom) {
                slices += PageSlice(currentRows, currentSubtotal, currentHasSub)
                currentRows = mutableListOf()
                currentSubtotal = BigDecimal.ZERO
                currentHasSub = false
                cursorY = MARGIN + contHeaderEst + tableHeaderH
            }
            currentRows += row
            if (row.numericSubtotalAmount != null) {
                currentSubtotal = currentSubtotal.add(row.numericSubtotalAmount)
                currentHasSub = true
            }
            cursorY += rowH
        }

        // If totals block won't fit on the last row page, push an extra clean summary page
        if (currentRows.isNotEmpty() && totalsBoxH > 0f && cursorY + totalsBoxH > PAGE_HEIGHT - MARGIN - FOOTER_RESERVE) {
            slices += PageSlice(currentRows, currentSubtotal, currentHasSub)
            slices += PageSlice(emptyList(), BigDecimal.ZERO, false)
        } else {
            slices += PageSlice(currentRows, currentSubtotal, currentHasSub)
        }

        return slices
    }

    private fun estimateFirstPageHeaderHeight(spec: PdfReportSpec, paints: PdfPaints): Float {
        var h = 58f // business name + report title
        h += spec.subtitleLines.sumOf { line ->
            buildStaticLayout(line, paints.bodySmall, CONTENT_WIDTH.toInt(), Layout.Alignment.ALIGN_NORMAL).height.toDouble() + 4.0
        }.toFloat()
        if (spec.noteLine.isNotBlank()) {
            h += buildStaticLayout(spec.noteLine, paints.note, CONTENT_WIDTH.toInt(), Layout.Alignment.ALIGN_NORMAL).height + 10f
        }
        return h + HEADER_GAP
    }

    private fun drawFirstPageHeader(
        canvas: Canvas,
        spec: PdfReportSpec,
        logo: Bitmap?,
        paints: PdfPaints,
        startY: Float,
    ): Float {
        var y = startY
        val logoSize = 40f
        val textLeft = if (logo != null) MARGIN + logoSize + 10f else MARGIN
        val textWidth = (PAGE_WIDTH - MARGIN - textLeft).toInt()

        if (logo != null) {
            val dest = RectF(MARGIN, y, MARGIN + logoSize, y + logoSize)
            canvas.drawBitmap(logo, null, dest, null)
        }

        val nameH = drawWrappedText(
            canvas,
            spec.businessName,
            paints.brandTitle,
            textLeft,
            y,
            textWidth,
            Layout.Alignment.ALIGN_NORMAL,
        )
        val titleY = y + nameH + 2f
        val titleH = drawWrappedText(
            canvas,
            spec.reportTitle,
            paints.reportTitle,
            textLeft,
            titleY,
            textWidth,
            Layout.Alignment.ALIGN_NORMAL,
        )
        y = maxOf(titleY + titleH, if (logo != null) startY + logoSize else titleY + titleH) + 8f

        // Green accent rule
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, paints.accentRule)
        y += 8f

        spec.subtitleLines.forEach { line ->
            y += drawWrappedText(
                canvas,
                line,
                paints.bodySmall,
                MARGIN,
                y,
                CONTENT_WIDTH.toInt(),
                Layout.Alignment.ALIGN_NORMAL,
            ) + 3f
        }

        if (spec.noteLine.isNotBlank()) {
            y += 2f
            val noteBoxH = buildStaticLayout(spec.noteLine, paints.note, (CONTENT_WIDTH - 12f).toInt(), Layout.Alignment.ALIGN_NORMAL).height + 8f
            canvas.drawRoundRect(
                RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + noteBoxH),
                4f, 4f, paints.noteBg,
            )
            drawWrappedText(canvas, spec.noteLine, paints.note, MARGIN + 6f, y + 4f, (CONTENT_WIDTH - 12f).toInt(), Layout.Alignment.ALIGN_NORMAL)
            y += noteBoxH + 4f
        }

        return y + HEADER_GAP
    }

    private fun drawContinuationHeader(
        canvas: Canvas,
        spec: PdfReportSpec,
        paints: PdfPaints,
        startY: Float,
    ): Float {
        val label = "${spec.businessName} — ${spec.reportTitle}"
        val h = drawWrappedText(canvas, label, paints.headerSmallBold, MARGIN, startY, CONTENT_WIDTH.toInt(), Layout.Alignment.ALIGN_NORMAL)
        val y = startY + h + 6f
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, paints.accentRule)
        return y + 8f
    }

    private fun drawTableHeader(
        canvas: Canvas,
        columns: List<PdfColumn>,
        widths: FloatArray,
        paints: PdfPaints,
        startY: Float,
    ): Float {
        val h = 24f
        canvas.drawRect(MARGIN, startY, PAGE_WIDTH - MARGIN, startY + h, paints.tableHeaderBg)
        var x = MARGIN
        columns.forEachIndexed { idx, col ->
            val align = if (col.alignEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            val cellW = (widths[idx] - 6f).toInt().coerceAtLeast(16)
            val layout = buildStaticLayout(col.title, paints.tableHeaderText, cellW, align)
            val textY = startY + ((h - layout.height) / 2f).coerceAtLeast(2f)
            canvas.save()
            canvas.translate(x + 3f, textY)
            layout.draw(canvas)
            canvas.restore()
            x += widths[idx]
        }
        return startY + h
    }

    private fun measureRowHeight(
        columns: List<PdfColumn>,
        widths: FloatArray,
        row: PdfTableRow,
        paints: PdfPaints,
    ): Float {
        val paint = if (row.isAccentNote) paints.bodySmallBold else paints.body
        var maxH = 16f
        columns.forEachIndexed { idx, col ->
            val text = row.cells.getOrElse(idx) { "" }
            val cellW = (widths[idx] - 6f).toInt().coerceAtLeast(16)
            val align = if (col.alignEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            val h = buildStaticLayout(text, paint, cellW, align).height.toFloat()
            if (h > maxH) maxH = h
        }
        return maxH + 8f
    }

    private fun drawTableRow(
        canvas: Canvas,
        columns: List<PdfColumn>,
        widths: FloatArray,
        row: PdfTableRow,
        striped: Boolean,
        paints: PdfPaints,
        startY: Float,
    ): Float {
        val rowH = measureRowHeight(columns, widths, row, paints)
        when {
            row.isAccentNote -> canvas.drawRect(MARGIN, startY, PAGE_WIDTH - MARGIN, startY + rowH, paints.accentRowBg)
            striped -> canvas.drawRect(MARGIN, startY, PAGE_WIDTH - MARGIN, startY + rowH, paints.zebraBg)
        }
        val paint = if (row.isAccentNote) paints.bodySmallBold else paints.body
        var x = MARGIN
        columns.forEachIndexed { idx, col ->
            val text = row.cells.getOrElse(idx) { "" }
            val cellW = (widths[idx] - 6f).toInt().coerceAtLeast(16)
            val align = if (col.alignEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            drawWrappedText(canvas, text, paint, x + 3f, startY + 4f, cellW, align)
            x += widths[idx]
        }
        canvas.drawLine(MARGIN, startY + rowH, PAGE_WIDTH - MARGIN, startY + rowH, paints.rowDivider)
        return startY + rowH
    }

    private fun drawSubtotalBar(
        canvas: Canvas,
        label: String,
        valueText: String,
        paints: PdfPaints,
        y: Float,
    ): Float {
        val h = 22f
        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + h, paints.subtotalBg)
        drawWrappedText(canvas, label, paints.bodySmallBold, MARGIN + 6f, y + 4f, (CONTENT_WIDTH * 0.6f).toInt(), Layout.Alignment.ALIGN_NORMAL)
        drawWrappedText(canvas, valueText, paints.bodySmallBold, MARGIN + CONTENT_WIDTH * 0.6f, y + 4f, (CONTENT_WIDTH * 0.4f - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
        return y + h
    }

    private fun drawTotalsCard(
        canvas: Canvas,
        lines: List<PdfTotalLine>,
        paints: PdfPaints,
        startY: Float,
    ): Float {
        var y = startY
        val cardH = lines.size * 20f + 16f
        canvas.drawRoundRect(
            RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + cardH),
            6f, 6f, paints.totalsBg,
        )
        canvas.drawRoundRect(
            RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + cardH),
            6f, 6f, paints.totalsBorder,
        )
        y += 8f
        lines.forEach { line ->
            val paint = if (line.isGrandTotal) paints.grandTotalText else paints.bodyBold
            drawWrappedText(canvas, line.label, paint, MARGIN + 10f, y, (CONTENT_WIDTH * 0.55f).toInt(), Layout.Alignment.ALIGN_NORMAL)
            drawWrappedText(canvas, line.value, paint, MARGIN + CONTENT_WIDTH * 0.55f, y, (CONTENT_WIDTH * 0.45f - 10f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
            y += 20f
        }
        return y + 8f
    }

    private fun drawFooter(
        canvas: Canvas,
        generatedText: String,
        pageLabel: String,
        paints: PdfPaints,
    ) {
        val y = PAGE_HEIGHT - MARGIN - 16f
        canvas.drawLine(MARGIN, y - 4f, PAGE_WIDTH - MARGIN, y - 4f, paints.rowDivider)
        drawWrappedText(canvas, generatedText, paints.footer, MARGIN, y, (CONTENT_WIDTH * 0.6f).toInt(), Layout.Alignment.ALIGN_NORMAL)
        drawWrappedText(canvas, pageLabel, paints.footer, MARGIN + CONTENT_WIDTH * 0.6f, y, (CONTENT_WIDTH * 0.4f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
    }

    private fun drawDemoWatermark(
        canvas: Canvas,
        watermarkText: String,
        paints: PdfPaints,
    ) {
        canvas.save()
        canvas.rotate(-35f, PAGE_WIDTH / 2f, PAGE_HEIGHT / 2f)
        canvas.drawText(watermarkText, PAGE_WIDTH / 2f, PAGE_HEIGHT / 2f + 28f, paints.watermark)
        canvas.restore()
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        width: Int,
        align: Layout.Alignment,
    ): Int {
        val layout = buildStaticLayout(text, paint, width.coerceAtLeast(8), align)
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height
    }

    private fun buildStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        align: Layout.Alignment,
    ): StaticLayout {
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width.coerceAtLeast(8))
            .setAlignment(align)
            .setLineSpacing(0f, 1.08f)
            .setIncludePad(false)
            .build()
    }

    private fun computeColumnWidths(columns: List<PdfColumn>, totalWidth: Float): FloatArray {
        val weightSum = columns.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
        return FloatArray(columns.size) { idx -> (columns[idx].weight / weightSum) * totalWidth }
    }

    private fun loadDevanagariSafeTypeface(context: Context): Typeface {
        return runCatching {
            ResourcesCompat.getFont(context, R.font.noto_sans_devanagari)
        }.getOrNull() ?: Typeface.SANS_SERIF
    }

    private fun loadLogoBitmap(path: String): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private class PdfPaints(regular: Typeface, bold: Typeface) {
        val brandTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 16f
            color = Color.rgb(27, 94, 32) // Deep FarmerBook Green
        }
        val reportTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 12f
            color = Color.rgb(33, 37, 41)
        }
        val headerSmallBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 10f
            color = Color.rgb(27, 94, 32)
        }
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular
            textSize = 8.5f
            color = Color.rgb(33, 37, 41)
        }
        val bodyBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 9.5f
            color = Color.rgb(33, 37, 41)
        }
        val bodySmall = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular
            textSize = 8.5f
            color = Color.rgb(66, 73, 79)
        }
        val bodySmallBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 8.5f
            color = Color.rgb(27, 94, 32)
        }
        val note = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular
            textSize = 8f
            color = Color.rgb(74, 85, 104)
        }
        val tableHeaderText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 8.5f
            color = Color.WHITE
        }
        val grandTotalText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 11f
            color = Color.rgb(27, 94, 32)
        }
        val footer = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular
            textSize = 7.5f
            color = Color.rgb(95, 99, 104)
        }
        val watermark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 96f
            textAlign = Paint.Align.CENTER
            color = Color.argb(38, 198, 40, 40) // Translucent red "DEMO"
        }
        val tableHeaderBg = Paint().apply {
            color = Color.rgb(27, 94, 32)
            style = Paint.Style.FILL
        }
        val zebraBg = Paint().apply {
            color = Color.rgb(245, 249, 245)
            style = Paint.Style.FILL
        }
        val accentRowBg = Paint().apply {
            color = Color.rgb(232, 245, 233)
            style = Paint.Style.FILL
        }
        val subtotalBg = Paint().apply {
            color = Color.rgb(238, 242, 238)
            style = Paint.Style.FILL
        }
        val totalsBg = Paint().apply {
            color = Color.rgb(232, 245, 233)
            style = Paint.Style.FILL
        }
        val totalsBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(27, 94, 32)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val noteBg = Paint().apply {
            color = Color.rgb(248, 249, 250)
            style = Paint.Style.FILL
        }
        val accentRule = Paint().apply {
            color = Color.rgb(27, 94, 32)
            strokeWidth = 1.5f
        }
        val rowDivider = Paint().apply {
            color = Color.rgb(220, 224, 220)
            strokeWidth = 0.6f
        }
    }
}
