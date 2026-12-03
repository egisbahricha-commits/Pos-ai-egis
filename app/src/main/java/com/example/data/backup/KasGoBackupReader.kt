package com.example.data.backup

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.entity.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Reader universal khusus Super Admin untuk membaca seluruh isi file backup KasGo / KASLITE
 * dalam berbagai format nyata:
 * 1) Arsip ZIP (.kasgo / .kaslite / .zip / .bak) berisi JSON dump, per-table JSON, atau file SQLite .db
 * 2) Database SQLite biner (.db / .sqlite / .sqlite3) — dibuka read-only secara dinamis
 * 3) File JSON mentah (.json)
 */
object KasGoBackupReader {

    private val dateFormats = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy/MM/dd HH:mm:ss",
        "dd-MM-yyyy HH:mm:ss",
        "dd/MM/yyyy HH:mm:ss",
        "yyyy-MM-dd",
        "dd-MM-yyyy",
        "dd/MM/yyyy"
    )

    suspend fun inspectUri(
        context: Context,
        uri: Uri
    ): KasGoBackupInspection = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(context, uri)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Tidak dapat membuka file backup yang dipilih.")
        if (bytes.isEmpty()) {
            throw IllegalStateException("File backup kosong (0 byte).")
        }
        parseBytes(context = context, fileName = displayName, rawBytes = bytes)
    }

    internal fun parseBytes(
        context: Context,
        fileName: String,
        rawBytes: ByteArray
    ): KasGoBackupInspection {
        val tempDir = File(context.cacheDir, "kasgo_inspect_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val rawTables = linkedMapOf<String, MutableList<JSONObject>>()
            var manifestJson: JSONObject? = null
            var detectedFormat = "Backup KasGo"

            when {
                isZipHeader(rawBytes) -> {
                    val foundSources = mutableListOf<String>()
                    extractZipSafely(rawBytes, tempDir)
                    val files = tempDir.walkTopDown()
                        .filter { it.isFile && !it.name.startsWith(".") && !it.invariantSeparatorsPath.contains("__MACOSX") }
                        .toList()

                    if (files.isEmpty()) {
                        throw IllegalStateException("Arsip ZIP kosong atau tidak valid.")
                    }

                    // 1. SQLite files inside ZIP first (complete relational dump)
                    files.filter { isSqliteFile(it) }.forEach { dbFile ->
                        foundSources.add("SQLite (${dbFile.name})")
                        readSqliteDatabase(dbFile, rawTables)
                    }

                    // 2. Combined or per-table JSON files inside ZIP
                    files.filter { it.extension.equals("json", ignoreCase = true) }.forEach { jsonFile ->
                        val lowerName = jsonFile.name.lowercase(Locale.US)
                        val text = jsonFile.readText(StandardCharsets.UTF_8).stripBom().trim()
                        if (text.isBlank()) return@forEach
                        if (lowerName == "manifest.json" || lowerName == "metadata.json" || lowerName == "info.json") {
                            runCatching { manifestJson = JSONObject(text) }
                            return@forEach
                        }
                        if (lowerName == "app_preferences.json") {
                            if (manifestJson == null) {
                                runCatching { manifestJson = JSONObject(text) }
                            }
                            return@forEach
                        }
                        foundSources.add("JSON (${jsonFile.name})")
                        ingestJsonText(
                            jsonText = text,
                            fallbackTableName = jsonFile.nameWithoutExtension,
                            sink = rawTables,
                            manifestOut = { if (manifestJson == null) manifestJson = it }
                        )
                    }

                    if (rawTables.isEmpty()) {
                        throw IllegalStateException(
                            "Arsip ZIP tidak berisi database SQLite (.db) atau data JSON KasGo yang terbaca."
                        )
                    }
                    detectedFormat = "ZIP • ${foundSources.distinct().joinToString(" + ").ifBlank { "KasGo Archive" }}"
                }

                isSqliteHeader(rawBytes) -> {
                    val sqliteFile = File(tempDir, "kasgo_backup.db")
                    sqliteFile.writeBytes(rawBytes)
                    readSqliteDatabase(sqliteFile, rawTables)
                    detectedFormat = "SQLite Database (.db)"
                }

                else -> {
                    val text = rawBytes.toString(StandardCharsets.UTF_8).stripBom().trim()
                    if (!text.startsWith("{") && !text.startsWith("[")) {
                        throw IllegalStateException(
                            "Format file '$fileName' tidak dikenali. Gunakan file backup KasGo (.zip, .kasgo, .kaslite, .json, .db, .sqlite)."
                        )
                    }
                    ingestJsonText(
                        jsonText = text,
                        fallbackTableName = File(fileName).nameWithoutExtension.ifBlank { "records" },
                        sink = rawTables,
                        manifestOut = { manifestJson = it }
                    )
                    detectedFormat = "JSON Backup"
                }
            }

            if (rawTables.isEmpty()) {
                throw IllegalStateException("Tidak ditemukan tabel data di dalam file '$fileName'.")
            }

            return mapRawTablesToInspection(
                fileName = fileName,
                detectedFormat = detectedFormat,
                manifest = manifestJson,
                rawTables = rawTables
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun extractZipSafely(zipBytes: ByteArray, destDir: File) {
        val destCanonical = destDir.canonicalPath.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val safeName = entry.name.replace("\\", "/").removePrefix("/")
                if (entry.isDirectory || safeName.isBlank() || safeName.contains("..")) {
                    zis.closeEntry()
                    continue
                }
                val outFile = File(destDir, safeName)
                if (!outFile.canonicalPath.startsWith(destCanonical)) {
                    zis.closeEntry()
                    continue
                }
                outFile.parentFile?.mkdirs()
                outFile.outputStream().use { out -> zis.copyTo(out) }
                zis.closeEntry()
            }
        }
    }

    private fun readSqliteDatabase(dbFile: File, sink: MutableMap<String, MutableList<JSONObject>>) {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val tableNames = mutableListOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'room_%' AND name NOT LIKE 'android_%'",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val tableName = cursor.getString(0)
                    if (!tableName.isNullOrBlank()) tableNames.add(tableName)
                }
            }
            tableNames.forEach { table ->
                val rows = sink.getOrPut(table) { mutableListOf() }
                db.rawQuery("SELECT * FROM \"$table\"", null).use { cursor ->
                    val cols = cursor.columnNames
                    while (cursor.moveToNext()) {
                        val obj = JSONObject()
                        for (i in cols.indices) {
                            val colName = cols[i]
                            when (cursor.getType(i)) {
                                Cursor.FIELD_TYPE_NULL -> obj.put(colName, JSONObject.NULL)
                                Cursor.FIELD_TYPE_INTEGER -> obj.put(colName, cursor.getLong(i))
                                Cursor.FIELD_TYPE_FLOAT -> obj.put(colName, cursor.getDouble(i))
                                Cursor.FIELD_TYPE_STRING -> obj.put(colName, cursor.getString(i))
                                Cursor.FIELD_TYPE_BLOB -> obj.put(colName, "<blob:${cursor.getBlob(i)?.size ?: 0}B>")
                            }
                        }
                        rows.add(obj)
                    }
                }
            }
        } finally {
            db.close()
        }
    }

    private fun ingestJsonText(
        jsonText: String,
        fallbackTableName: String,
        sink: MutableMap<String, MutableList<JSONObject>>,
        manifestOut: (JSONObject) -> Unit
    ) {
        val trimmed = jsonText.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            val rows = sink.getOrPut(fallbackTableName) { mutableListOf() }
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { rows.add(it) }
            }
            return
        }

        val root = JSONObject(trimmed)
        if (root.has("storeName") || root.has("appVersion") || root.has("format") || root.has("createdAtMillis")) {
            manifestOut(root)
        }
        val innerTables = root.optJSONObject("tables")
            ?: root.optJSONObject("data")
            ?: root.optJSONObject("database")
            ?: root.optJSONObject("payload")
            ?: root.optJSONObject("backup")
        val targetObj = innerTables ?: root

        if (innerTables != null && root.has("meta")) {
            root.optJSONObject("meta")?.let(manifestOut)
        }

        val keys = targetObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val arr = targetObj.optJSONArray(key)
            if (arr != null) {
                val rows = sink.getOrPut(key) { mutableListOf() }
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { rows.add(it) }
                }
            } else {
                val subObj = targetObj.optJSONObject(key)
                if (subObj != null && (key.contains("profile", true) || key.contains("toko", true) || key.contains("store", true))) {
                    val rows = sink.getOrPut(key) { mutableListOf() }
                    rows.add(subObj)
                }
            }
        }
    }

    private fun mapRawTablesToInspection(
        fileName: String,
        detectedFormat: String,
        manifest: JSONObject?,
        rawTables: Map<String, List<JSONObject>>
    ): KasGoBackupInspection {
        val rawCounts = rawTables.mapValues { it.value.size }

        val categories = pickRows(rawTables, "categories", "kategori", "kategori_barang", "product_categories")
            .mapIndexed { idx, o ->
                CategoryEntity(
                    id = optLong(o, "id", "category_id", "categoryId", "id_kategori") ?: (idx + 1L),
                    name = optStr(o, "name", "nama", "nama_kategori", "category_name", "title").ifBlank { "Umum" },
                    icon = optStr(o, "icon", "ikon").ifBlank { "tag" }
                )
            }
        val categoryNameById = categories.associate { it.id to it.name }

        val products = pickRows(rawTables, "products", "barang", "items", "produk", "master_barang", "dt_barang")
            .mapIndexed { idx, o ->
                val catId = optLong(o, "categoryId", "category_id", "id_kategori")
                val catName = optStr(o, "category", "kategori", "category_name", "nama_kategori")
                    .ifBlank { if (catId != null) categoryNameById[catId].orEmpty() else "" }
                    .ifBlank { "Umum" }
                val typeRaw = optStr(o, "productType", "product_type", "tipe", "jenis", "type")
                val productType = if (typeRaw.contains("DIGITAL", true) || typeRaw.contains("PPOB", true) || typeRaw.contains("JASA", true)) {
                    "DIGITAL"
                } else {
                    "FISIK"
                }
                ProductEntity(
                    id = optLong(o, "id", "product_id", "productId", "id_barang") ?: (idx + 1L),
                    barcode = optStr(o, "barcode", "kode", "kode_barcode", "sku", "code"),
                    name = optStr(o, "name", "nama", "nama_barang", "product_name", "title").ifBlank { "Produk #${idx + 1}" },
                    category = catName,
                    baseUnit = optStr(o, "baseUnit", "base_unit", "unit", "satuan").ifBlank { "pcs" },
                    purchasePrice = optDouble(o, "purchasePrice", "purchase_price", "harga_beli", "harga_modal", "modal", "cost", "hpp") ?: 0.0,
                    sellingPrice = optDouble(o, "sellingPrice", "selling_price", "harga_jual", "price", "harga") ?: 0.0,
                    stock = optDouble(o, "stock", "stok", "qty", "jumlah_stok") ?: 0.0,
                    minStock = optDouble(o, "minStock", "min_stock", "stok_minimal") ?: 5.0,
                    brand = optStr(o, "brand", "merek", "merk"),
                    isActive = optBool(o, "isActive", "is_active", "aktif", default = true),
                    productType = productType,
                    isUnlimitedStock = optBool(o, "isUnlimitedStock", "is_unlimited_stock", "unlimited_stock", default = false),
                    isFlexiblePrice = optBool(o, "isFlexiblePrice", "is_flexible_price", default = false),
                    hasNoStock = optBool(o, "hasNoStock", "has_no_stock", "tanpa_stok", default = false),
                    allowDecimalQty = optBool(o, "allowDecimalQty", "allow_decimal_qty", "desimal", default = false)
                )
            }
        val productById = products.associateBy { it.id }

        val customers = pickRows(rawTables, "customers", "pelanggan", "member", "members")
            .mapIndexed { idx, o ->
                CustomerEntity(
                    id = optLong(o, "id", "customer_id", "customerId", "id_pelanggan") ?: (idx + 1L),
                    name = optStr(o, "name", "nama", "nama_pelanggan").ifBlank { "Pelanggan #${idx + 1}" },
                    phone = optStr(o, "phone", "no_hp", "telepon", "hp", "whatsapp"),
                    address = optStr(o, "address", "alamat"),
                    notes = optStr(o, "notes", "catatan", "keterangan"),
                    totalReceivable = optDouble(o, "totalReceivable", "total_receivable", "piutang", "kasbon", "utang") ?: 0.0,
                    depositBalance = optDouble(o, "depositBalance", "deposit_balance", "saldo_deposit", "deposit") ?: 0.0,
                    loyaltyPoints = (optDouble(o, "loyaltyPoints", "loyalty_points", "poin", "points") ?: 0.0).toInt()
                )
            }

        val suppliers = pickRows(rawTables, "suppliers", "pemasok", "distributor", "vendor")
            .mapIndexed { idx, o ->
                SupplierEntity(
                    id = optLong(o, "id", "supplier_id", "supplierId", "id_pemasok") ?: (idx + 1L),
                    name = optStr(o, "name", "nama", "nama_pemasok", "nama_supplier").ifBlank { "Pemasok #${idx + 1}" },
                    phone = optStr(o, "phone", "no_hp", "telepon", "hp"),
                    address = optStr(o, "address", "alamat"),
                    notes = optStr(o, "notes", "catatan", "keterangan"),
                    totalDebt = optDouble(o, "totalDebt", "total_debt", "utang", "hutang") ?: 0.0
                )
            }

        val sales = pickRows(rawTables, "sales", "penjualan", "transaksi", "transactions", "nota", "orders", "header_transaksi")
            .mapIndexed { idx, o ->
                val rawSubtotal = optDouble(o, "subtotal", "sub_total")
                val rawFinal = optDouble(o, "finalAmount", "final_amount", "total", "grand_total", "total_bayar", "total_amount", "net_total")
                val discount = optDouble(o, "discount", "diskon", "potongan") ?: 0.0
                val promoDiscount = optDouble(o, "promoDiscount", "promo_discount", "diskon_promo") ?: 0.0
                val storeAdmin = optDouble(o, "storeAdminFee", "store_admin_fee", "admin_toko", "biaya_admin", "admin_fee") ?: 0.0
                val providerAdmin = optDouble(o, "providerAdminFee", "provider_admin_fee", "admin_provider", "biaya_provider") ?: 0.0
                val agentComm = optDouble(o, "agentCommission", "agent_commission", "komisi", "komisi_agen") ?: 0.0
                val tax = optDouble(o, "tax", "pajak", "ppn") ?: 0.0
                val shipping = optDouble(o, "shippingCost", "shipping_cost", "ongkir") ?: 0.0
                val additional = optDouble(o, "additionalFee", "additional_fee", "biaya_lain") ?: 0.0
                val finalAmount = rawFinal ?: ((rawSubtotal ?: 0.0) + storeAdmin + tax + shipping + additional - discount - promoDiscount).coerceAtLeast(0.0)
                val subtotal = rawSubtotal ?: (finalAmount + discount + promoDiscount - storeAdmin - tax - shipping - additional).coerceAtLeast(0.0)
                val statusRaw = optStr(o, "status", "status_transaksi").ifBlank { "COMPLETED" }.uppercase(Locale.US)
                val normalizedStatus = when {
                    statusRaw.contains("CANCEL") || statusRaw.contains("BATAL") || statusRaw.contains("VOID") -> "CANCELLED"
                    statusRaw.contains("REFUND") || statusRaw.contains("RETUR") -> "REFUNDED"
                    else -> "COMPLETED"
                }
                SaleEntity(
                    id = optLong(o, "id", "sale_id", "saleId", "transaction_id", "id_transaksi") ?: (idx + 1L),
                    invoiceNumber = optStr(o, "invoiceNumber", "invoice_number", "invoice", "no_nota", "no_faktur", "kode_transaksi").ifBlank { "KG-${idx + 1}" },
                    date = optDateMillis(o, "date", "tanggal", "tgl", "created_at", "createdAt", "timestamp", "waktu") ?: System.currentTimeMillis(),
                    cashierName = optStr(o, "cashierName", "cashier_name", "kasir", "nama_kasir").ifBlank { "Kasir" },
                    customerId = optLong(o, "customerId", "customer_id", "id_pelanggan"),
                    customerName = optStr(o, "customerName", "customer_name", "pelanggan", "nama_pelanggan").ifBlank { "Pelanggan Umum" },
                    subtotal = subtotal,
                    discount = discount,
                    tax = tax,
                    finalAmount = finalAmount,
                    paymentMethod = optStr(o, "paymentMethod", "payment_method", "metode_bayar", "pembayaran", "payment").ifBlank { "TUNAI" },
                    amountPaid = optDouble(o, "amountPaid", "amount_paid", "bayar", "dibayar", "uang_bayar") ?: finalAmount,
                    changeAmount = optDouble(o, "changeAmount", "change_amount", "kembalian", "kembali") ?: 0.0,
                    status = normalizedStatus,
                    notes = optStr(o, "notes", "catatan", "keterangan"),
                    storeAdminFee = storeAdmin,
                    providerAdminFee = providerAdmin,
                    agentCommission = agentComm,
                    cashAccountId = optLong(o, "cashAccountId", "cash_account_id", "kas_id"),
                    shippingCost = shipping,
                    additionalFee = additional,
                    promoDiscount = promoDiscount
                )
            }

        val saleItems = pickRows(rawTables, "sale_items", "detail_penjualan", "transaction_items", "transaksi_detail", "items_penjualan", "order_items")
            .mapIndexed { idx, o ->
                val pId = optLong(o, "productId", "product_id", "barang_id", "id_barang") ?: 0L
                val matchedProd = productById[pId]
                val qty = optDouble(o, "quantity", "qty", "jumlah") ?: 1.0
                val unitPrice = optDouble(o, "unitPrice", "unit_price", "harga_jual", "harga", "price") ?: matchedProd?.sellingPrice ?: 0.0
                val subtotal = optDouble(o, "subtotal", "total", "total_harga") ?: (unitPrice * qty)
                val costSnap = optDouble(o, "purchasePriceSnapshot", "purchase_price_snapshot", "harga_beli", "harga_modal", "modal", "cost", "hpp")
                    ?: matchedProd?.purchasePrice ?: 0.0
                SaleItemEntity(
                    id = optLong(o, "id") ?: (idx + 1L),
                    saleId = optLong(o, "saleId", "sale_id", "transaction_id", "id_transaksi", "penjualan_id") ?: 0L,
                    productId = pId,
                    productName = optStr(o, "productName", "product_name", "nama_barang", "name").ifBlank { matchedProd?.name ?: "Produk" },
                    quantity = qty,
                    unit = optStr(o, "unit", "satuan").ifBlank { matchedProd?.baseUnit ?: "pcs" },
                    unitPrice = unitPrice,
                    subtotal = subtotal,
                    purchasePriceSnapshot = costSnap,
                    variantName = optStr(o, "variantName", "variant_name", "varian"),
                    serviceNominal = optDouble(o, "serviceNominal", "service_nominal", "nominal"),
                    storeAdminFee = optDouble(o, "storeAdminFee", "store_admin_fee", "admin_toko", "biaya_admin") ?: 0.0,
                    providerAdminFee = optDouble(o, "providerAdminFee", "provider_admin_fee", "admin_provider") ?: 0.0,
                    agentCommission = optDouble(o, "agentCommission", "agent_commission", "komisi") ?: 0.0
                )
            }

        val purchases = pickRows(rawTables, "purchases", "pembelian", "kulakan", "restock")
            .mapIndexed { idx, o ->
                val subtotal = optDouble(o, "subtotal", "sub_total") ?: 0.0
                val finalAmt = optDouble(o, "finalAmount", "final_amount", "total", "grand_total", "total_bayar") ?: subtotal
                PurchaseEntity(
                    id = optLong(o, "id", "purchase_id", "id_pembelian") ?: (idx + 1L),
                    invoiceNumber = optStr(o, "invoiceNumber", "invoice_number", "no_faktur", "invoice").ifBlank { "PO-${idx + 1}" },
                    date = optDateMillis(o, "date", "tanggal", "created_at", "timestamp") ?: System.currentTimeMillis(),
                    supplierId = optLong(o, "supplierId", "supplier_id", "id_pemasok"),
                    supplierName = optStr(o, "supplierName", "supplier_name", "nama_supplier", "pemasok").ifBlank { "Pemasok Umum" },
                    subtotal = if (subtotal > 0.0) subtotal else finalAmt,
                    discount = optDouble(o, "discount", "diskon") ?: 0.0,
                    additionalCost = optDouble(o, "additionalCost", "additional_cost", "biaya_lain", "ongkir") ?: 0.0,
                    finalAmount = finalAmt,
                    paymentMethod = optStr(o, "paymentMethod", "payment_method", "metode_bayar").ifBlank { "TUNAI" },
                    paymentStatus = optStr(o, "paymentStatus", "payment_status", "status_bayar").ifBlank { "LUNAS" },
                    status = optStr(o, "status").ifBlank { "DITERIMA" },
                    notes = optStr(o, "notes", "catatan", "keterangan")
                )
            }

        val purchaseItems = pickRows(rawTables, "purchase_items", "detail_pembelian", "kulakan_detail")
            .mapIndexed { idx, o ->
                val qty = optDouble(o, "quantity", "qty", "jumlah") ?: 1.0
                val cost = optDouble(o, "purchasePrice", "purchase_price", "harga_beli", "harga", "modal") ?: 0.0
                PurchaseItemEntity(
                    id = optLong(o, "id") ?: (idx + 1L),
                    purchaseId = optLong(o, "purchaseId", "purchase_id", "pembelian_id", "id_pembelian") ?: 0L,
                    productId = optLong(o, "productId", "product_id", "barang_id") ?: 0L,
                    productName = optStr(o, "productName", "product_name", "nama_barang", "name").ifBlank { "Barang" },
                    quantity = qty,
                    unit = optStr(o, "unit", "satuan").ifBlank { "pcs" },
                    purchasePrice = cost,
                    subtotal = optDouble(o, "subtotal", "total") ?: (qty * cost)
                )
            }

        val expenses = pickRows(rawTables, "expenses", "pengeluaran", "biaya", "operasional", "kas_keluar")
            .mapIndexed { idx, o ->
                ExpenseEntity(
                    id = optLong(o, "id") ?: (idx + 1L),
                    category = optStr(o, "category", "kategori", "nama", "name", "judul").ifBlank { "Operasional" },
                    amount = optDouble(o, "amount", "jumlah", "nominal", "total", "biaya") ?: 0.0,
                    date = optDateMillis(o, "date", "tanggal", "created_at", "timestamp") ?: System.currentTimeMillis(),
                    notes = optStr(o, "notes", "catatan", "keterangan", "deskripsi"),
                    paymentSource = optStr(o, "paymentSource", "payment_source", "sumber_kas").ifBlank { "Kas Toko" },
                    recordedBy = optStr(o, "recordedBy", "recorded_by", "oleh", "user").ifBlank { "Admin" }
                )
            }

        val incomes = pickRows(rawTables, "incomes", "pendapatan", "pemasukan", "pemasukan_lain", "kas_masuk")
            .mapIndexed { idx, o ->
                IncomeEntity(
                    id = optLong(o, "id") ?: (idx + 1L),
                    source = optStr(o, "source", "sumber", "kategori", "nama", "name").ifBlank { "Lainnya" },
                    amount = optDouble(o, "amount", "jumlah", "nominal", "total") ?: 0.0,
                    date = optDateMillis(o, "date", "tanggal", "created_at", "timestamp") ?: System.currentTimeMillis(),
                    notes = optStr(o, "notes", "catatan", "keterangan"),
                    recordedBy = optStr(o, "recordedBy", "recorded_by", "oleh", "user").ifBlank { "Admin" }
                )
            }

        val cashAccounts = pickRows(rawTables, "cash_accounts", "kas", "akun_kas", "wallets", "dompet", "rekening")
            .mapIndexed { idx, o ->
                CashAccountEntity(
                    id = optLong(o, "id") ?: (idx + 1L),
                    accountName = optStr(o, "accountName", "account_name", "name", "nama", "nama_kas").ifBlank { "Kas #${idx + 1}" },
                    balance = optDouble(o, "balance", "saldo", "nominal") ?: 0.0,
                    accountType = optStr(o, "accountType", "account_type", "type", "tipe").ifBlank { "CASH" },
                    isActive = optBool(o, "isActive", "is_active", "aktif", default = true),
                    notes = optStr(o, "notes", "catatan", "keterangan"),
                    isDefault = optBool(o, "isDefault", "is_default", default = idx == 0)
                )
            }

        val cashTransfers = pickRows(rawTables, "cash_transfers", "transfer_kas", "mutasi_transfer")
            .mapIndexed { idx, o ->
                CashTransferEntity(
                    id = optLong(o, "id") ?: (idx + 1L),
                    fromAccountId = optLong(o, "fromAccountId", "from_account_id", "dari_kas_id") ?: 0L,
                    fromAccountName = optStr(o, "fromAccountName", "from_account_name", "dari_kas").ifBlank { "Kas Asal" },
                    toAccountId = optLong(o, "toAccountId", "to_account_id", "ke_kas_id") ?: 0L,
                    toAccountName = optStr(o, "toAccountName", "to_account_name", "ke_kas").ifBlank { "Kas Tujuan" },
                    amount = optDouble(o, "amount", "jumlah", "nominal") ?: 0.0,
                    notes = optStr(o, "notes", "catatan", "keterangan"),
                    date = optDateMillis(o, "date", "tanggal", "created_at") ?: System.currentTimeMillis()
                )
            }

        val debtPayments = pickRows(rawTables, "debt_payments", "pembayaran_utang", "bayar_utang", "bayar_piutang")
            .mapIndexed { idx, o ->
                DebtPaymentEntity(
                    id = optLong(o, "id") ?: (idx + 1L),
                    type = optStr(o, "type", "tipe", "jenis").ifBlank { "PIUTANG_PELANGGAN" },
                    referenceInvoice = optStr(o, "referenceInvoice", "reference_invoice", "no_nota"),
                    partyId = optLong(o, "partyId", "party_id"),
                    partyName = optStr(o, "partyName", "party_name", "nama").ifBlank { "-" },
                    amount = optDouble(o, "amount", "jumlah", "nominal") ?: 0.0,
                    date = optDateMillis(o, "date", "tanggal", "created_at") ?: System.currentTimeMillis(),
                    paymentMethod = optStr(o, "paymentMethod", "payment_method", "metode_bayar").ifBlank { "TUNAI" },
                    notes = optStr(o, "notes", "catatan")
                )
            }

        val storeRow = pickRows(rawTables, "store_profiles", "store_profile", "toko", "profile", "store")
            .firstOrNull()
        val storeProfile = storeRow?.let { o ->
            StoreProfileEntity(
                id = optLong(o, "id") ?: 1L,
                name = optStr(o, "name", "nama", "nama_toko", "storeName", "store_name").ifBlank { "Toko KasGo" },
                address = optStr(o, "address", "alamat"),
                phone = optStr(o, "phone", "no_hp", "telepon", "hp"),
                businessType = optStr(o, "businessType", "business_type", "tipe_usaha").ifBlank { "keduanya" },
                receiptFooter = optStr(o, "receiptFooter", "receipt_footer", "footer_struk").ifBlank { "Terima kasih!" }
            )
        }

        val appVersion = manifest?.let { optStr(it, "appVersion", "app_version", "version") }.orEmpty()
        val storeHint = manifest?.let { optStr(it, "storeName", "store_name", "storeNameHint", "toko") }.orEmpty()
        val createdAt = manifest?.let { optDateMillis(it, "createdAtMillis", "created_at", "timestamp") } ?: 0L

        return KasGoBackupAnalytics.buildInspection(
            fileName = fileName,
            detectedFormat = detectedFormat,
            appVersion = appVersion,
            storeNameHint = storeHint,
            createdAtMillis = createdAt,
            storeProfile = storeProfile,
            categories = categories,
            products = products,
            sales = sales,
            saleItems = saleItems,
            purchases = purchases,
            purchaseItems = purchaseItems,
            expenses = expenses,
            incomes = incomes,
            cashAccounts = cashAccounts,
            cashTransfers = cashTransfers,
            customers = customers,
            suppliers = suppliers,
            debtPayments = debtPayments,
            rawTableCounts = rawCounts
        )
    }

    private fun pickRows(
        tables: Map<String, List<JSONObject>>,
        vararg aliases: String
    ): List<JSONObject> {
        val merged = mutableListOf<JSONObject>()
        val normalizedMap = tables.entries.associateBy { it.key.trim().lowercase(Locale.US) }
        aliases.forEach { alias ->
            normalizedMap[alias.lowercase(Locale.US)]?.value?.let { merged.addAll(it) }
        }
        return merged
    }

    private fun optStr(o: JSONObject, vararg keys: String): String {
        keys.forEach { k ->
            val keyMatch = findKeyCaseInsensitive(o, k)
            if (keyMatch != null && !o.isNull(keyMatch)) {
                val raw = o.opt(keyMatch)?.toString()?.trim().orEmpty()
                if (raw.isNotBlank() && !raw.equals("null", ignoreCase = true)) {
                    return raw
                }
            }
        }
        return ""
    }

    private fun optLong(o: JSONObject, vararg keys: String): Long? {
        keys.forEach { k ->
            val keyMatch = findKeyCaseInsensitive(o, k)
            if (keyMatch != null && !o.isNull(keyMatch)) {
                val v = o.opt(keyMatch)
                when (v) {
                    is Number -> return v.toLong()
                    is String -> v.trim().toLongOrNull()?.let { return it }
                }
            }
        }
        return null
    }

    private fun optDouble(o: JSONObject, vararg keys: String): Double? {
        keys.forEach { k ->
            val keyMatch = findKeyCaseInsensitive(o, k)
            if (keyMatch != null && !o.isNull(keyMatch)) {
                val v = o.opt(keyMatch)
                when (v) {
                    is Number -> return v.toDouble()
                    is String -> parseFlexibleDouble(v)?.let { return it }
                }
            }
        }
        return null
    }

    private fun optBool(o: JSONObject, vararg keys: String, default: Boolean): Boolean {
        keys.forEach { k ->
            val keyMatch = findKeyCaseInsensitive(o, k)
            if (keyMatch != null && !o.isNull(keyMatch)) {
                val v = o.opt(keyMatch)
                when (v) {
                    is Boolean -> return v
                    is Number -> return v.toInt() != 0
                    is String -> {
                        val s = v.trim().lowercase(Locale.US)
                        if (s == "true" || s == "1" || s == "ya" || s == "yes") return true
                        if (s == "false" || s == "0" || s == "tidak" || s == "no") return false
                    }
                }
            }
        }
        return default
    }

    private fun optDateMillis(o: JSONObject, vararg keys: String): Long? {
        keys.forEach { k ->
            val keyMatch = findKeyCaseInsensitive(o, k)
            if (keyMatch != null && !o.isNull(keyMatch)) {
                val v = o.opt(keyMatch)
                when (v) {
                    is Number -> {
                        val num = v.toLong()
                        if (num > 0L) return if (num < 10_000_000_000L) num * 1000L else num
                    }
                    is String -> {
                        val s = v.trim()
                        val asNum = s.toLongOrNull()
                        if (asNum != null && asNum > 0L) {
                            return if (asNum < 10_000_000_000L) asNum * 1000L else asNum
                        }
                        dateFormats.forEach { pattern ->
                            runCatching {
                                SimpleDateFormat(pattern, Locale.US).parse(s)?.time
                            }.getOrNull()?.let { return it }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun findKeyCaseInsensitive(o: JSONObject, target: String): String? {
        if (o.has(target)) return target
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (k.equals(target, ignoreCase = true)) return k
        }
        return null
    }

    private fun parseFlexibleDouble(raw: String): Double? {
        var s = raw.trim()
            .replace("Rp", "", ignoreCase = true)
            .replace("IDR", "", ignoreCase = true)
            .replace(" ", "")
        if (s.isBlank()) return null
        // Indonesian thousands separator e.g. 15.000 or 1.250.000
        if (Regex("^-?\\d{1,3}(\\.\\d{3})+$").matches(s)) {
            s = s.replace(".", "")
        } else if (s.contains(",") && !s.contains(".")) {
            s = s.replace(",", ".")
        }
        return s.toDoubleOrNull()
    }

    private fun isZipHeader(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun isSqliteHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 16) return false
        val magic = bytes.copyOfRange(0, 15).toString(StandardCharsets.US_ASCII)
        return magic == "SQLite format 3"
    }

    private fun isSqliteFile(file: File): Boolean {
        if (!file.isFile || file.length() < 16L) return false
        val header = ByteArray(16)
        file.inputStream().use { it.read(header) }
        return isSqliteHeader(header)
    }

    private fun String.stripBom(): String =
        if (startsWith("\uFEFF")) substring(1) else this

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                val n = cursor.getString(idx)
                if (!n.isNullOrBlank()) return n
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "backup_kasgo"
    }
}
