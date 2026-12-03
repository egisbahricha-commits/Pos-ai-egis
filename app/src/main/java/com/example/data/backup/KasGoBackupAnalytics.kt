package com.example.data.backup

import androidx.room.withTransaction
import com.example.data.database.GeraiUnaDatabase
import com.example.data.entity.*
import com.example.data.pricing.ProfitLossCalculator
import com.example.data.pricing.ProfitLossPeriod
import com.example.data.pricing.ProfitLossSummary
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object KasGoBackupAnalytics {

    private val idLocale = Locale("id", "ID")

    fun buildInspection(
        fileName: String,
        detectedFormat: String,
        appVersion: String,
        storeNameHint: String,
        createdAtMillis: Long,
        storeProfile: StoreProfileEntity?,
        categories: List<CategoryEntity>,
        products: List<ProductEntity>,
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        purchases: List<PurchaseEntity>,
        purchaseItems: List<PurchaseItemEntity>,
        expenses: List<ExpenseEntity>,
        incomes: List<IncomeEntity>,
        cashAccounts: List<CashAccountEntity>,
        cashTransfers: List<CashTransferEntity>,
        customers: List<CustomerEntity>,
        suppliers: List<SupplierEntity>,
        debtPayments: List<DebtPaymentEntity>,
        rawTableCounts: Map<String, Int>,
        tableDiagnostics: List<KasGoTableDiagnostic> = emptyList(),
        saleDirectCosts: Map<Long, Double> = emptyMap(),
        saleDirectProfits: Map<Long, Double> = emptyMap()
    ): KasGoBackupInspection {
        val allDates = buildList {
            sales.forEach { if (it.date > 0L) add(it.date) }
            purchases.forEach { if (it.date > 0L) add(it.date) }
            expenses.forEach { if (it.date > 0L) add(it.date) }
            incomes.forEach { if (it.date > 0L) add(it.date) }
            debtPayments.forEach { if (it.date > 0L) add(it.date) }
        }
        val earliest = allDates.minOrNull() ?: 0L
        val latest = allDates.maxOrNull() ?: 0L
        val referenceTime = when {
            latest > 0L -> latest
            createdAtMillis > 0L -> createdAtMillis
            else -> System.currentTimeMillis()
        }

        val resolvedStoreName = storeProfile?.name?.takeIf { it.isNotBlank() }
            ?: storeNameHint.takeIf { it.isNotBlank() }
            ?: "Toko KasGo"

        val allTimePl = computeAllTimeProfitLoss(
            sales = sales,
            saleItems = saleItems,
            products = products,
            expenses = expenses,
            incomes = incomes,
            saleDirectCosts = saleDirectCosts,
            saleDirectProfits = saleDirectProfits
        )
        val topProducts = computeTopProducts(sales, saleItems, products)
        val paymentBreakdown = computePaymentBreakdown(sales)

        val totalPurchaseSpend = purchases
            .filter { !it.status.equals("DIBATALKAN", true) && !it.status.equals("CANCELLED", true) }
            .sumOf { it.finalAmount }
        val totalCashBalance = cashAccounts.filter { it.isActive }.sumOf { it.balance }
        val totalReceivable = customers.sumOf { it.totalReceivable }
        val totalDebt = suppliers.sumOf { it.totalDebt }
        val activePhysical = products.filter {
            it.isActive && !it.hasNoStock && !it.isUnlimitedStock && it.productType != "DIGITAL" && it.productType != "TRANSFER" && it.stock > 0.0
        }
        val totalStockCost = activePhysical.sumOf { it.stock * it.purchasePrice }
        val totalStockRetail = activePhysical.sumOf { it.stock * it.sellingPrice }
        val totalRecords = rawTableCounts.values.sum().coerceAtLeast(
            products.size + categories.size + sales.size + saleItems.size +
                purchases.size + purchaseItems.size + expenses.size + incomes.size +
                cashAccounts.size + customers.size + suppliers.size
        )

        return KasGoBackupInspection(
            fileName = fileName,
            detectedFormat = detectedFormat,
            appVersion = appVersion.ifBlank { "-" },
            storeName = resolvedStoreName,
            createdAtMillis = createdAtMillis,
            earliestRecordMillis = earliest,
            latestRecordMillis = latest,
            referenceTimeMs = referenceTime,
            storeProfile = storeProfile,
            categories = categories,
            products = products,
            sales = sales.sortedByDescending { it.date },
            saleItems = saleItems,
            purchases = purchases.sortedByDescending { it.date },
            purchaseItems = purchaseItems,
            expenses = expenses.sortedByDescending { it.date },
            incomes = incomes.sortedByDescending { it.date },
            cashAccounts = cashAccounts,
            cashTransfers = cashTransfers.sortedByDescending { it.date },
            customers = customers,
            suppliers = suppliers,
            debtPayments = debtPayments.sortedByDescending { it.date },
            rawTableCounts = rawTableCounts,
            tableDiagnostics = tableDiagnostics,
            saleDirectCosts = saleDirectCosts,
            saleDirectProfits = saleDirectProfits,
            allTimeProfitLoss = allTimePl,
            topProducts = topProducts,
            paymentBreakdown = paymentBreakdown,
            totalPurchaseSpend = totalPurchaseSpend,
            totalCashBalance = totalCashBalance,
            totalReceivable = totalReceivable,
            totalDebt = totalDebt,
            totalStockCostValue = totalStockCost,
            totalStockRetailValue = totalStockRetail,
            totalRecords = totalRecords
        )
    }

    fun calculatePeriodProfitLoss(
        inspection: KasGoBackupInspection,
        period: ProfitLossPeriod,
        offset: Int = 0
    ): ProfitLossSummary = ProfitLossCalculator.calculate(
        period = period,
        offset = offset,
        sales = inspection.sales,
        saleItems = inspection.saleItems,
        expenses = inspection.expenses,
        incomes = inspection.incomes,
        products = inspection.products,
        referenceTimeMs = inspection.referenceTimeMs
    )

    fun computeAllTimeProfitLoss(
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        products: List<ProductEntity>,
        expenses: List<ExpenseEntity>,
        incomes: List<IncomeEntity>,
        saleDirectCosts: Map<Long, Double> = emptyMap(),
        saleDirectProfits: Map<Long, Double> = emptyMap()
    ): KasGoAllTimeProfitLoss {
        val activeSales = sales.filter { isCompletedSale(it.status) }
        val itemsBySaleId = saleItems.groupBy { it.saleId }
        val productsById = products.associateBy { it.id }

        var grossSales = 0.0
        var totalDiscounts = 0.0
        var netSales = 0.0
        var totalCogs = 0.0
        var storeAdminRevenue = 0.0
        var providerAdminCost = 0.0
        var agentCommissionIncome = 0.0
        var physicalSales = 0.0
        var digitalSales = 0.0
        var physicalGrossProfit = 0.0
        var digitalGrossProfit = 0.0

        activeSales.forEach { sale ->
            val items = itemsBySaleId[sale.id].orEmpty()
            grossSales += sale.subtotal + sale.storeAdminFee + sale.tax + sale.shippingCost + sale.additionalFee
            totalDiscounts += sale.discount + sale.promoDiscount
            netSales += sale.finalAmount
            storeAdminRevenue += sale.storeAdminFee
            providerAdminCost += sale.providerAdminFee
            agentCommissionIncome += sale.agentCommission

            if (items.isNotEmpty()) {
                val saleDiscounts = sale.discount + sale.promoDiscount
                var saleDigitalFlag = false
                items.forEach { item ->
                    val product = productsById[item.productId]
                    val isTransferItem = item.storeAdminFee > 0.0 ||
                        (item.serviceNominal != null && item.serviceNominal > 0.0) ||
                        product?.productType == "TRANSFER" ||
                        (product?.productType == "DIGITAL" && (product.isFlexiblePrice || product.adminTierGroupId != null || (product.sellingPrice <= 0.0 && product.purchasePrice <= 0.0)))
                    val isDigitalItem = isTransferItem || product?.productType == "DIGITAL"
                    val itemCost = resolveItemCost(item, product, isTransferItem)
                    totalCogs += itemCost

                    if (isDigitalItem) {
                        saleDigitalFlag = true
                        val itemRevenue = item.subtotal + item.storeAdminFee
                        digitalSales += itemRevenue
                        val itemProvCost = item.providerAdminFee.coerceAtLeast(0.0)
                        val itemAgentComm = item.agentCommission.coerceAtLeast(0.0)
                        digitalGrossProfit += (itemRevenue - itemCost - itemProvCost + itemAgentComm)
                    } else {
                        physicalSales += item.subtotal
                        physicalGrossProfit += (item.subtotal - itemCost)
                    }
                }
                val itemsAdminSum = items.sumOf { it.storeAdminFee }
                val itemsProvSum = items.sumOf { it.providerAdminFee }
                val itemsAgentSum = items.sumOf { it.agentCommission }
                if (saleDigitalFlag) {
                    digitalSales += (sale.storeAdminFee - itemsAdminSum).coerceAtLeast(0.0)
                    digitalGrossProfit += (sale.storeAdminFee - itemsAdminSum) -
                        (sale.providerAdminFee - itemsProvSum) +
                        (sale.agentCommission - itemsAgentSum)
                }
                if (saleDiscounts > 0.0) {
                    val hasPhysicalItems = items.any { item ->
                        val p = productsById[item.productId]
                        !(item.storeAdminFee > 0.0 || (item.serviceNominal != null && item.serviceNominal > 0.0) || p?.productType == "DIGITAL" || p?.productType == "TRANSFER")
                    }
                    when {
                        hasPhysicalItems && !saleDigitalFlag -> physicalGrossProfit -= saleDiscounts
                        !hasPhysicalItems && saleDigitalFlag -> digitalGrossProfit -= saleDiscounts
                        hasPhysicalItems && saleDigitalFlag -> {
                            val totalGross = (physicalGrossProfit.coerceAtLeast(0.0) + digitalGrossProfit.coerceAtLeast(0.0)).coerceAtLeast(1.0)
                            val physShare = physicalGrossProfit.coerceAtLeast(0.0) / totalGross
                            physicalGrossProfit -= saleDiscounts * physShare
                            digitalGrossProfit -= saleDiscounts * (1.0 - physShare)
                        }
                        else -> physicalGrossProfit -= saleDiscounts
                    }
                }
            } else {
                val directCost = saleDirectCosts[sale.id]
                val directProfit = saleDirectProfits[sale.id]
                val estCost = when {
                    directCost != null && directCost >= 0.0 -> directCost
                    directProfit != null -> (sale.finalAmount - sale.providerAdminFee - directProfit).coerceAtLeast(0.0)
                    else -> sale.subtotal * 0.72
                }
                totalCogs += estCost
                if (sale.storeAdminFee > 0.0 || sale.providerAdminFee > 0.0 || sale.agentCommission > 0.0) {
                    digitalSales += sale.finalAmount
                    digitalGrossProfit += directProfit ?: (sale.storeAdminFee + sale.agentCommission - sale.providerAdminFee)
                } else {
                    physicalSales += sale.finalAmount
                    physicalGrossProfit += directProfit ?: (sale.finalAmount - estCost)
                }
            }
        }

        val grossProfit = netSales - totalCogs - providerAdminCost
        val otherIncomes = incomes.sumOf { it.amount }
        val operatingExpenses = expenses.sumOf { it.amount }
        val netProfit = grossProfit + agentCommissionIncome + otherIncomes - operatingExpenses
        val marginPercent = if (netSales > 0.0) (netProfit / netSales) * 100.0 else 0.0

        return KasGoAllTimeProfitLoss(
            transactionCount = activeSales.size,
            grossSales = grossSales,
            totalDiscounts = totalDiscounts,
            netSales = netSales,
            cogs = totalCogs,
            storeAdminRevenue = storeAdminRevenue,
            providerAdminCost = providerAdminCost,
            grossProfit = grossProfit,
            agentCommissionIncome = agentCommissionIncome,
            otherIncomes = otherIncomes,
            operatingExpenses = operatingExpenses,
            netProfit = netProfit,
            marginPercent = marginPercent,
            physicalSales = physicalSales,
            digitalSales = digitalSales,
            physicalNetProfit = physicalGrossProfit,
            digitalNetProfit = digitalGrossProfit
        )
    }

    private fun resolveItemCost(
        item: SaleItemEntity,
        product: ProductEntity?,
        isDigitalItem: Boolean
    ): Double = when {
        item.purchasePriceSnapshot > 0.0 -> item.purchasePriceSnapshot * item.quantity
        item.serviceNominal != null && item.serviceNominal > 0.0 -> item.serviceNominal
        product != null && product.purchasePrice > 0.0 -> product.purchasePrice * item.quantity
        isDigitalItem -> item.subtotal
        else -> item.subtotal * 0.72
    }

    private fun isCompletedSale(status: String): Boolean {
        val up = status.trim().uppercase(Locale.US)
        return up == "COMPLETED" || up == "SELESAI" || up == "LUNAS" || up == "SUCCESS" || up == "PAID" || up == "DONE" || up.isBlank()
    }

    private fun computeTopProducts(
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        products: List<ProductEntity>
    ): List<KasGoTopProductMetric> {
        val completedSaleIds = sales.filter { isCompletedSale(it.status) }.map { it.id }.toSet()
        val productsById = products.associateBy { it.id }

        data class Acc(var qty: Double = 0.0, var rev: Double = 0.0, var cost: Double = 0.0, var digital: Boolean = false)
        val map = linkedMapOf<String, Acc>()

        saleItems.forEach { item ->
            if (completedSaleIds.isNotEmpty() && !completedSaleIds.contains(item.saleId)) return@forEach
            val product = productsById[item.productId]
            val key = item.productName.ifBlank { product?.name ?: "Produk #${item.productId}" }
            val isTransfer = item.storeAdminFee > 0.0 ||
                (item.serviceNominal != null && item.serviceNominal > 0.0) ||
                product?.productType == "TRANSFER"
            val isDigital = isTransfer || product?.productType == "DIGITAL"
            val cost = resolveItemCost(item, product, isTransfer)
            val acc = map.getOrPut(key) { Acc() }
            acc.qty += item.quantity
            acc.rev += item.subtotal + item.storeAdminFee
            acc.cost += cost + item.providerAdminFee - item.agentCommission
            acc.digital = acc.digital || isDigital
        }

        return map.entries
            .map { (name, acc) ->
                KasGoTopProductMetric(
                    productName = name,
                    qtySold = acc.qty,
                    revenue = acc.rev,
                    estimatedCost = acc.cost,
                    estimatedProfit = acc.rev - acc.cost,
                    isDigital = acc.digital
                )
            }
            .sortedByDescending { it.revenue }
            .take(15)
    }

    private fun computePaymentBreakdown(sales: List<SaleEntity>): List<KasGoPaymentMethodMetric> {
        return sales.filter { isCompletedSale(it.status) }
            .groupBy { it.paymentMethod.ifBlank { "TUNAI" }.uppercase(Locale.US) }
            .map { (method, list) ->
                KasGoPaymentMethodMetric(
                    method = method,
                    transactionCount = list.size,
                    totalAmount = list.sumOf { it.finalAmount }
                )
            }
            .sortedByDescending { it.totalAmount }
    }

    fun buildShareReportText(
        inspection: KasGoBackupInspection,
        periodSummary: ProfitLossSummary? = null
    ): String {
        val fmtRp = { v: Double ->
            val nf = NumberFormat.getNumberInstance(idLocale).apply { maximumFractionDigits = 0 }
            val prefix = if (v < -0.5) "-Rp " else "Rp "
            prefix + nf.format(abs(v))
        }
        val dateFmt = SimpleDateFormat("dd MMM yyyy", idLocale)
        val rangeStr = if (inspection.earliestRecordMillis > 0L && inspection.latestRecordMillis > 0L) {
            "${dateFmt.format(Date(inspection.earliestRecordMillis))} – ${dateFmt.format(Date(inspection.latestRecordMillis))}"
        } else "-"

        val all = inspection.allTimeProfitLoss
        return buildString {
            append("📊 *ANALISIS BACKUP KASGO (SUPER ADMIN)*\n")
            append("Toko: ${inspection.storeName}\n")
            append("File: ${inspection.fileName} (${inspection.detectedFormat})\n")
            append("Rentang Data: $rangeStr\n")
            append("Total Rekaman: ${inspection.totalRecords} data\n")
            append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n")
            append("*LABA RUGI KESELURUHAN:*\n")
            append("• Transaksi Selesai: ${all.transactionCount} nota\n")
            append("• Penjualan Kotor: ${fmtRp(all.grossSales)}\n")
            if (all.totalDiscounts > 0.0) {
                append("• Diskon & Promo: -${fmtRp(all.totalDiscounts)}\n")
            }
            append("• Penjualan Bersih: ${fmtRp(all.netSales)}\n")
            append("• HPP / Modal Terjual: -${fmtRp(all.cogs)}\n")
            if (all.providerAdminCost > 0.0) {
                append("• Biaya Admin Provider: -${fmtRp(all.providerAdminCost)}\n")
            }
            append("• Laba Kotor: ${fmtRp(all.grossProfit)}\n")
            if (all.storeAdminRevenue > 0.0 || all.agentCommissionIncome > 0.0) {
                append("• Pendapatan Admin & Komisi: +${fmtRp(all.storeAdminRevenue + all.agentCommissionIncome)}\n")
            }
            if (all.otherIncomes > 0.0) {
                append("• Pemasukan Lain: +${fmtRp(all.otherIncomes)}\n")
            }
            append("• Pengeluaran Operasional: -${fmtRp(all.operatingExpenses)}\n")
            append("• *LABA BERSIH: ${fmtRp(all.netProfit)}* (${String.format(idLocale, "%.1f", all.marginPercent)}%)\n")
            append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n")
            append("*RINGKASAN ASET & KAS:*\n")
            append("• Produk: ${inspection.products.size} SKU (Modal: ${fmtRp(inspection.totalStockCostValue)})\n")
            append("• Pembelian/Kulakan: ${inspection.purchases.size} nota (${fmtRp(inspection.totalPurchaseSpend)})\n")
            append("• Saldo Multi-Kas: ${fmtRp(inspection.totalCashBalance)}\n")
            append("• Piutang Pelanggan: ${fmtRp(inspection.totalReceivable)}\n")
            append("• Utang Pemasok: ${fmtRp(inspection.totalDebt)}\n")
            if (periodSummary != null) {
                append("━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n")
                append("*PERIODE TERPILIH (${periodSummary.window.period.label}: ${periodSummary.window.title}):*\n")
                append("• Omzet Bersih: ${fmtRp(periodSummary.netSales)}\n")
                append("• Laba Bersih: ${fmtRp(periodSummary.netProfit)}\n")
            }
            append("KASLITE POS — Audit Backup KasGo")
        }
    }

    suspend fun importInspectionToLocalDatabase(
        db: GeraiUnaDatabase,
        inspection: KasGoBackupInspection,
        replaceExisting: Boolean
    ): Int {
        var insertedCount = 0
        db.withTransaction {
            val productDao = db.productDao()
            val saleDao = db.saleDao()
            val purchaseDao = db.purchaseDao()
            val financeDao = db.financeDao()
            val contactDao = db.contactDao()
            val cashDao = db.cashAccountDao()
            val extDao = db.extendedPosDao()

            if (replaceExisting) {
                val sqliteDb = db.openHelper.writableDatabase
                listOf(
                    "sale_items", "sales", "purchase_items", "purchases",
                    "expenses", "incomes", "debt_payments",
                    "cash_transfers", "cash_accounts", "customers", "suppliers",
                    "categories", "products"
                ).forEach { table ->
                    runCatching { sqliteDb.execSQL("DELETE FROM $table") }
                }
            }

            // Categories
            val existingCats = productDao.getAllCategoriesList().map { it.name.lowercase(Locale.US) }.toMutableSet()
            inspection.categories.forEach { cat ->
                val key = cat.name.trim().lowercase(Locale.US)
                if (key.isNotBlank() && existingCats.add(key)) {
                    productDao.insertCategory(cat.copy(id = 0))
                    insertedCount++
                }
            }

            // Products (map old productId -> new productId)
            val existingProducts = productDao.getAllProductsList()
            val byBarcode = existingProducts.filter { it.barcode.isNotBlank() }
                .associateBy { it.barcode.trim().lowercase(Locale.US) }.toMutableMap()
            val byName = existingProducts.associateBy { it.name.trim().lowercase(Locale.US) }.toMutableMap()
            val productIdMap = mutableMapOf<Long, Long>()

            inspection.products.forEach { p ->
                val bKey = p.barcode.trim().lowercase(Locale.US)
                val nKey = p.name.trim().lowercase(Locale.US)
                val matched = (if (bKey.isNotBlank()) byBarcode[bKey] else null) ?: byName[nKey]
                if (matched != null && !replaceExisting) {
                    productIdMap[p.id] = matched.id
                } else {
                    val newId = productDao.insertProduct(p.copy(id = 0))
                    productIdMap[p.id] = newId
                    val saved = p.copy(id = newId)
                    if (bKey.isNotBlank()) byBarcode[bKey] = saved
                    byName[nKey] = saved
                    insertedCount++
                }
            }

            // Customers & Suppliers
            val existingCustNames = contactDao.getAllCustomers().let { emptySet<String>() }.toMutableSet()
            val customerIdMap = mutableMapOf<Long, Long>()
            inspection.customers.forEach { c ->
                val newId = contactDao.insertCustomer(c.copy(id = 0))
                customerIdMap[c.id] = newId
                existingCustNames.add(c.name.lowercase(Locale.US))
                insertedCount++
            }
            val supplierIdMap = mutableMapOf<Long, Long>()
            inspection.suppliers.forEach { s ->
                val newId = contactDao.insertSupplier(s.copy(id = 0))
                supplierIdMap[s.id] = newId
                insertedCount++
            }

            // Cash Accounts
            val cashIdMap = mutableMapOf<Long, Long>()
            inspection.cashAccounts.forEach { ca ->
                val newId = cashDao.insertCashAccount(ca.copy(id = 0))
                cashIdMap[ca.id] = newId
                insertedCount++
            }

            // Sales + SaleItems
            val itemsBySaleId = inspection.saleItems.groupBy { it.saleId }
            inspection.sales.forEach { sale ->
                val remappedSale = sale.copy(
                    id = 0,
                    customerId = sale.customerId?.let { customerIdMap[it] },
                    cashAccountId = sale.cashAccountId?.let { cashIdMap[it] }
                )
                val newSaleId = saleDao.insertSale(remappedSale)
                insertedCount++
                val items = itemsBySaleId[sale.id].orEmpty().map { item ->
                    item.copy(
                        id = 0,
                        saleId = newSaleId,
                        productId = productIdMap[item.productId] ?: 0L
                    )
                }
                if (items.isNotEmpty()) {
                    saleDao.insertSaleItems(items)
                    insertedCount += items.size
                }
            }

            // Purchases + PurchaseItems
            val purchaseItemsByPurchaseId = inspection.purchaseItems.groupBy { it.purchaseId }
            inspection.purchases.forEach { purchase ->
                val remapped = purchase.copy(
                    id = 0,
                    supplierId = purchase.supplierId?.let { supplierIdMap[it] }
                )
                val newPurchaseId = purchaseDao.insertPurchase(remapped)
                insertedCount++
                val items = purchaseItemsByPurchaseId[purchase.id].orEmpty().map { item ->
                    item.copy(
                        id = 0,
                        purchaseId = newPurchaseId,
                        productId = productIdMap[item.productId] ?: 0L
                    )
                }
                if (items.isNotEmpty()) {
                    purchaseDao.insertPurchaseItems(items)
                    insertedCount += items.size
                }
            }

            // Expenses, Incomes, DebtPayments, CashTransfers
            inspection.expenses.forEach { e ->
                financeDao.insertExpense(e.copy(id = 0))
                insertedCount++
            }
            inspection.incomes.forEach { inc ->
                financeDao.insertIncome(inc.copy(id = 0))
                insertedCount++
            }
            inspection.debtPayments.forEach { dp ->
                financeDao.insertDebtPayment(dp.copy(id = 0))
                insertedCount++
            }
            inspection.cashTransfers.forEach { tr ->
                cashDao.insertTransfer(
                    tr.copy(
                        id = 0,
                        fromAccountId = cashIdMap[tr.fromAccountId] ?: tr.fromAccountId,
                        toAccountId = cashIdMap[tr.toAccountId] ?: tr.toAccountId
                    )
                )
                insertedCount++
            }
        }
        return insertedCount
    }
}
