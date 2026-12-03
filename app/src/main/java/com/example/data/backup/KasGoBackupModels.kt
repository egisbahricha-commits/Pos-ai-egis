package com.example.data.backup

import com.example.data.entity.*
import com.example.data.pricing.ProfitLossPeriod
import com.example.data.pricing.ProfitLossSummary

data class KasGoTopProductMetric(
    val productName: String,
    val qtySold: Double,
    val revenue: Double,
    val estimatedCost: Double,
    val estimatedProfit: Double,
    val isDigital: Boolean
)

data class KasGoPaymentMethodMetric(
    val method: String,
    val transactionCount: Int,
    val totalAmount: Double
)

data class KasGoTableDiagnostic(
    val tableName: String,
    val mappedRole: String,
    val rowCount: Int,
    val columns: List<String>,
    val sampleRowPreview: String
)

data class KasGoAllTimeProfitLoss(
    val transactionCount: Int,
    val grossSales: Double,
    val totalDiscounts: Double,
    val netSales: Double,
    val cogs: Double,
    val storeAdminRevenue: Double,
    val providerAdminCost: Double,
    val grossProfit: Double,
    val agentCommissionIncome: Double,
    val otherIncomes: Double,
    val operatingExpenses: Double,
    val netProfit: Double,
    val marginPercent: Double,
    val physicalSales: Double,
    val digitalSales: Double,
    val physicalNetProfit: Double,
    val digitalNetProfit: Double
) {
    val isProfit: Boolean get() = netProfit >= 0.0
}

data class KasGoBackupInspection(
    val fileName: String,
    val detectedFormat: String,
    val appVersion: String,
    val storeName: String,
    val createdAtMillis: Long,
    val earliestRecordMillis: Long,
    val latestRecordMillis: Long,
    val referenceTimeMs: Long,
    val storeProfile: StoreProfileEntity?,
    val categories: List<CategoryEntity>,
    val products: List<ProductEntity>,
    val sales: List<SaleEntity>,
    val saleItems: List<SaleItemEntity>,
    val purchases: List<PurchaseEntity>,
    val purchaseItems: List<PurchaseItemEntity>,
    val expenses: List<ExpenseEntity>,
    val incomes: List<IncomeEntity>,
    val cashAccounts: List<CashAccountEntity>,
    val cashTransfers: List<CashTransferEntity>,
    val customers: List<CustomerEntity>,
    val suppliers: List<SupplierEntity>,
    val debtPayments: List<DebtPaymentEntity>,
    val rawTableCounts: Map<String, Int>,
    val tableDiagnostics: List<KasGoTableDiagnostic> = emptyList(),
    val saleDirectCosts: Map<Long, Double> = emptyMap(),
    val saleDirectProfits: Map<Long, Double> = emptyMap(),
    val allTimeProfitLoss: KasGoAllTimeProfitLoss,
    val topProducts: List<KasGoTopProductMetric>,
    val paymentBreakdown: List<KasGoPaymentMethodMetric>,
    val totalPurchaseSpend: Double,
    val totalCashBalance: Double,
    val totalReceivable: Double,
    val totalDebt: Double,
    val totalStockCostValue: Double,
    val totalStockRetailValue: Double,
    val totalRecords: Int
)

data class KasGoBackupUiState(
    val isReading: Boolean = false,
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val inspection: KasGoBackupInspection? = null,
    val selectedPeriod: ProfitLossPeriod = ProfitLossPeriod.BULANAN,
    val periodOffset: Int = 0,
    val periodProfitLoss: ProfitLossSummary? = null
)
