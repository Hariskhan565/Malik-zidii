package com.example.domain.usecases

import com.example.domain.models.AccountStatus
import com.example.domain.models.DashboardMetrics
import com.example.domain.models.DateRangeFilter
import com.example.domain.models.DiscountType
import com.example.domain.models.ExpenseRecord
import com.example.domain.models.OrderItemRecord
import com.example.domain.models.OrderRecord
import com.example.domain.models.OrderStatus
import com.example.domain.models.PaymentMethodSummary
import com.example.domain.models.PaymentRecord
import com.example.domain.models.Product
import com.example.domain.models.ProductPricing
import com.example.domain.models.SalesBucket
import com.example.domain.models.SellerPerformanceStat
import com.example.domain.models.SellerProfile
import com.example.domain.models.TopProductStat
import com.example.domain.models.UserRecord
import com.example.domain.models.UserRole
import com.example.domain.models.UserSession
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class PosCheckoutCalculation(
    val subtotalPaisa: Long,
    val taxPaisa: Long,
    val discountPaisa: Long,
    val totalPaisa: Long,
    val amountPaidPaisa: Long,
    val balanceDuePaisa: Long,
    val paymentStatus: String
)

object BusinessRules {
    private val HUNDRED = BigDecimal(100)

    fun computeDiscountPaisa(
        subtotalPlusTaxPaisa: Long,
        discountType: DiscountType,
        rawValue: BigDecimal
    ): Long {
        if (subtotalPlusTaxPaisa <= 0L || rawValue.compareTo(BigDecimal.ZERO) <= 0) return 0L
        return when (discountType) {
            DiscountType.NONE -> 0L
            DiscountType.FLAT -> rawValue
                .multiply(HUNDRED)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
                .coerceIn(0L, subtotalPlusTaxPaisa)
            DiscountType.PERCENT -> {
                val pct = rawValue.coerceIn(BigDecimal.ZERO, HUNDRED)
                BigDecimal(subtotalPlusTaxPaisa)
                    .multiply(pct)
                    .divide(HUNDRED, 0, RoundingMode.HALF_UP)
                    .longValueExact()
                    .coerceIn(0L, subtotalPlusTaxPaisa)
            }
        }
    }

    fun computeDiscountPaisa(
        subtotalPlusTaxPaisa: Long,
        discountType: DiscountType,
        rawValue: Double
    ): Long {
        if (!rawValue.isFinite() || rawValue <= 0.0) return 0L
        return computeDiscountPaisa(
            subtotalPlusTaxPaisa = subtotalPlusTaxPaisa,
            discountType = discountType,
            rawValue = BigDecimal.valueOf(rawValue)
        )
    }

    fun calculatePosCheckout(
        subtotalPaisa: Long,
        taxPaisa: Long,
        discountType: DiscountType,
        discountInput: BigDecimal,
        amountPaidInputPaisa: Long?,
        isWalkInCustomer: Boolean,
        requireCustomerOnCredit: Boolean = true
    ): Result<PosCheckoutCalculation> {
        val gross = (subtotalPaisa + taxPaisa).coerceAtLeast(0L)
        val discount = runCatching {
            computeDiscountPaisa(gross, discountType, discountInput)
        }.getOrElse {
            return Result.failure(IllegalArgumentException("Discount value is out of range."))
        }
        val total = (gross - discount).coerceAtLeast(0L)
        val paid = (amountPaidInputPaisa ?: total).coerceIn(0L, total)
        val balanceDue = (total - paid).coerceAtLeast(0L)

        if (balanceDue > 0L && isWalkInCustomer && requireCustomerOnCredit) {
            return Result.failure(
                IllegalArgumentException("Sales leaving a balance require selecting a customer.")
            )
        }

        val status = when {
            total == 0L || balanceDue == 0L -> "PAID"
            paid == 0L -> "UNPAID"
            else -> "PARTIAL"
        }

        return Result.success(
            PosCheckoutCalculation(
                subtotalPaisa = subtotalPaisa,
                taxPaisa = taxPaisa,
                discountPaisa = discount,
                totalPaisa = total,
                amountPaidPaisa = paid,
                balanceDuePaisa = balanceDue,
                paymentStatus = status
            )
        )
    }

    fun calculatePosCheckout(
        subtotalPaisa: Long,
        taxPaisa: Long,
        discountType: DiscountType,
        discountInput: Double,
        amountPaidInputPaisa: Long?,
        isWalkInCustomer: Boolean,
        requireCustomerOnCredit: Boolean = true
    ): Result<PosCheckoutCalculation> = calculatePosCheckout(
        subtotalPaisa = subtotalPaisa,
        taxPaisa = taxPaisa,
        discountType = discountType,
        discountInput = if (discountInput.isFinite()) BigDecimal.valueOf(discountInput) else BigDecimal.ZERO,
        amountPaidInputPaisa = amountPaidInputPaisa,
        isWalkInCustomer = isWalkInCustomer,
        requireCustomerOnCredit = requireCustomerOnCredit
    )

    fun validateStockDeduction(
        currentStock: Long,
        deductQty: Long,
        allowNegativeStock: Boolean
    ): Result<Long> {
        require(deductQty > 0L) { "Quantity must be positive." }
        val next = currentStock - deductQty
        return if (next < 0L && !allowNegativeStock) {
            Result.failure(
                IllegalStateException("Insufficient stock ($currentStock available). Enable negative stock in Settings to override.")
            )
        } else {
            Result.success(next)
        }
    }

    fun sellerPresenceLabel(
        userId: String,
        accountStatus: AccountStatus,
        sessions: List<UserSession>,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (accountStatus != AccountStatus.ACTIVE) return "Deactivated"
        val userSessions = sessions.filter { it.userId == userId }
        return if (userSessions.any { it.appearsOnline(nowMillis) }) {
            "Active recently"
        } else {
            "Offline"
        }
    }
}

object AnalyticsEngine {
    fun filterStartMillis(filter: DateRangeFilter, nowMillis: Long = System.currentTimeMillis()): Long {
        if (filter == DateRangeFilter.ALL) return 0L
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        when (filter) {
            DateRangeFilter.TODAY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
            }
            DateRangeFilter.WEEK -> cal.add(Calendar.DAY_OF_YEAR, -6)
            DateRangeFilter.MONTH -> cal.add(Calendar.DAY_OF_YEAR, -29)
            DateRangeFilter.YEAR -> cal.add(Calendar.DAY_OF_YEAR, -364)
            DateRangeFilter.ALL -> return 0L
        }
        return cal.timeInMillis
    }

    fun computeMetrics(
        filter: DateRangeFilter,
        orders: List<OrderRecord>,
        orderItems: List<OrderItemRecord>,
        products: List<Product>,
        pricingMap: Map<String, ProductPricing>,
        users: List<UserRecord>,
        sellers: List<SellerProfile>,
        payments: List<PaymentRecord>,
        expenses: List<ExpenseRecord>,
        sessions: List<UserSession>,
        nowMillis: Long = System.currentTimeMillis()
    ): DashboardMetrics {
        val startMillis = filterStartMillis(filter, nowMillis)
        val todayStart = filterStartMillis(DateRangeFilter.TODAY, nowMillis)

        val scopedOrders = orders.filter { (it.createdAt?.toDate()?.time ?: nowMillis) >= startMillis }
        val nonCancelledOrders = scopedOrders.filter {
            it.status != OrderStatus.CANCELLED.name && it.status != "RETURNED"
        }
        val returnedOrders = scopedOrders.filter { it.status == "RETURNED" }
        val scopedOrderIds = nonCancelledOrders.map { it.id }.toSet()

        val totalRevenue = nonCancelledOrders.sumOf { it.totalPaisa }
        val todayNonCancelled = orders.filter {
            val ts = it.createdAt?.toDate()?.time ?: 0L
            ts >= todayStart && it.status != OrderStatus.CANCELLED.name && it.status != "RETURNED"
        }
        val todaySales = todayNonCancelled.sumOf { it.totalPaisa }
        val todayOrders = orders.count { (it.createdAt?.toDate()?.time ?: 0L) >= todayStart }

        val pendingOrders = scopedOrders.count {
            it.status == OrderStatus.PENDING.name ||
                it.status == OrderStatus.CONFIRMED.name ||
                it.status == OrderStatus.PROCESSING.name
        }
        val completedOrders = scopedOrders.count { it.status == OrderStatus.COMPLETED.name }
        val pendingPaymentRecords = payments.filter { it.status.equals("PENDING", ignoreCase = true) }
        val pendingPaymentsCount = pendingPaymentRecords.size
        val pendingPaymentsPaisa = pendingPaymentRecords.sumOf { it.amountPaisa.coerceAtLeast(0L) }

        val scopedItems = orderItems.filter { it.orderId in scopedOrderIds }
        val costOfGoods = scopedItems.sumOf { item ->
            val snapshotCost = if (item.costPriceSnapshotPaisa > 0L) item.costPriceSnapshotPaisa
            else pricingMap[item.productId]?.costPricePaisa ?: 0L
            snapshotCost * item.quantity
        }
        val totalDiscounts = nonCancelledOrders.sumOf { it.discountPaisa }
        val totalReturns = returnedOrders.sumOf { it.totalPaisa }

        val scopedExpenses = expenses.filter { (it.createdAt?.toDate()?.time ?: nowMillis) >= startMillis }
        val totalExpenses = scopedExpenses.sumOf { it.amountPaisa }

        // nonCancelledOrders already excludes RETURNED/CANCELLED, so totalRevenue excludes returns;
        // do NOT double-subtract totalReturns from grossProfit (returns are surfaced separately).
        val grossProfit = totalRevenue - costOfGoods
        val netProfit = grossProfit - totalExpenses

        val totalOutstanding = scopedOrders
            .filter { it.status != OrderStatus.CANCELLED.name && it.status != "RETURNED" }
            .sumOf { it.balanceDuePaisa.coerceAtLeast(0L) }

        val inventoryValuation = products
            .filter { it.active }
            .sumOf { p ->
                val cost = pricingMap[p.id]?.costPricePaisa ?: p.sellingPricePaisa
                (cost * p.stockQuantity).coerceAtLeast(0L)
            }

        val sellerUsers = users.filter { it.parsedRole == UserRole.SELLER }
        val activeSellers = sellerUsers.count { it.parsedStatus == AccountStatus.ACTIVE }
        val inactiveSellers = sellerUsers.count { it.parsedStatus != AccountStatus.ACTIVE }

        val customerUsers = users.filter { it.parsedRole == UserRole.CUSTOMER }
        val newCustomers = customerUsers.count { (it.createdAt?.toDate()?.time ?: 0L) >= startMillis }
        val activeCustomers = customerUsers.count { cust ->
            cust.parsedStatus == AccountStatus.ACTIVE &&
                sessions.any { it.userId == cust.userId && it.appearsOnline(nowMillis) }
        }

        val dayFmt = SimpleDateFormat("dd MMM", Locale.US)
        val dailyMap = linkedMapOf<String, MutableList<OrderRecord>>()
        for (i in 6 downTo 0) {
            val c = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -i)
            }
            dailyMap[dayFmt.format(c.time)] = mutableListOf()
        }
        nonCancelledOrders.forEach { order ->
            val key = dayFmt.format(Date(order.createdAt?.toDate()?.time ?: nowMillis))
            if (dailyMap.containsKey(key)) dailyMap[key]?.add(order)
        }
        val dailyBuckets = dailyMap.map { (label, list) ->
            SalesBucket(label = label, revenuePaisa = list.sumOf { it.totalPaisa }, orderCount = list.size)
        }

        val monthFmt = SimpleDateFormat("MMM", Locale.US)
        val monthlyMap = linkedMapOf<String, MutableList<OrderRecord>>()
        for (i in 5 downTo 0) {
            val c = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.MONTH, -i)
            }
            monthlyMap[monthFmt.format(c.time)] = mutableListOf()
        }
        nonCancelledOrders.forEach { order ->
            val key = monthFmt.format(Date(order.createdAt?.toDate()?.time ?: nowMillis))
            if (monthlyMap.containsKey(key)) monthlyMap[key]?.add(order)
        }
        val monthlyBuckets = monthlyMap.map { (label, list) ->
            SalesBucket(label = label, revenuePaisa = list.sumOf { it.totalPaisa }, orderCount = list.size)
        }

        val weekBuckets = (3 downTo 0).map { weeksAgo ->
            val wEnd = nowMillis - weeksAgo * 7L * 86_400_000L
            val wStart = wEnd - 7L * 86_400_000L
            val list = nonCancelledOrders.filter {
                val ts = it.createdAt?.toDate()?.time ?: 0L
                ts in wStart..wEnd
            }
            SalesBucket(
                label = if (weeksAgo == 0) "This wk" else "-${weeksAgo}w",
                revenuePaisa = list.sumOf { it.totalPaisa },
                orderCount = list.size
            )
        }

        val topProducts = scopedItems
            .groupBy { it.productId }
            .map { (pid, list) ->
                val sample = list.first()
                TopProductStat(
                    productId = pid,
                    productName = sample.productName,
                    unitsSold = list.sumOf { it.quantity },
                    revenuePaisa = list.sumOf { it.lineTotalPaisa },
                    costPaisa = list.sumOf {
                        val c = if (it.costPriceSnapshotPaisa > 0L) it.costPriceSnapshotPaisa
                        else pricingMap[pid]?.costPricePaisa ?: 0L
                        c * it.quantity
                    }
                )
            }
            .sortedByDescending { it.revenuePaisa }
            .take(5)

        val userMap = users.associateBy { it.userId }
        val sellerMap = sellers.associateBy { it.userId }
        val topSellers = nonCancelledOrders
            .filter { it.sellerId.isNotBlank() }
            .groupBy { it.sellerId }
            .map { (sid, list) ->
                val u = userMap[sid]
                val s = sellerMap[sid]
                SellerPerformanceStat(
                    sellerId = sid,
                    sellerName = s?.displayName?.ifBlank { u?.name ?: "Seller" } ?: u?.name ?: "Seller",
                    orderCount = list.size,
                    revenuePaisa = list.sumOf { it.totalPaisa },
                    statusLabel = BusinessRules.sellerPresenceLabel(
                        sid,
                        u?.parsedStatus ?: AccountStatus.ACTIVE,
                        sessions,
                        nowMillis
                    )
                )
            }
            .sortedByDescending { it.revenuePaisa }
            .take(5)

        val scopedPayments = payments.filter { (it.createdAt?.toDate()?.time ?: nowMillis) >= startMillis }
        val paymentSummaries = scopedPayments
            .groupBy { it.method }
            .map { (method, list) ->
                PaymentMethodSummary(
                    method = method,
                    totalPaisa = list.sumOf { it.amountPaisa },
                    count = list.size
                )
            }
            .sortedByDescending { it.totalPaisa }

        return DashboardMetrics(
            totalRevenuePaisa = totalRevenue,
            todaySalesPaisa = todaySales,
            totalOrders = scopedOrders.size,
            todayOrders = todayOrders,
            pendingOrders = pendingOrders,
            completedOrders = completedOrders,
            pendingPaymentsCount = pendingPaymentsCount,
            pendingPaymentsPaisa = pendingPaymentsPaisa,
            totalProducts = products.size,
            activeProducts = products.count { it.active },
            lowStockProducts = products.count { it.active && it.needsRestock },
            totalSellers = maxOf(sellerUsers.size, sellers.size),
            activeSellers = activeSellers,
            inactiveSellers = inactiveSellers,
            totalCustomers = customerUsers.size,
            newCustomers = newCustomers,
            activeCustomers = activeCustomers,
            totalExpensesPaisa = totalExpenses,
            totalDiscountsPaisa = totalDiscounts,
            totalReturnsPaisa = totalReturns,
            totalOutstandingPaisa = totalOutstanding,
            grossProfitPaisa = grossProfit,
            netProfitPaisa = netProfit,
            inventoryValuationPaisa = inventoryValuation,
            dailyBuckets = dailyBuckets,
            weeklyBuckets = weekBuckets,
            monthlyBuckets = monthlyBuckets,
            topProducts = topProducts,
            topSellers = topSellers,
            paymentSummaries = paymentSummaries
        )
    }
}
