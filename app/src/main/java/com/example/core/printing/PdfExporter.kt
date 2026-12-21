package com.example.core.printing

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.core.common.MoneyFormatter
import com.example.domain.models.DashboardMetrics
import com.example.domain.models.ShopSettings
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExporter {
    fun exportInvoicePdf(
        context: Context,
        title: String,
        bodyLines: List<String>
    ): Result<File> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40)
            val file = File(exportDir, "${safeName}_${System.currentTimeMillis()}.pdf")

            val document = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                val headerPaint = Paint().apply {
                    color = Color.parseColor("#0B6B4F")
                    style = Paint.Style.FILL
                }
                canvas.drawRect(0f, 0f, 595f, 88f, headerPaint)

                val titlePaint = Paint().apply {
                    color = Color.WHITE
                    textSize = 20f
                    isFakeBoldText = true
                    isAntiAlias = true
                }
                canvas.drawText("MALIK ZIDII", 36f, 42f, titlePaint)

                val subPaint = Paint().apply {
                    color = Color.parseColor("#E7BC66")
                    textSize = 11f
                    isAntiAlias = true
                }
                canvas.drawText("Smart billing for every shop.  |  $title", 36f, 64f, subPaint)

                val bodyPaint = Paint().apply {
                    color = Color.parseColor("#1B1F1D")
                    textSize = 11f
                    isAntiAlias = true
                }
                var y = 122f
                for (line in bodyLines) {
                    if (y > 800f) break
                    canvas.drawText(line, 36f, y, bodyPaint)
                    y += 18f
                }

                document.finishPage(page)
                FileOutputStream(file).use { out -> document.writeTo(out) }
            } finally {
                runCatching { document.close() }
            }
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildDailyClosingLines(
        settings: ShopSettings,
        metrics: DashboardMetrics,
        filterLabel: String,
        generatedAtMillis: Long = System.currentTimeMillis()
    ): List<String> {
        val dateText = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US).format(Date(generatedAtMillis))
        return listOf(
            "Shop: ${settings.shopName}",
            "Period: $filterLabel   |   Generated: $dateText",
            "Address: ${settings.address.ifBlank { "Single-Shop Branch" }}",
            "----------------------------------------------------------------",
            "REVENUE & ORDERS",
            "Total Revenue: ${MoneyFormatter.formatPaisa(metrics.totalRevenuePaisa)}",
            "Today's Sales: ${MoneyFormatter.formatPaisa(metrics.todaySalesPaisa)}",
            "Total Orders: ${metrics.totalOrders}  (Pending: ${metrics.pendingOrders}, Completed: ${metrics.completedOrders})",
            "Discounts Applied: ${MoneyFormatter.formatPaisa(metrics.totalDiscountsPaisa)}",
            "Returns: ${MoneyFormatter.formatPaisa(metrics.totalReturnsPaisa)}",
            "Outstanding Balances: ${MoneyFormatter.formatPaisa(metrics.totalOutstandingPaisa)}",
            "----------------------------------------------------------------",
            "PROFITABILITY (Saved Cost Snapshots)",
            "Operating Expenses: ${MoneyFormatter.formatPaisa(metrics.totalExpensesPaisa)}",
            "Gross Profit: ${MoneyFormatter.formatPaisa(metrics.grossProfitPaisa)}",
            "Net Profit: ${MoneyFormatter.formatPaisa(metrics.netProfitPaisa)}",
            "Inventory Valuation: ${MoneyFormatter.formatPaisa(metrics.inventoryValuationPaisa)}",
            "----------------------------------------------------------------",
            "TEAM & CUSTOMERS",
            "Products: ${metrics.totalProducts} total, ${metrics.activeProducts} active, ${metrics.lowStockProducts} low stock",
            "Sellers: ${metrics.totalSellers} total, ${metrics.activeSellers} active, ${metrics.inactiveSellers} inactive",
            "Customers: ${metrics.totalCustomers} total, ${metrics.newCustomers} new, ${metrics.activeCustomers} active now",
            "----------------------------------------------------------------",
            "PAYMENT SUMMARY"
        ) + metrics.paymentSummaries.map {
            "${it.method}: ${MoneyFormatter.formatPaisa(it.totalPaisa)} (${it.count} payments)"
        } + listOf(
            "----------------------------------------------------------------",
            settings.receiptFooter
        )
    }

    fun exportDailyClosingReportPdf(
        context: Context,
        settings: ShopSettings,
        metrics: DashboardMetrics,
        filterLabel: String
    ): Result<File> {
        val lines = buildDailyClosingLines(settings, metrics, filterLabel)
        return exportInvoicePdf(context, "Daily_Closing_Report", lines)
    }

    fun buildBrandedOrderInvoiceLines(
        settings: ShopSettings,
        order: com.example.domain.models.OrderRecord,
        items: List<com.example.domain.models.OrderItemRecord>
    ): List<String> {
        val invNo = order.orderNumber.ifBlank { "ORD-${order.id.takeLast(6).uppercase()}" }
        val dateText = order.createdAt?.toDate()?.let {
            SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US).format(it)
        } ?: SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US).format(Date())
        val lines = mutableListOf(
            "Shop: ${settings.shopName.ifBlank { "Malik Zidii" }}  |  Phone: ${settings.phone.ifBlank { "-" }}",
            "Address: ${settings.address.ifBlank { "Single-Shop Branch" }}",
            "----------------------------------------------------------------",
            "Invoice / Order: $invNo   |   Date: $dateText",
            "Channel: ${order.channel}   |   Status: ${order.status}",
            "Payment: ${order.paymentMethod} (${order.paymentStatus})",
            "Customer: ${order.customerName.ifBlank { order.customerId.take(12) }}  |  Phone: ${order.customerPhone.ifBlank { "-" }}"
        )
        if (order.deliveryAddress.isNotBlank()) {
            lines.add("Delivery: ${order.deliveryAddress}, ${order.deliveryCity}")
        }
        if (order.paymentReference.isNotBlank()) {
            lines.add("Payment Ref: ${order.paymentReference}")
        }
        lines.add("----------------------------------------------------------------")
        lines.add("ITEMS")
        items.filter { it.orderId == order.id }.forEach { item ->
            lines.add("${item.productName}  x${item.quantity} @ ${MoneyFormatter.formatPaisa(item.unitPricePaisa)} = ${MoneyFormatter.formatPaisa(item.lineTotalPaisa)}")
        }
        lines.add("----------------------------------------------------------------")
        lines.add("Subtotal: ${MoneyFormatter.formatPaisa(order.subtotalPaisa)}")
        if (order.discountPaisa > 0L) lines.add("Discount: -${MoneyFormatter.formatPaisa(order.discountPaisa)}")
        if (order.taxPaisa > 0L) lines.add("Tax: ${MoneyFormatter.formatPaisa(order.taxPaisa)}")
        if (order.deliveryFeePaisa > 0L) lines.add("Delivery Fee: ${MoneyFormatter.formatPaisa(order.deliveryFeePaisa)}")
        lines.add("TOTAL: ${MoneyFormatter.formatPaisa(order.totalPaisa)}")
        lines.add("Paid: ${MoneyFormatter.formatPaisa(order.amountPaidPaisa)}  |  Outstanding: ${MoneyFormatter.formatPaisa(order.balanceDuePaisa)}")
        lines.add("----------------------------------------------------------------")
        lines.add(settings.receiptFooter)
        return lines
    }

    fun exportBrandedOrderInvoicePdf(
        context: Context,
        settings: ShopSettings,
        order: com.example.domain.models.OrderRecord,
        items: List<com.example.domain.models.OrderItemRecord>
    ): Result<File> {
        val invNo = order.orderNumber.ifBlank { "ORD-${order.id.takeLast(6).uppercase()}" }
        return exportInvoicePdf(context, invNo, buildBrandedOrderInvoiceLines(settings, order, items))
    }

    fun sharePdf(context: Context, file: File, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, subject))
    }

    fun sharePlainTextReceipt(context: Context, receiptText: String, subject: String = "Malik Zidii Receipt") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, receiptText)
        }
        context.startActivity(Intent.createChooser(intent, subject))
    }
}
