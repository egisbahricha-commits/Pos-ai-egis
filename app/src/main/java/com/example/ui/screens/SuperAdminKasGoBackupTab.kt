package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.backup.KasGoBackupAnalytics
import com.example.data.backup.KasGoBackupInspection
import com.example.data.entity.SaleItemEntity
import com.example.ui.components.BadgeType
import com.example.ui.components.DesignFilterChip
import com.example.ui.components.DesignSegmentedTabs
import com.example.ui.components.DesignStatusBadge
import com.example.ui.components.formatRupiah
import com.example.ui.theme.*
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.SUPER_ADMIN_EMAIL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuperAdminKasGoBackupTab(
    viewModel: PosViewModel,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val isSuperAdmin by viewModel.isSuperAdmin.collectAsStateWithLifecycle()
    val uiState by viewModel.kasGoBackupState.collectAsStateWithLifecycle()

    if (!isSuperAdmin) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Akses ditolak. Fitur pembaca backup KasGo khusus Super Admin ($SUPER_ADMIN_EMAIL).",
                color = Rose500,
                fontWeight = FontWeight.Bold
            )
        }
        return
    }

    var activeSubTab by remember { mutableStateOf("PNL") } // PNL, TX, PRODUCTS, TABLES
    var txCategory by remember { mutableStateOf("SALES") } // SALES, PURCHASES, EXPENSES, INCOMES
    var searchQuery by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }

    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")) }
    val dateOnlyFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            searchQuery = ""
            viewModel.inspectKasGoBackupUri(uri)
        }
    }

    val inspection = uiState.inspection

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BgCanvas)
            .testTag("super_admin_kasgo_backup_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Super-Admin-Only Header Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, BorderDefault),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Sapphire50,
                            border = BorderStroke(1.dp, Sapphire200)
                        ) {
                            Icon(
                                Icons.Default.Security,
                                contentDescription = null,
                                tint = AccentBlue,
                                modifier = Modifier.padding(10.dp).size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Pembaca Backup KasGo",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Slate900
                                    )
                                )
                                DesignStatusBadge("SUPER ADMIN ONLY", BadgeType.INFO)
                            }
                            Text(
                                text = "Baca & audit semua isi file backup KasGo (.zip, .kasgo, .kaslite, .json, .db, .sqlite) termasuk Laba Rugi lengkap, penjualan, pembelian, kas, produk, dan tabel mentah.",
                                style = MaterialTheme.typography.bodySmall.copy(color = Slate600, fontSize = 11.sp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            enabled = !uiState.isReading && !uiState.isImporting,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kasgo_pick_backup_btn")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (inspection == null) "Pilih File Backup KasGo" else "Ganti File Backup",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        if (inspection != null) {
                            IconButton(
                                onClick = {
                                    viewModel.clearKasGoBackupInspection()
                                    searchQuery = ""
                                }
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Tutup Hasil Backup", tint = Slate600)
                            }
                        }
                    }
                }
            }
        }

        if (uiState.isReading || uiState.isImporting) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = if (uiState.isImporting) "Mengimpor data backup KasGo ke database KASLITE..."
                            else "Membongkar & menganalisa isi file backup KasGo...",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = Slate800)
                        )
                    }
                }
            }
        }

        if (!uiState.errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Rose100,
                    border = BorderStroke(1.dp, Rose500.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.errorMessage ?: "",
                        color = Rose500,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (!uiState.statusMessage.isNullOrBlank() && inspection == null) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Emerald50,
                    border = BorderStroke(1.dp, Emerald200),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.statusMessage ?: "",
                        color = Emerald800,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (inspection != null) {
            // File Summary & Quick Actions
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = inspection.storeName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, color = Slate900),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${inspection.fileName} • ${inspection.detectedFormat}",
                                    style = MaterialTheme.typography.bodySmall.copy(color = Slate500, fontSize = 11.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            DesignStatusBadge("${inspection.totalRecords} data", BadgeType.SUCCESS)
                        }

                        val rangeText = if (inspection.earliestRecordMillis > 0L && inspection.latestRecordMillis > 0L) {
                            "${dateOnlyFmt.format(Date(inspection.earliestRecordMillis))} – ${dateOnlyFmt.format(Date(inspection.latestRecordMillis))}"
                        } else "Tanggal transaksi tidak tersedia"
                        Text(
                            text = "Rentang Data: $rangeText",
                            style = MaterialTheme.typography.labelSmall.copy(color = Slate600)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            KasGoMiniPill("Produk", "${inspection.products.size}", AccentBlue, Modifier.weight(1f))
                            KasGoMiniPill("Jual", "${inspection.sales.size}", Emerald700, Modifier.weight(1f))
                            KasGoMiniPill("Beli", "${inspection.purchases.size}", Sapphire800, Modifier.weight(1f))
                            KasGoMiniPill("Kas", "${inspection.cashAccounts.size}", Amber500, Modifier.weight(1f))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val report = KasGoBackupAnalytics.buildShareReportText(
                                        inspection = inspection,
                                        periodSummary = uiState.periodProfitLoss
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Audit Backup KasGo - ${inspection.storeName}")
                                        putExtra(Intent.EXTRA_TEXT, report)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Bagikan Laporan Backup KasGo"))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bagikan Laporan", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { showImportDialog = true },
                                enabled = !uiState.isImporting,
                                colors = ButtonDefaults.buttonColors(containerColor = Emerald700, contentColor = Color.White),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Impor ke HP Ini", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Sub-Navigation Tabs
            item {
                DesignSegmentedTabs(
                    options = listOf(
                        "PNL" to "Laba Rugi",
                        "TX" to "Transaksi",
                        "PRODUCTS" to "Produk",
                        "TABLES" to "Kas & Tabel"
                    ),
                    selectedKey = activeSubTab,
                    onSelect = {
                        activeSubTab = it
                        searchQuery = ""
                    }
                )
            }

            when (activeSubTab) {
                "PNL" -> {
                    if (inspection.sales.isNotEmpty() && inspection.allTimeProfitLoss.netSales <= 0.0) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AmberWarningBg,
                                border = BorderStroke(1.dp, AmberWarningBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Ditemukan ${inspection.sales.size} transaksi, tetapi nilai nominal/omzet terbaca Rp 0",
                                        fontWeight = FontWeight.Bold,
                                        color = Slate900,
                                        fontSize = 12.sp
                                    )
                                    val firstSaleDiag = inspection.tableDiagnostics.firstOrNull {
                                        it.mappedRole.contains("Penjualan", true)
                                    }
                                    if (firstSaleDiag != null) {
                                        Text(
                                            text = "Tabel '${firstSaleDiag.tableName}' kolom: ${firstSaleDiag.columns.joinToString(", ")}",
                                            color = Slate700,
                                            fontSize = 11.sp
                                        )
                                    }
                                    TextButton(onClick = { activeSubTab = "TABLES" }) {
                                        Text("Lihat Struktur & Contoh Baris Tabel", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    item {
                        KasGoAllTimeProfitLossCard(inspection = inspection)
                    }
                    item {
                        KasGoAssetAndBalanceCard(inspection = inspection)
                    }
                    if (inspection.paymentBreakdown.isNotEmpty()) {
                        item {
                            KasGoPaymentBreakdownCard(inspection = inspection)
                        }
                    }
                    if (inspection.topProducts.isNotEmpty()) {
                        item {
                            KasGoTopProductsCard(inspection = inspection)
                        }
                    }
                    uiState.periodProfitLoss?.let { summary ->
                        item {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                border = BorderStroke(1.dp, BorderDefault),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.Assessment, contentDescription = null, tint = ModuleLaporan)
                                        Text(
                                            text = "Analisa Laba Rugi Per Periode (Dari Data Backup)",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Slate900)
                                        )
                                    }
                                    ProfitLossDetailContent(
                                        summary = summary,
                                        selectedPeriod = uiState.selectedPeriod,
                                        periodOffset = uiState.periodOffset,
                                        onSelectPeriod = { viewModel.setKasGoProfitLossPeriod(it) },
                                        onChangeOffset = { viewModel.shiftKasGoProfitLossOffset(it) }
                                    )
                                }
                            }
                        }
                    }
                }

                "TX" -> {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                DesignFilterChip(
                                    label = "Penjualan (${inspection.sales.size})",
                                    selected = txCategory == "SALES",
                                    onClick = { txCategory = "SALES" }
                                )
                            }
                            item {
                                DesignFilterChip(
                                    label = "Pembelian (${inspection.purchases.size})",
                                    selected = txCategory == "PURCHASES",
                                    onClick = { txCategory = "PURCHASES" }
                                )
                            }
                            item {
                                DesignFilterChip(
                                    label = "Pengeluaran (${inspection.expenses.size})",
                                    selected = txCategory == "EXPENSES",
                                    onClick = { txCategory = "EXPENSES" }
                                )
                            }
                            item {
                                DesignFilterChip(
                                    label = "Pemasukan (${inspection.incomes.size})",
                                    selected = txCategory == "INCOMES",
                                    onClick = { txCategory = "INCOMES" }
                                )
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Cari no nota, pelanggan, pemasok, keterangan...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Slate500) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val q = searchQuery.trim()
                    when (txCategory) {
                        "SALES" -> {
                            val itemsBySaleId = inspection.saleItems.groupBy { it.saleId }
                            val filtered = inspection.sales.filter {
                                q.isEmpty() ||
                                    it.invoiceNumber.contains(q, true) ||
                                    it.customerName.contains(q, true) ||
                                    it.paymentMethod.contains(q, true) ||
                                    it.cashierName.contains(q, true)
                            }.take(150)

                            if (filtered.isEmpty()) {
                                item { KasGoEmptyState("Tidak ada data penjualan pada backup ini.") }
                            } else {
                                items(filtered, key = { "kg_sale_${it.id}_${it.invoiceNumber}" }) { sale ->
                                    val lines = itemsBySaleId[sale.id].orEmpty()
                                    KasGoSaleCard(sale = sale, lines = lines, dateFmt = dateTimeFmt)
                                }
                            }
                        }

                        "PURCHASES" -> {
                            val itemsByPurId = inspection.purchaseItems.groupBy { it.purchaseId }
                            val filtered = inspection.purchases.filter {
                                q.isEmpty() ||
                                    it.invoiceNumber.contains(q, true) ||
                                    it.supplierName.contains(q, true) ||
                                    it.notes.contains(q, true)
                            }.take(150)

                            if (filtered.isEmpty()) {
                                item { KasGoEmptyState("Tidak ada data pembelian / kulakan pada backup ini.") }
                            } else {
                                items(filtered, key = { "kg_pur_${it.id}_${it.invoiceNumber}" }) { pur ->
                                    val lines = itemsByPurId[pur.id].orEmpty()
                                    Card(
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                        border = BorderStroke(1.dp, BorderDefault),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(pur.invoiceNumber, fontWeight = FontWeight.Bold, color = Slate900, fontSize = 13.sp)
                                                Text(
                                                    "Rp ${formatRupiah(pur.finalAmount)}",
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Sapphire800,
                                                    fontSize = 13.sp
                                                )
                                            }
                                            Text(
                                                "${pur.supplierName} • ${dateTimeFmt.format(Date(pur.date))} • ${pur.paymentStatus}",
                                                fontSize = 11.sp,
                                                color = Slate500
                                            )
                                            if (lines.isNotEmpty()) {
                                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = BorderDefault)
                                                lines.take(8).forEach { line ->
                                                    Text(
                                                        "• ${line.productName} (${formatQty(line.quantity)} ${line.unit}) = Rp ${formatRupiah(line.subtotal)}",
                                                        fontSize = 11.sp,
                                                        color = Slate700
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        "EXPENSES" -> {
                            val filtered = inspection.expenses.filter {
                                q.isEmpty() || it.category.contains(q, true) || it.notes.contains(q, true)
                            }.take(200)
                            if (filtered.isEmpty()) {
                                item { KasGoEmptyState("Tidak ada data pengeluaran pada backup ini.") }
                            } else {
                                items(filtered, key = { "kg_exp_${it.id}_${it.date}" }) { exp ->
                                    Card(
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                        border = BorderStroke(1.dp, BorderDefault),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(exp.category, fontWeight = FontWeight.Bold, color = Slate900, fontSize = 13.sp)
                                                Text(
                                                    "${dateTimeFmt.format(Date(exp.date))} • ${exp.paymentSource}",
                                                    fontSize = 11.sp,
                                                    color = Slate500
                                                )
                                                if (exp.notes.isNotBlank()) {
                                                    Text(exp.notes, fontSize = 11.sp, color = Slate600)
                                                }
                                            }
                                            Text(
                                                "-Rp ${formatRupiah(exp.amount)}",
                                                fontWeight = FontWeight.Bold,
                                                color = Rose500,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            val filtered = inspection.incomes.filter {
                                q.isEmpty() || it.source.contains(q, true) || it.notes.contains(q, true)
                            }.take(200)
                            if (filtered.isEmpty()) {
                                item { KasGoEmptyState("Tidak ada data pemasukan lain pada backup ini.") }
                            } else {
                                items(filtered, key = { "kg_inc_${it.id}_${it.date}" }) { inc ->
                                    Card(
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                        border = BorderStroke(1.dp, BorderDefault),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(inc.source, fontWeight = FontWeight.Bold, color = Slate900, fontSize = 13.sp)
                                                Text(dateTimeFmt.format(Date(inc.date)), fontSize = 11.sp, color = Slate500)
                                                if (inc.notes.isNotBlank()) {
                                                    Text(inc.notes, fontSize = 11.sp, color = Slate600)
                                                }
                                            }
                                            Text(
                                                "+Rp ${formatRupiah(inc.amount)}",
                                                fontWeight = FontWeight.Bold,
                                                color = Emerald700,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                "PRODUCTS" -> {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Cari nama barang, kategori, barcode, merek...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Slate500) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val q = searchQuery.trim()
                    val filteredProducts = inspection.products.filter {
                        q.isEmpty() ||
                            it.name.contains(q, true) ||
                            it.barcode.contains(q, true) ||
                            it.category.contains(q, true) ||
                            it.brand.contains(q, true)
                    }.take(300)

                    if (filteredProducts.isEmpty()) {
                        item { KasGoEmptyState("Tidak ada data produk di dalam backup ini.") }
                    } else {
                        items(filteredProducts, key = { "kg_prod_${it.id}_${it.name}" }) { prod ->
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                border = BorderStroke(1.dp, BorderDefault),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = prod.name,
                                            fontWeight = FontWeight.Bold,
                                            color = Slate900,
                                            fontSize = 13.sp
                                        )
                                        val meta = listOfNotNull(
                                            prod.category.takeIf { it.isNotBlank() },
                                            prod.barcode.takeIf { it.isNotBlank() },
                                            prod.productType
                                        ).joinToString(" • ")
                                        Text(meta, fontSize = 11.sp, color = Slate500)
                                        Text(
                                            text = "Modal: Rp ${formatRupiah(prod.purchasePrice)}  |  Stok: ${formatQty(prod.stock)} ${prod.baseUnit}",
                                            fontSize = 11.sp,
                                            color = Slate600
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "Rp ${formatRupiah(prod.sellingPrice)}",
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Emerald700,
                                            fontSize = 14.sp
                                        )
                                        val margin = prod.sellingPrice - prod.purchasePrice
                                        if (margin > 0.0) {
                                            Text(
                                                text = "Untung Rp ${formatRupiah(margin)}",
                                                fontSize = 10.sp,
                                                color = Slate500
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> { // "TABLES"
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderDefault),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = ModuleKas)
                                    Text("Akun Kas & Saldo (${inspection.cashAccounts.size})", fontWeight = FontWeight.Bold, color = Slate900)
                                }
                                if (inspection.cashAccounts.isEmpty()) {
                                    Text("Tidak ada data akun kas.", fontSize = 12.sp, color = Slate500)
                                } else {
                                    inspection.cashAccounts.forEach { acc ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("${acc.accountName} (${acc.accountType})", fontSize = 12.sp, color = Slate700)
                                            Text(
                                                text = formatSignedRupiah(acc.balance),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (acc.balance >= 0) Emerald700 else Rose500
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderDefault),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.Storage, contentDescription = null, tint = AccentBlue)
                                        Text(
                                            "Struktur Tabel & Kolom Asli (${inspection.rawTableCounts.size} tabel)",
                                            fontWeight = FontWeight.Bold,
                                            color = Slate900,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    inspection.rawTableCounts.entries
                                        .sortedByDescending { it.value }
                                        .forEach { (table, count) ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Sapphire50,
                                                border = BorderStroke(1.dp, Sapphire200)
                                            ) {
                                                Text(
                                                    text = "$table: $count",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Slate800
                                                    ),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                }
                                if (inspection.tableDiagnostics.isNotEmpty()) {
                                    HorizontalDivider(color = BorderDefault)
                                    inspection.tableDiagnostics.forEach { diag ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = BgCanvas,
                                            border = BorderStroke(1.dp, BorderDefault),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        "${diag.tableName} (${diag.rowCount} baris)",
                                                        fontWeight = FontWeight.Bold,
                                                        color = Slate900,
                                                        fontSize = 12.sp
                                                    )
                                                    Text(
                                                        diag.mappedRole,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = AccentBlue,
                                                        fontSize = 10.sp
                                                    )
                                                }
                                                if (diag.columns.isNotEmpty()) {
                                                    Text(
                                                        "Kolom: ${diag.columns.joinToString(", ")}",
                                                        color = Slate600,
                                                        fontSize = 10.sp
                                                    )
                                                }
                                                if (diag.sampleRowPreview.isNotBlank() && diag.sampleRowPreview != "(tabel kosong)") {
                                                    Text(
                                                        "Contoh #1: ${diag.sampleRowPreview}",
                                                        color = Slate700,
                                                        fontSize = 10.sp,
                                                        maxLines = 4,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (inspection.customers.isNotEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                border = BorderStroke(1.dp, BorderDefault),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Pelanggan (${inspection.customers.size})", fontWeight = FontWeight.Bold, color = Slate900)
                                    inspection.customers.take(40).forEach { cust ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "${cust.name}${if (cust.phone.isNotBlank()) " (${cust.phone})" else ""}",
                                                fontSize = 12.sp,
                                                color = Slate700,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "Piutang: Rp ${formatRupiah(cust.totalReceivable)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (cust.totalReceivable > 0) Rose500 else Slate500
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (inspection.suppliers.isNotEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                border = BorderStroke(1.dp, BorderDefault),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Pemasok (${inspection.suppliers.size})", fontWeight = FontWeight.Bold, color = Slate900)
                                    inspection.suppliers.take(40).forEach { sup ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "${sup.name}${if (sup.phone.isNotBlank()) " (${sup.phone})" else ""}",
                                                fontSize = 12.sp,
                                                color = Slate700,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "Utang: Rp ${formatRupiah(sup.totalDebt)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (sup.totalDebt > 0) Amber500 else Slate500
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog && inspection != null) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Impor Data KasGo ke KASLITE Lokal?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Pilih mode impor untuk memindahkan ${inspection.products.size} produk, ${inspection.sales.size} penjualan, ${inspection.purchases.size} pembelian, dan keuangan dari backup \"${inspection.storeName}\" ke database lokal perangkat ini.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportDialog = false
                        viewModel.importKasGoBackupToLocal(replaceExisting = false) { _, msg ->
                            onFeedback(msg)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald700, contentColor = Color.White)
                ) {
                    Text("Gabung Data")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            showImportDialog = false
                            viewModel.importKasGoBackupToLocal(replaceExisting = true) { _, msg ->
                                onFeedback(msg)
                            }
                        }
                    ) {
                        Text("Timpa Semua", color = Rose500, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showImportDialog = false }) {
                        Text("Batal")
                    }
                }
            }
        )
    }
}

@Composable
private fun KasGoAllTimeProfitLossCard(inspection: KasGoBackupInspection) {
    val all = inspection.allTimeProfitLoss
    val isProfit = all.isProfit
    val gradient = if (isProfit) {
        Brush.linearGradient(listOf(Emerald800, Emerald600))
    } else {
        Brush.linearGradient(listOf(Color(0xFF991B1B), Rose500))
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderDefault),
        modifier = Modifier.fillMaxWidth().testTag("kasgo_all_time_pnl_card")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(gradient)
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isProfit) "TOTAL LABA BERSIH (SEMUA PERIODE)" else "TOTAL RUGI BERSIH (SEMUA PERIODE)",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.White.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "Margin ${String.format(Locale("id", "ID"), "%.1f", all.marginPercent)}%",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = formatSignedRupiah(all.netProfit),
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold).tabular(),
                        modifier = Modifier.testTag("kasgo_all_time_net_profit")
                    )
                    Text(
                        text = "${all.transactionCount} transaksi selesai • ${inspection.expenses.size} pengeluaran • ${inspection.incomes.size} pemasukan lain",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 11.sp
                    )
                }
            }

            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                KasGoLineItem("Penjualan Kotor", "Rp ${formatRupiah(all.grossSales)}", Slate900)
                if (all.totalDiscounts > 0.0) {
                    KasGoLineItem("Diskon & Promo", "-Rp ${formatRupiah(all.totalDiscounts)}", Rose500)
                }
                KasGoLineItem("Penjualan Bersih (Omzet)", "Rp ${formatRupiah(all.netSales)}", Slate900, bold = true)
                KasGoLineItem("HPP / Modal Produk Terjual", "-Rp ${formatRupiah(all.cogs)}", Slate700)
                if (all.providerAdminCost > 0.0) {
                    KasGoLineItem("Biaya Admin Provider", "-Rp ${formatRupiah(all.providerAdminCost)}", Slate700)
                }
                KasGoLineItem("Laba Kotor", formatSignedRupiah(all.grossProfit), if (all.grossProfit >= 0) Emerald700 else Rose500, bold = true)
                if (all.storeAdminRevenue > 0.0 || all.agentCommissionIncome > 0.0) {
                    KasGoLineItem(
                        "Admin Konter & Komisi Agen",
                        "+Rp ${formatRupiah(all.storeAdminRevenue + all.agentCommissionIncome)}",
                        Emerald700
                    )
                }
                if (all.otherIncomes > 0.0) {
                    KasGoLineItem("Pemasukan Lain", "+Rp ${formatRupiah(all.otherIncomes)}", Emerald700)
                }
                KasGoLineItem("Beban Operasional / Pengeluaran", "-Rp ${formatRupiah(all.operatingExpenses)}", Rose500)
                HorizontalDivider(color = BorderDefault)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KasGoMiniPill(
                        "Produk Fisik",
                        "Omzet Rp ${formatRupiah(all.physicalSales)}",
                        ModuleProduk,
                        Modifier.weight(1f)
                    )
                    KasGoMiniPill(
                        "Digital / PPOB",
                        "Omzet Rp ${formatRupiah(all.digitalSales)}",
                        AccentBlue,
                        Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun KasGoAssetAndBalanceCard(inspection: KasGoBackupInspection) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Inventory2, contentDescription = null, tint = ModuleProduk, modifier = Modifier.size(18.dp))
                Text("Neraca Aset, Stok, Pembelian & Utang Piutang", fontWeight = FontWeight.Bold, color = Slate900, fontSize = 13.sp)
            }
            KasGoLineItem("Total Saldo Multi-Kas (${inspection.cashAccounts.size} akun)", formatSignedRupiah(inspection.totalCashBalance), Emerald700)
            KasGoLineItem("Nilai Modal Stok (${inspection.products.size} produk)", "Rp ${formatRupiah(inspection.totalStockCostValue)}", Slate800)
            KasGoLineItem("Potensi Nilai Jual Stok", "Rp ${formatRupiah(inspection.totalStockRetailValue)}", AccentBlue)
            KasGoLineItem("Total Pembelian / Kulakan (${inspection.purchases.size} nota)", "Rp ${formatRupiah(inspection.totalPurchaseSpend)}", Sapphire800)
            KasGoLineItem("Total Piutang Pelanggan", "Rp ${formatRupiah(inspection.totalReceivable)}", if (inspection.totalReceivable > 0) Rose500 else Slate600)
            KasGoLineItem("Total Utang ke Pemasok", "Rp ${formatRupiah(inspection.totalDebt)}", if (inspection.totalDebt > 0) Amber500 else Slate600)
        }
    }
}

@Composable
private fun KasGoPaymentBreakdownCard(inspection: KasGoBackupInspection) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Rekap Metode Pembayaran", fontWeight = FontWeight.Bold, color = Slate900, fontSize = 13.sp)
            inspection.paymentBreakdown.forEach { pm ->
                KasGoLineItem("${pm.method} (${pm.transactionCount}x)", "Rp ${formatRupiah(pm.totalAmount)}", Slate800)
            }
        }
    }
}

@Composable
private fun KasGoTopProductsCard(inspection: KasGoBackupInspection) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Produk Terlaris & Estimasi Laba", fontWeight = FontWeight.Bold, color = Slate900, fontSize = 13.sp)
            inspection.topProducts.take(10).forEachIndexed { idx, item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${idx + 1}. ${item.productName}", fontWeight = FontWeight.SemiBold, color = Slate900, fontSize = 12.sp)
                        Text(
                            "Terjual ${formatQty(item.qtySold)} • Omzet Rp ${formatRupiah(item.revenue)}",
                            fontSize = 11.sp,
                            color = Slate500
                        )
                    }
                    Text(
                        text = "+Rp ${formatRupiah(item.estimatedProfit)}",
                        fontWeight = FontWeight.Bold,
                        color = if (item.estimatedProfit >= 0) Emerald700 else Rose500,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun KasGoSaleCard(
    sale: com.example.data.entity.SaleEntity,
    lines: List<SaleItemEntity>,
    dateFmt: SimpleDateFormat
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(16.dp))
                    Text(sale.invoiceNumber, fontWeight = FontWeight.Bold, color = Slate900, fontSize = 13.sp)
                }
                Text(
                    "Rp ${formatRupiah(sale.finalAmount)}",
                    fontWeight = FontWeight.ExtraBold,
                    color = Emerald700,
                    fontSize = 13.sp
                )
            }
            Text(
                "${sale.customerName} • ${sale.paymentMethod} • ${dateFmt.format(Date(sale.date))} • ${sale.status}",
                fontSize = 11.sp,
                color = Slate500
            )
            if (lines.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = BorderDefault)
                lines.take(8).forEach { line ->
                    Text(
                        "• ${line.productName} (${formatQty(line.quantity)} ${line.unit}) @ Rp ${formatRupiah(line.unitPrice)} = Rp ${formatRupiah(line.subtotal)}",
                        fontSize = 11.sp,
                        color = Slate700
                    )
                }
                if (lines.size > 8) {
                    Text("+ ${lines.size - 8} item lainnya...", fontSize = 10.sp, color = Slate500)
                }
            }
        }
    }
}

@Composable
private fun KasGoLineItem(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) Slate900 else Slate700,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
private fun KasGoMiniPill(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Sapphire50,
        border = BorderStroke(1.dp, Sapphire200),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, fontSize = 10.sp, color = Slate500, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun KasGoEmptyState(message: String) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(color = Slate500),
            modifier = Modifier.padding(16.dp)
        )
    }
}

private fun formatQty(qty: Double): String {
    return if (qty % 1.0 == 0.0) qty.toLong().toString() else String.format(Locale("id", "ID"), "%.2f", qty)
}
