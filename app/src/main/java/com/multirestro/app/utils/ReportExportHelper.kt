package com.multirestro.app.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.multirestro.app.manager_single_res_dash.models.ReportSummaryModel
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Utility helper class for generating, exporting, and printing Sales & Financial Reports.
 */
object ReportExportHelper {

    private const val TAG = "ReportExportHelper"

    /**
     * Generates a professional PDF Sales Report and saves it to device storage (Downloads folder).
     * Opens the PDF viewer upon completion.
     */
    fun exportReportToPdf(
        context: Context,
        reportSummary: ReportSummaryModel,
        filterLabel: String,
        restaurantName: String = "MultiRestro Outlet"
    ) {
        try {
            Log.i(TAG, "exportReportToPdf: Generating PDF for $restaurantName (Filter: $filterLabel)...")
            val pdfDocument = createPdfDocument(reportSummary, filterLabel, restaurantName)

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "SalesReport_${restaurantName.replace(" ", "_")}_$timestamp.pdf"

            val savedUri = savePdfToDownloads(context, pdfDocument, fileName)
            pdfDocument.close()

            if (savedUri != null) {
                Toast.makeText(context, "📥 PDF Report saved to Downloads!", Toast.LENGTH_LONG).show()
                openPdfFile(context, savedUri)
            } else {
                Toast.makeText(context, "Failed to save PDF Report", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error generating PDF report", e)
            Toast.makeText(context, "Error generating PDF: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Sends the Sales Report directly to the system PrintManager (Thermal / Bluetooth / Wi-Fi Printers).
     */
    fun printReportSummary(
        context: Context,
        reportSummary: ReportSummaryModel,
        filterLabel: String,
        restaurantName: String = "MultiRestro Outlet"
    ) {
        try {
            Log.i(TAG, "printReportSummary: Spooling print job for $restaurantName...")
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            if (printManager == null) {
                Toast.makeText(context, "Print service unavailable on this device", Toast.LENGTH_SHORT).show()
                return
            }

            val jobName = "Sales_Report_${restaurantName.replace(" ", "_")}"
            val pdfDocument = createPdfDocument(reportSummary, filterLabel, restaurantName)

            val tempFile = File(context.cacheDir, "temp_print_report.pdf")
            val outputStream = FileOutputStream(tempFile)
            pdfDocument.writeTo(outputStream)
            outputStream.close()
            pdfDocument.close()

            printManager.print(jobName, object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes?,
                    cancellationSignal: android.os.CancellationSignal?,
                    callback: LayoutResultCallback?,
                    extras: android.os.Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback?.onLayoutCancelled()
                        return
                    }
                    val info = PrintDocumentInfo.Builder(jobName)
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(1)
                        .build()
                    callback?.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor?,
                    cancellationSignal: android.os.CancellationSignal?,
                    callback: WriteResultCallback?
                ) {
                    try {
                        val input: InputStream = tempFile.inputStream()
                        val output: OutputStream = FileOutputStream(destination?.fileDescriptor)
                        input.copyTo(output)
                        input.close()
                        output.close()
                        callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        Log.e(TAG, "Error writing print document", e)
                        callback?.onWriteFailed(e.message)
                    }
                }
            }, null)

        } catch (e: Exception) {
            Log.e(TAG, "Error initiating print job", e)
            Toast.makeText(context, "Print Error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createPdfDocument(
        summary: ReportSummaryModel,
        filterLabel: String,
        restaurantName: String
    ): PdfDocument {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 portrait (595x842 pt)
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        val paint = Paint().apply { isAntiAlias = true }
        var yPos = 40f

        // --- HEADER ---
        paint.color = Color.parseColor("#3B82F6") // Primary Blue
        canvas.drawRect(0f, 0f, 595f, 90f, paint)

        paint.color = Color.WHITE
        paint.textSize = 22f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(restaurantName.uppercase(Locale.getDefault()), 30f, 45f, paint)

        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("SALES & FINANCIAL CLOSURE REPORT", 30f, 68f, paint)

        val currentDateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        paint.textSize = 10f
        paint.color = Color.parseColor("#E0E7FF")
        canvas.drawText("Generated: $currentDateStr", 380f, 45f, paint)
        canvas.drawText("Period: $filterLabel", 380f, 65f, paint)

        yPos = 120f

        // --- SUMMARY METRICS CARD GRID ---
        paint.color = Color.parseColor("#F8FAFC")
        canvas.drawRoundRect(25f, yPos, 570f, yPos + 110f, 12f, 12f, paint)

        paint.color = Color.parseColor("#E2E8F0")
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        canvas.drawRoundRect(25f, yPos, 570f, yPos + 110f, 12f, 12f, paint)

        paint.style = Paint.Style.FILL

        // Total Sales
        drawMetricBox(canvas, paint, "TOTAL REVENUE", "₹ ${formatMoney(summary.totalRevenue)}", 40f, yPos + 25f, "#10B981")
        // Total Orders
        drawMetricBox(canvas, paint, "TOTAL ORDERS", "${summary.totalOrders}", 180f, yPos + 25f, "#3B82F6")
        // Avg Order Value
        drawMetricBox(canvas, paint, "AVG ORDER VALUE", "₹ ${formatMoney(summary.avgOrderValue)}", 320f, yPos + 25f, "#6366F1")
        // Total Discounts
        drawMetricBox(canvas, paint, "DISCOUNTS GIVEN", "₹ ${formatMoney(summary.totalDiscounts)}", 460f, yPos + 25f, "#EF4444")

        // Gross Subtotal & GST
        paint.color = Color.parseColor("#64748B")
        paint.textSize = 10f
        canvas.drawText("Net Subtotal: ₹ ${formatMoney(summary.grossSubtotal)}   |   Total Tax (GST): ₹ ${formatMoney(summary.totalGst)}", 40f, yPos + 95f, paint)

        yPos += 135f

        // --- PAYMENT & CHANNEL BREAKDOWN ---
        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("COLLECTION & CHANNEL BREAKDOWN", 30f, yPos, paint)

        yPos += 12f
        paint.color = Color.parseColor("#CBD5E1")
        canvas.drawLine(30f, yPos, 565f, yPos, paint)
        yPos += 20f

        // Cash, UPI, Card Breakdown
        paint.textSize = 11f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)

        paint.color = Color.parseColor("#334155")
        canvas.drawText("💵 Cash Collection:", 40f, yPos, paint)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("₹ ${formatMoney(summary.cashAmount)}", 160f, yPos, paint)

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("📱 UPI / Digital:", 230f, yPos, paint)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("₹ ${formatMoney(summary.upiAmount)}", 340f, yPos, paint)

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("💳 Card Collection:", 410f, yPos, paint)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("₹ ${formatMoney(summary.cardAmount)}", 520f, yPos, paint)

        yPos += 24f

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("🍽️ Dine-In Sales:", 40f, yPos, paint)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("₹ ${formatMoney(summary.dineInSales)} (${summary.dineInOrders} orders)", 160f, yPos, paint)

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("📦 Takeaway / Delivery:", 320f, yPos, paint)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("₹ ${formatMoney(summary.takeawaySales)} (${summary.takeawayOrders} orders)", 460f, yPos, paint)

        yPos += 35f

        // --- COMPLETED ORDERS TABLE ---
        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("COMPLETED ORDERS LOG (${summary.completedOrders.size})", 30f, yPos, paint)

        yPos += 12f
        // Table Header Fill
        paint.color = Color.parseColor("#F1F5F9")
        canvas.drawRect(25f, yPos, 570f, yPos + 22f, paint)

        paint.color = Color.parseColor("#475569")
        paint.textSize = 10f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("ORDER ID", 35f, yPos + 15f, paint)
        canvas.drawText("TABLE / TYPE", 140f, yPos + 15f, paint)
        canvas.drawText("PAYMENT", 260f, yPos + 15f, paint)
        canvas.drawText("ITEMS", 370f, yPos + 15f, paint)
        canvas.drawText("TOTAL (₹)", 490f, yPos + 15f, paint)

        yPos += 22f

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textSize = 9.5f

        val ordersToDisplay = summary.completedOrders.take(25)
        for ((index, order) in ordersToDisplay.withIndex()) {
            if (yPos > 800f) break

            paint.color = if (index % 2 == 0) Color.WHITE else Color.parseColor("#F8FAFC")
            canvas.drawRect(25f, yPos, 570f, yPos + 20f, paint)

            paint.color = Color.parseColor("#1E293B")
            val displayOrderId = if (order.orderId.startsWith("#")) order.orderId else "#${order.orderId}"
            canvas.drawText(displayOrderId, 35f, yPos + 14f, paint)
            canvas.drawText(order.tableName.ifEmpty { order.orderType }, 140f, yPos + 14f, paint)
            canvas.drawText(order.paymentMethod.ifEmpty { "Cash" }, 260f, yPos + 14f, paint)
            canvas.drawText("${order.totalItems} Items", 370f, yPos + 14f, paint)

            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("₹ ${formatMoney(order.grandTotal)}", 490f, yPos + 14f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)

            yPos += 20f
        }

        // --- FOOTER ---
        paint.color = Color.parseColor("#94A3B8")
        paint.textSize = 9f
        canvas.drawText("Generated via MultiRestro Master Dashboard POS System", 170f, 825f, paint)

        pdfDocument.finishPage(page)
        return pdfDocument
    }

    private fun drawMetricBox(
        canvas: Canvas,
        paint: Paint,
        label: String,
        value: String,
        x: Float,
        y: Float,
        accentHex: String
    ) {
        paint.color = Color.parseColor("#64748B")
        paint.textSize = 8.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(label, x, y, paint)

        paint.color = Color.parseColor(accentHex)
        paint.textSize = 15f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(value, x, y + 20f, paint)
    }

    private fun formatMoney(amount: Double): String {
        return String.format(Locale.US, "%.2f", amount)
    }

    private fun savePdfToDownloads(context: Context, pdfDocument: PdfDocument, fileName: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { outputStream ->
                    pdfDocument.writeTo(outputStream)
                }
            }
            uri
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val file = File(downloadsDir, fileName)
            FileOutputStream(file).use { outputStream ->
                pdfDocument.writeTo(outputStream)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    private fun openPdfFile(context: Context, uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open Sales Report PDF"))
        } catch (e: Exception) {
            Log.e(TAG, "No PDF viewer app found on device", e)
            Toast.makeText(context, "PDF saved to Downloads folder", Toast.LENGTH_SHORT).show()
        }
    }
}
