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

    private class TableIdResolver {
        private val map = linkedMapOf<String, Long>()
        private var nextId = 1L

        fun register(rawId: String?): Long {
            val clean = rawId?.trim().orEmpty()
            if (clean.isBlank()) return nextId++
            clean.toLongOrNull()?.takeIf { it > 0L }?.let { num ->
                map.putIfAbsent(clean, num)
                if (num >= nextId) nextId = num + 1L
                return num
            }
            return map.getOrPut(clean) { nextId++ }
        }

        fun lookup(rawId: String?): Long? {
            val clean = rawId?.trim().orEmpty()
            if (clean.isBlank()) return null
            return map[clean] ?: clean.toLongOrNull()
        }
    }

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

        if (innerTables != null) {
            (root.optJSONObject("manifest") ?: root.optJSONObject("meta") ?: root.optJSONObject("metadata"))?.let(manifestOut)
        } else {
            (root.optJSONObject("manifest") ?: root.optJSONObject("meta") ?: root.optJSONObject("metadata"))?.let(manifestOut)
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
        val tableRoles = linkedMapOf<String, String>()

        val catIds = TableIdResolver()
        val prodIds = TableIdResolver()
        val custIds = TableIdResolver()
        val supIds = TableIdResolver()
        val cashIds = TableIdResolver()
        val saleIds = TableIdResolver()
        val purIds = TableIdResolver()

        val categories = pickRows(
            rawTables, tableRoles, "Kategori",
            "categories", "category", "kategori", "kategori_barang", "kategori_produk", "product_categories", "item_categories"
        ).map { o ->
            val rawId = optRawId(o, "id", "categoryId", "idKategori")
            CategoryEntity(
                id = catIds.register(rawId),
                name = optStr(o, "name", "nama", "namaKategori", "categoryName", "title").ifBlank { "Umum" },
                icon = optStr(o, "icon", "ikon").ifBlank { "tag" }
            )
        }
        val categoryNameById = categories.associate { it.id to it.name }

        val products = pickRows(
            rawTables, tableRoles, "Produk",
            "products", "product", "barang", "items", "item", "produk", "master_barang", "dt_barang",
            "goods", "menus", "menu", "daftar_barang", "stok_barang", "ppob_products", "digital_products"
        ).mapIndexed { idx, o ->
            val rawProdId = optRawId(o, "id", "productId", "idBarang", "sku")
            val rawCatId = optRawId(o, "categoryId", "idKategori")
            val resolvedCatId = catIds.lookup(rawCatId)
            val catName = optStr(o, "category", "kategori", "categoryName", "namaKategori")
                .ifBlank { resolvedCatId?.let { categoryNameById[it] }.orEmpty() }
                .ifBlank { "Umum" }
            val typeRaw = optStr(o, "productType", "tipe", "jenis", "type")
            val productType = when {
                typeRaw.contains("TRANSFER", true) || typeRaw.contains("TARIK", true) || typeRaw.contains("BRILINK", true) -> "TRANSFER"
                typeRaw.contains("DIGITAL", true) || typeRaw.contains("PPOB", true) || typeRaw.contains("JASA", true) -> "DIGITAL"
                else -> "FISIK"
            }
            ProductEntity(
                id = prodIds.register(rawProdId),
                barcode = optStr(o, "barcode", "kode", "kodeBarcode", "sku", "code"),
                name = optStr(o, "name", "nama", "namaBarang", "productName", "title", "itemName").ifBlank { "Produk #${idx + 1}" },
                category = catName,
                baseUnit = optStr(o, "baseUnit", "unit", "satuan").ifBlank { "pcs" },
                purchasePrice = optDouble(o, "purchasePrice", "hargaBeli", "hargaModal", "modal", "cost", "hpp", "buyPrice", "beli") ?: 0.0,
                sellingPrice = optDouble(o, "sellingPrice", "hargaJual", "price", "harga", "sellPrice", "jual") ?: 0.0,
                stock = optDouble(o, "stock", "stok", "qty", "jumlahStok", "quantity") ?: 0.0,
                minStock = optDouble(o, "minStock", "stokMinimal") ?: 5.0,
                brand = optStr(o, "brand", "merek", "merk"),
                isActive = optBool(o, "isActive", "aktif", default = true),
                productType = productType,
                isUnlimitedStock = optBool(o, "isUnlimitedStock", "unlimitedStock", default = false),
                isFlexiblePrice = optBool(o, "isFlexiblePrice", default = false),
                hasNoStock = optBool(o, "hasNoStock", "tanpaStok", default = false),
                allowDecimalQty = optBool(o, "allowDecimalQty", "desimal", default = false)
            )
        }
        val productById = products.associateBy { it.id }

        val customers = pickRows(
            rawTables, tableRoles, "Pelanggan",
            "customers", "customer", "pelanggan", "member", "members", "pembeli"
        ).mapIndexed { idx, o ->
            CustomerEntity(
                id = custIds.register(optRawId(o, "id", "customerId", "idPelanggan")),
                name = optStr(o, "name", "nama", "namaPelanggan").ifBlank { "Pelanggan #${idx + 1}" },
                phone = optStr(o, "phone", "noHp", "telepon", "hp", "whatsapp"),
                address = optStr(o, "address", "alamat"),
                notes = optStr(o, "notes", "catatan", "keterangan"),
                totalReceivable = optDouble(o, "totalReceivable", "piutang", "kasbon", "utang", "receivable") ?: 0.0,
                depositBalance = optDouble(o, "depositBalance", "saldoDeposit", "deposit") ?: 0.0,
                loyaltyPoints = (optDouble(o, "loyaltyPoints", "poin", "points") ?: 0.0).toInt()
            )
        }

        val suppliers = pickRows(
            rawTables, tableRoles, "Pemasok",
            "suppliers", "supplier", "pemasok", "distributor", "vendor", "vendors"
        ).mapIndexed { idx, o ->
            SupplierEntity(
                id = supIds.register(optRawId(o, "id", "supplierId", "idPemasok")),
                name = optStr(o, "name", "nama", "namaPemasok", "namaSupplier").ifBlank { "Pemasok #${idx + 1}" },
                phone = optStr(o, "phone", "noHp", "telepon", "hp"),
                address = optStr(o, "address", "alamat"),
                notes = optStr(o, "notes", "catatan", "keterangan"),
                totalDebt = optDouble(o, "totalDebt", "utang", "hutang", "debt") ?: 0.0
            )
        }

        val cashAccounts = pickRows(
            rawTables, tableRoles, "Akun Kas",
            "cash_accounts", "cash_account", "kas", "akun_kas", "wallets", "wallet", "dompet", "rekening", "accounts", "saldo_kas"
        ).mapIndexed { idx, o ->
            CashAccountEntity(
                id = cashIds.register(optRawId(o, "id", "cashAccountId", "accountId", "idKas")),
                accountName = optStr(o, "accountName", "name", "nama", "namaKas", "walletName").ifBlank { "Kas #${idx + 1}" },
                balance = optDouble(o, "balance", "saldo", "nominal", "amount") ?: 0.0,
                accountType = optStr(o, "accountType", "type", "tipe").ifBlank { "CASH" },
                isActive = optBool(o, "isActive", "aktif", default = true),
                notes = optStr(o, "notes", "catatan", "keterangan"),
                isDefault = optBool(o, "isDefault", default = idx == 0)
            )
        }

        val rawSalesRows = pickRows(
            rawTables, tableRoles, "Penjualan / Transaksi",
            "sales", "sale", "penjualan", "transaksi", "transaction", "transactions", "nota",
            "orders", "order", "header_transaksi", "trx", "riwayat_transaksi", "riwayat_penjualan",
            "sales_history", "kasir_transaksi", "pos_transactions", "invoices"
        )
        val rawExpensesFromTransactions = mutableListOf<ExpenseEntity>()
        val rawIncomesFromTransactions = mutableListOf<IncomeEntity>()
        val embeddedSaleItems = mutableListOf<SaleItemEntity>()
        val saleIdByInvoice = linkedMapOf<String, Long>()
        val saleDirectCosts = linkedMapOf<Long, Double>()
        val saleDirectProfits = linkedMapOf<Long, Double>()

        val parsedSalesHeader = mutableListOf<SaleEntity>()
        rawSalesRows.forEachIndexed { idx, o ->
            val trxKind = optStr(o, "transactionType", "trxType", "jenisTransaksi", "flowType", "cashFlowType", "categoryType")
                .uppercase(Locale.US)
            if (trxKind == "EXPENSE" || trxKind == "PENGELUARAN" || trxKind == "OUT" || trxKind == "KELUAR") {
                val amt = optDouble(o, "amount", "finalAmount", "total", "nominal", "jumlah", "totalBayar") ?: 0.0
                if (amt > 0.0) {
                    rawExpensesFromTransactions.add(
                        ExpenseEntity(
                            id = idx + 1L,
                            category = optStr(o, "category", "kategori", "title", "name", "notes").ifBlank { "Operasional" },
                            amount = amt,
                            date = optDateMillis(o, "date", "tanggal", "tgl", "createdAt", "timestamp", "waktu") ?: System.currentTimeMillis(),
                            notes = optStr(o, "notes", "catatan", "keterangan"),
                            paymentSource = optStr(o, "paymentMethod", "sumberKas").ifBlank { "Kas Toko" }
                        )
                    )
                }
                return@forEachIndexed
            } else if (trxKind == "INCOME" || trxKind == "PEMASUKAN" || trxKind == "IN" || trxKind == "MASUK") {
                val amt = optDouble(o, "amount", "finalAmount", "total", "nominal", "jumlah", "totalBayar") ?: 0.0
                if (amt > 0.0) {
                    rawIncomesFromTransactions.add(
                        IncomeEntity(
                            id = idx + 1L,
                            source = optStr(o, "source", "sumber", "category", "kategori", "notes").ifBlank { "Pemasukan" },
                            amount = amt,
                            date = optDateMillis(o, "date", "tanggal", "tgl", "createdAt", "timestamp", "waktu") ?: System.currentTimeMillis(),
                            notes = optStr(o, "notes", "catatan", "keterangan")
                        )
                    )
                }
                return@forEachIndexed
            }

            val rawSaleId = optRawId(o, "id", "saleId", "transactionId", "idTransaksi", "trxId", "orderId")
            val saleId = saleIds.register(rawSaleId)
            val invoice = optStr(
                o, "invoiceNumber", "invoice", "noNota", "noFaktur", "kodeTransaksi",
                "receiptNumber", "trxCode", "orderCode", "nota"
            ).ifBlank { "KG-${idx + 1}" }
            saleIdByInvoice[invoice.lowercase(Locale.US)] = saleId

            val rawSubtotal = optDouble(
                o, "subtotal", "subTotal", "totalKotor", "bruto", "grossAmount",
                "grossTotal", "totalSebelumDiskon", "totalItem", "itemsTotal"
            )
            val rawFinal = optDouble(
                o,
                "finalAmount", "total", "grandTotal", "totalBayar", "totalAmount", "netTotal",
                "netAmount", "totalPrice", "totalHarga", "totalBelanja", "totalTagihan",
                "totalTransaksi", "totalPenjualan", "totalPembayaran", "totalNominal",
                "hargaTotal", "jumlahTotal", "amount", "nominal", "billAmount", "totalBiaya",
                "dibayarTotal", "revenue", "omzet"
            )
            val discount = optDouble(o, "discount", "diskon", "potongan", "totalDiscount", "discountAmount") ?: 0.0
            val promoDiscount = optDouble(o, "promoDiscount", "diskonPromo") ?: 0.0
            val storeAdmin = optDouble(o, "storeAdminFee", "adminToko", "biayaAdmin", "adminFee", "feeAdmin", "jasa") ?: 0.0
            val providerAdmin = optDouble(o, "providerAdminFee", "adminProvider", "biayaProvider") ?: 0.0
            val agentComm = optDouble(o, "agentCommission", "komisi", "komisiAgen") ?: 0.0
            val tax = optDouble(o, "tax", "pajak", "ppn") ?: 0.0
            val shipping = optDouble(o, "shippingCost", "ongkir", "shipping") ?: 0.0
            val additional = optDouble(o, "additionalFee", "biayaLain", "serviceFee") ?: 0.0
            val amountPaid = optDouble(o, "amountPaid", "bayar", "dibayar", "uangBayar", "payAmount", "paidAmount", "cashPaid")
            val changeAmt = optDouble(o, "changeAmount", "kembalian", "kembali", "change") ?: 0.0

            val computedFinal = rawFinal ?: rawSubtotal?.let {
                (it + storeAdmin + tax + shipping + additional - discount - promoDiscount).coerceAtLeast(0.0)
            } ?: amountPaid?.let { (it - changeAmt).coerceAtLeast(0.0) } ?: 0.0
            val computedSubtotal = rawSubtotal
                ?: (computedFinal + discount + promoDiscount - storeAdmin - tax - shipping - additional).coerceAtLeast(0.0)

            optDouble(o, "totalCost", "totalModal", "modal", "hpp", "totalHpp", "cogs", "cost", "hargaModal", "totalBeli")
                ?.takeIf { it > 0.0 }?.let { saleDirectCosts[saleId] = it }
            optDouble(o, "totalProfit", "profit", "laba", "untung", "netProfit", "keuntungan", "margin")
                ?.let { saleDirectProfits[saleId] = it }

            val statusRaw = optStr(o, "status", "statusTransaksi").ifBlank { "COMPLETED" }.uppercase(Locale.US)
            val normalizedStatus = when {
                statusRaw.contains("CANCEL") || statusRaw.contains("BATAL") || statusRaw.contains("VOID") -> "CANCELLED"
                statusRaw.contains("REFUND") || statusRaw.contains("RETUR") -> "REFUNDED"
                else -> "COMPLETED"
            }

            // Parse nested items array or JSON-string column inside the sale row itself
            val nestedArr = optNestedArray(
                o, "items", "saleItems", "transactionItems", "details", "detail", "products",
                "cart", "cartItems", "orderItems", "lineItems", "itemsJson", "detailsJson", "cartJson"
            )
            if (nestedArr != null) {
                for (j in 0 until nestedArr.length()) {
                    nestedArr.optJSONObject(j)?.let { itemObj ->
                        embeddedSaleItems.add(
                            parseSaleItemObject(
                                o = itemObj,
                                fallbackIndex = embeddedSaleItems.size,
                                resolvedSaleId = saleId,
                                prodIds = prodIds,
                                productById = productById
                            )
                        )
                    }
                }
            }

            parsedSalesHeader.add(
                SaleEntity(
                    id = saleId,
                    invoiceNumber = invoice,
                    date = optDateMillis(
                        o, "date", "tanggal", "tgl", "tglTransaksi", "tanggalTransaksi",
                        "createdAt", "timestamp", "waktu", "waktuTransaksi", "trxDate", "saleDate", "transactionDate"
                    ) ?: System.currentTimeMillis(),
                    cashierName = optStr(o, "cashierName", "kasir", "namaKasir", "cashier", "userName").ifBlank { "Kasir" },
                    customerId = custIds.lookup(optRawId(o, "customerId", "idPelanggan")),
                    customerName = optStr(o, "customerName", "pelanggan", "namaPelanggan").ifBlank { "Pelanggan Umum" },
                    subtotal = computedSubtotal,
                    discount = discount,
                    tax = tax,
                    finalAmount = computedFinal,
                    paymentMethod = optStr(o, "paymentMethod", "metodeBayar", "pembayaran", "payment", "metode").ifBlank { "TUNAI" },
                    amountPaid = amountPaid ?: computedFinal,
                    changeAmount = changeAmt,
                    status = normalizedStatus,
                    notes = optStr(o, "notes", "catatan", "keterangan"),
                    storeAdminFee = storeAdmin,
                    providerAdminFee = providerAdmin,
                    agentCommission = agentComm,
                    cashAccountId = cashIds.lookup(optRawId(o, "cashAccountId", "kasId", "accountId")),
                    shippingCost = shipping,
                    additionalFee = additional,
                    promoDiscount = promoDiscount
                )
            )
        }

        val tableSaleItems = pickRows(
            rawTables, tableRoles, "Detail Penjualan",
            "sale_items", "sale_item", "detail_penjualan", "penjualan_detail", "transaction_items",
            "transaction_item", "transaksi_detail", "detail_transaksi", "items_penjualan",
            "order_items", "order_item", "cart_items", "trx_items", "trx_detail", "invoice_items"
        ).mapIndexed { idx, o ->
            val rawFkSale = optRawId(o, "saleId", "transactionId", "idTransaksi", "penjualanId", "trxId", "orderId")
            val fkInvoice = optStr(o, "invoiceNumber", "invoice", "noNota", "kodeTransaksi").lowercase(Locale.US)
            val resolvedSaleId = saleIds.lookup(rawFkSale) ?: saleIdByInvoice[fkInvoice] ?: 0L
            parseSaleItemObject(
                o = o,
                fallbackIndex = idx,
                resolvedSaleId = resolvedSaleId,
                prodIds = prodIds,
                productById = productById
            )
        }
        val salesWithTableItems = tableSaleItems.map { it.saleId }.toSet()
        val allSaleItems = tableSaleItems + embeddedSaleItems.filter { it.saleId !in salesWithTableItems }

        // Fallback: if sale header had 0 amount/subtotal but linked saleItems have revenue, sum from saleItems!
        val itemsBySaleId = allSaleItems.groupBy { it.saleId }
        val sales = parsedSalesHeader.map { sale ->
            if (sale.finalAmount > 0.0 || sale.subtotal > 0.0) {
                sale
            } else {
                val items = itemsBySaleId[sale.id].orEmpty()
                val itemsSum = items.sumOf { if (it.subtotal > 0.0) it.subtotal else it.unitPrice * it.quantity }
                val itemsAdmin = items.sumOf { it.storeAdminFee }
                val itemsProv = items.sumOf { it.providerAdminFee }
                val itemsAgent = items.sumOf { it.agentCommission }
                if (itemsSum > 0.0 || itemsAdmin > 0.0) {
                    val effStoreAdmin = if (sale.storeAdminFee > 0.0) sale.storeAdminFee else itemsAdmin
                    val effProvAdmin = if (sale.providerAdminFee > 0.0) sale.providerAdminFee else itemsProv
                    val effAgentComm = if (sale.agentCommission > 0.0) sale.agentCommission else itemsAgent
                    val effFinal = (itemsSum + effStoreAdmin + sale.tax + sale.shippingCost + sale.additionalFee - sale.discount - sale.promoDiscount)
                        .coerceAtLeast(0.0)
                    sale.copy(
                        subtotal = itemsSum,
                        finalAmount = effFinal,
                        storeAdminFee = effStoreAdmin,
                        providerAdminFee = effProvAdmin,
                        agentCommission = effAgentComm
                    )
                } else {
                    sale
                }
            }
        }

        val embeddedPurchaseItems = mutableListOf<PurchaseItemEntity>()
        val purchaseIdByInvoice = linkedMapOf<String, Long>()
        val parsedPurchasesHeader = pickRows(
            rawTables, tableRoles, "Pembelian / Kulakan",
            "purchases", "purchase", "pembelian", "kulakan", "restock", "stock_in", "barang_masuk", "po", "purchase_orders", "belanja_stok"
        ).mapIndexed { idx, o ->
            val purId = purIds.register(optRawId(o, "id", "purchaseId", "idPembelian"))
            val invoice = optStr(o, "invoiceNumber", "noFaktur", "invoice", "noNota").ifBlank { "PO-${idx + 1}" }
            purchaseIdByInvoice[invoice.lowercase(Locale.US)] = purId
            val subtotal = optDouble(o, "subtotal", "subTotal") ?: 0.0
            val finalAmt = optDouble(o, "finalAmount", "total", "grandTotal", "totalBayar", "totalHarga", "amount", "nominal") ?: subtotal

            val nestedArr = optNestedArray(o, "items", "purchaseItems", "details", "detail", "products")
            if (nestedArr != null) {
                for (j in 0 until nestedArr.length()) {
                    nestedArr.optJSONObject(j)?.let { itemObj ->
                        val qty = optDouble(itemObj, "quantity", "qty", "jumlah") ?: 1.0
                        val cost = optDouble(itemObj, "purchasePrice", "hargaBeli", "harga", "modal", "cost") ?: 0.0
                        embeddedPurchaseItems.add(
                            PurchaseItemEntity(
                                id = embeddedPurchaseItems.size + 1L,
                                purchaseId = purId,
                                productId = prodIds.lookup(optRawId(itemObj, "productId", "barangId")) ?: 0L,
                                productName = optStr(itemObj, "productName", "namaBarang", "name").ifBlank { "Barang" },
                                quantity = qty,
                                unit = optStr(itemObj, "unit", "satuan").ifBlank { "pcs" },
                                purchasePrice = cost,
                                subtotal = optDouble(itemObj, "subtotal", "total") ?: (qty * cost)
                            )
                        )
                    }
                }
            }

            PurchaseEntity(
                id = purId,
                invoiceNumber = invoice,
                date = optDateMillis(o, "date", "tanggal", "createdAt", "timestamp") ?: System.currentTimeMillis(),
                supplierId = supIds.lookup(optRawId(o, "supplierId", "idPemasok")),
                supplierName = optStr(o, "supplierName", "namaSupplier", "pemasok").ifBlank { "Pemasok Umum" },
                subtotal = if (subtotal > 0.0) subtotal else finalAmt,
                discount = optDouble(o, "discount", "diskon") ?: 0.0,
                additionalCost = optDouble(o, "additionalCost", "biayaLain", "ongkir") ?: 0.0,
                finalAmount = finalAmt,
                paymentMethod = optStr(o, "paymentMethod", "metodeBayar").ifBlank { "TUNAI" },
                paymentStatus = optStr(o, "paymentStatus", "statusBayar").ifBlank { "LUNAS" },
                status = optStr(o, "status").ifBlank { "DITERIMA" },
                notes = optStr(o, "notes", "catatan", "keterangan")
            )
        }

        val tablePurchaseItems = pickRows(
            rawTables, tableRoles, "Detail Pembelian",
            "purchase_items", "purchase_item", "detail_pembelian", "pembelian_detail", "kulakan_detail", "detail_kulakan", "po_items"
        ).mapIndexed { idx, o ->
            val rawPurId = optRawId(o, "purchaseId", "pembelianId", "idPembelian")
            val fkInv = optStr(o, "invoiceNumber", "noFaktur").lowercase(Locale.US)
            val resolvedPurId = purIds.lookup(rawPurId) ?: purchaseIdByInvoice[fkInv] ?: 0L
            val qty = optDouble(o, "quantity", "qty", "jumlah") ?: 1.0
            val cost = optDouble(o, "purchasePrice", "hargaBeli", "harga", "modal", "cost") ?: 0.0
            PurchaseItemEntity(
                id = optLong(o, "id") ?: (idx + 1L),
                purchaseId = resolvedPurId,
                productId = prodIds.lookup(optRawId(o, "productId", "barangId", "idBarang")) ?: 0L,
                productName = optStr(o, "productName", "namaBarang", "name").ifBlank { "Barang" },
                quantity = qty,
                unit = optStr(o, "unit", "satuan").ifBlank { "pcs" },
                purchasePrice = cost,
                subtotal = optDouble(o, "subtotal", "total") ?: (qty * cost)
            )
        }
        val purchaseItems = if (tablePurchaseItems.isNotEmpty()) tablePurchaseItems else embeddedPurchaseItems
        val purItemsById = purchaseItems.groupBy { it.purchaseId }
        val purchases = parsedPurchasesHeader.map { p ->
            if (p.finalAmount > 0.0) p else {
                val sum = purItemsById[p.id].orEmpty().sumOf { it.subtotal }
                if (sum > 0.0) p.copy(subtotal = sum, finalAmount = (sum + p.additionalCost - p.discount).coerceAtLeast(0.0)) else p
            }
        }

        val directExpenses = pickRows(
            rawTables, tableRoles, "Pengeluaran",
            "expenses", "expense", "pengeluaran", "biaya", "biaya_operasional", "operasional",
            "kas_keluar", "uang_keluar", "expense_transactions", "pengeluaran_toko"
        ).mapIndexed { idx, o ->
            ExpenseEntity(
                id = optLong(o, "id") ?: (idx + 1L),
                category = optStr(o, "category", "kategori", "nama", "name", "judul", "title", "keperluan").ifBlank { "Operasional" },
                amount = optDouble(o, "amount", "jumlah", "nominal", "total", "biaya", "nilai", "keluar", "expense") ?: 0.0,
                date = optDateMillis(o, "date", "tanggal", "tgl", "createdAt", "timestamp") ?: System.currentTimeMillis(),
                notes = optStr(o, "notes", "catatan", "keterangan", "deskripsi"),
                paymentSource = optStr(o, "paymentSource", "sumberKas", "metode").ifBlank { "Kas Toko" },
                recordedBy = optStr(o, "recordedBy", "oleh", "user").ifBlank { "Admin" }
            )
        }

        val directIncomes = pickRows(
            rawTables, tableRoles, "Pemasukan Lain",
            "incomes", "income", "pendapatan", "pemasukan", "pemasukan_lain", "pendapatan_lain",
            "kas_masuk", "uang_masuk", "other_incomes", "income_transactions"
        ).mapIndexed { idx, o ->
            IncomeEntity(
                id = optLong(o, "id") ?: (idx + 1L),
                source = optStr(o, "source", "sumber", "kategori", "category", "nama", "name", "judul").ifBlank { "Lainnya" },
                amount = optDouble(o, "amount", "jumlah", "nominal", "total", "nilai", "masuk", "income") ?: 0.0,
                date = optDateMillis(o, "date", "tanggal", "tgl", "createdAt", "timestamp") ?: System.currentTimeMillis(),
                notes = optStr(o, "notes", "catatan", "keterangan"),
                recordedBy = optStr(o, "recordedBy", "oleh", "user").ifBlank { "Admin" }
            )
        }

        // Also inspect unified cash-flow / ledger / mutation tables for expenses & non-sale incomes
        val flowExpenses = mutableListOf<ExpenseEntity>()
        val flowIncomes = mutableListOf<IncomeEntity>()
        val cashFlowRows = pickRows(
            rawTables, tableRoles, "Arus Kas / Mutasi",
            "cash_flows", "cash_flow", "arus_kas", "keuangan", "cashbook", "buku_kas",
            "cash_mutations", "mutasi_kas", "finance_records", "ledger", "transactions_log"
        )
        cashFlowRows.forEachIndexed { idx, o ->
            val typeStr = optStr(o, "type", "jenis", "flowType", "mutationType", "direction", "kategoriKas").uppercase(Locale.US)
            val noteStr = optStr(o, "notes", "catatan", "keterangan", "description", "title", "name")
            val dateVal = optDateMillis(o, "date", "tanggal", "createdAt", "timestamp") ?: System.currentTimeMillis()
            val outAmt = optDouble(o, "keluar", "credit", "kredit", "expense")
            val inAmt = optDouble(o, "masuk", "debit", "debet", "income")
            val signedAmt = optDouble(o, "amount", "nominal", "jumlah", "total", "nilai")

            when {
                outAmt != null && outAmt > 0.0 -> {
                    flowExpenses.add(
                        ExpenseEntity(
                            id = 10000L + idx,
                            category = optStr(o, "category", "kategori", "title").ifBlank { "Arus Kas Keluar" },
                            amount = outAmt,
                            date = dateVal,
                            notes = noteStr
                        )
                    )
                }
                inAmt != null && inAmt > 0.0 && !typeStr.contains("SALE") && !typeStr.contains("PENJUALAN") -> {
                    flowIncomes.add(
                        IncomeEntity(
                            id = 10000L + idx,
                            source = optStr(o, "source", "category", "kategori", "title").ifBlank { "Arus Kas Masuk" },
                            amount = inAmt,
                            date = dateVal,
                            notes = noteStr
                        )
                    )
                }
                signedAmt != null && signedAmt != 0.0 -> {
                    if (typeStr.contains("EXPENSE") || typeStr.contains("OUT") || typeStr.contains("KELUAR") ||
                        typeStr.contains("PENGELUARAN") || typeStr.contains("BIAYA") || signedAmt < 0.0
                    ) {
                        if (!typeStr.contains("PURCHASE") && !typeStr.contains("PEMBELIAN") && !typeStr.contains("TRANSFER")) {
                            flowExpenses.add(
                                ExpenseEntity(
                                    id = 10000L + idx,
                                    category = optStr(o, "category", "kategori", "title").ifBlank { "Pengeluaran Kas" },
                                    amount = kotlin.math.abs(signedAmt),
                                    date = dateVal,
                                    notes = noteStr
                                )
                            )
                        }
                    } else if ((typeStr.contains("INCOME") || typeStr.contains("MASUK") || typeStr.contains("PEMASUKAN") ||
                            typeStr.contains("PENDAPATAN") || typeStr.contains("FEE")) &&
                        !typeStr.contains("SALE") && !typeStr.contains("PENJUALAN")
                    ) {
                        flowIncomes.add(
                            IncomeEntity(
                                id = 10000L + idx,
                                source = optStr(o, "source", "category", "kategori", "title").ifBlank { "Pemasukan Kas" },
                                amount = kotlin.math.abs(signedAmt),
                                date = dateVal,
                                notes = noteStr
                            )
                        )
                    }
                }
            }
        }

        val expenses = (directExpenses + rawExpensesFromTransactions + flowExpenses).filter { it.amount > 0.0 }
        val incomes = (directIncomes + rawIncomesFromTransactions + flowIncomes).filter { it.amount > 0.0 }

        val cashTransfers = pickRows(
            rawTables, tableRoles, "Transfer Kas",
            "cash_transfers", "transfer_kas", "mutasi_transfer"
        ).mapIndexed { idx, o ->
            CashTransferEntity(
                id = optLong(o, "id") ?: (idx + 1L),
                fromAccountId = cashIds.lookup(optRawId(o, "fromAccountId", "dariKasId")) ?: 0L,
                fromAccountName = optStr(o, "fromAccountName", "dariKas").ifBlank { "Kas Asal" },
                toAccountId = cashIds.lookup(optRawId(o, "toAccountId", "keKasId")) ?: 0L,
                toAccountName = optStr(o, "toAccountName", "keKas").ifBlank { "Kas Tujuan" },
                amount = optDouble(o, "amount", "jumlah", "nominal") ?: 0.0,
                notes = optStr(o, "notes", "catatan", "keterangan"),
                date = optDateMillis(o, "date", "tanggal", "createdAt") ?: System.currentTimeMillis()
            )
        }

        val debtPayments = pickRows(
            rawTables, tableRoles, "Pembayaran Utang/Piutang",
            "debt_payments", "pembayaran_utang", "bayar_utang", "bayar_piutang", "kasbon_payments"
        ).mapIndexed { idx, o ->
            DebtPaymentEntity(
                id = optLong(o, "id") ?: (idx + 1L),
                type = optStr(o, "type", "tipe", "jenis").ifBlank { "PIUTANG_PELANGGAN" },
                referenceInvoice = optStr(o, "referenceInvoice", "noNota"),
                partyId = optLong(o, "partyId"),
                partyName = optStr(o, "partyName", "nama").ifBlank { "-" },
                amount = optDouble(o, "amount", "jumlah", "nominal") ?: 0.0,
                date = optDateMillis(o, "date", "tanggal", "createdAt") ?: System.currentTimeMillis(),
                paymentMethod = optStr(o, "paymentMethod", "metodeBayar").ifBlank { "TUNAI" },
                notes = optStr(o, "notes", "catatan")
            )
        }

        val storeRow = pickRows(
            rawTables, tableRoles, "Profil Toko",
            "store_profiles", "store_profile", "toko", "profile", "store", "stores", "shop", "outlet", "business"
        ).firstOrNull()
        val storeProfile = storeRow?.let { o ->
            StoreProfileEntity(
                id = optLong(o, "id") ?: 1L,
                name = optStr(o, "name", "nama", "namaToko", "storeName", "shopName", "businessName").ifBlank { "Toko KasGo" },
                address = optStr(o, "address", "alamat"),
                phone = optStr(o, "phone", "noHp", "telepon", "hp"),
                businessType = optStr(o, "businessType", "tipeUsaha").ifBlank { "keduanya" },
                receiptFooter = optStr(o, "receiptFooter", "footerStruk").ifBlank { "Terima kasih!" }
            )
        }

        val tableDiagnostics = rawTables.entries
            .sortedByDescending { it.value.size }
            .map { (tableName, rows) ->
                val cols = linkedSetOf<String>()
                rows.take(5).forEach { row ->
                    val it = row.keys()
                    while (it.hasNext()) cols.add(it.next())
                }
                val firstRow = rows.firstOrNull()
                val preview = if (firstRow != null) {
                    cols.take(10).joinToString(" | ") { col ->
                        val v = firstRow.opt(col)?.toString()?.take(36) ?: "null"
                        "$col=$v"
                    }
                } else "(tabel kosong)"
                KasGoTableDiagnostic(
                    tableName = tableName,
                    mappedRole = tableRoles[tableName] ?: "Tabel Lainnya",
                    rowCount = rows.size,
                    columns = cols.toList(),
                    sampleRowPreview = preview
                )
            }

        val appVersion = manifest?.let { optStr(it, "appVersion", "version") }.orEmpty()
        val storeHint = manifest?.let { optStr(it, "storeName", "storeNameHint", "toko", "shopName") }.orEmpty()
        val createdAt = manifest?.let { optDateMillis(it, "createdAtMillis", "createdAt", "timestamp", "exportedAt") } ?: 0L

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
            saleItems = allSaleItems,
            purchases = purchases,
            purchaseItems = purchaseItems,
            expenses = expenses,
            incomes = incomes,
            cashAccounts = cashAccounts,
            cashTransfers = cashTransfers,
            customers = customers,
            suppliers = suppliers,
            debtPayments = debtPayments,
            rawTableCounts = rawCounts,
            tableDiagnostics = tableDiagnostics,
            saleDirectCosts = saleDirectCosts,
            saleDirectProfits = saleDirectProfits
        )
    }

    private fun parseSaleItemObject(
        o: JSONObject,
        fallbackIndex: Int,
        resolvedSaleId: Long,
        prodIds: TableIdResolver,
        productById: Map<Long, ProductEntity>
    ): SaleItemEntity {
        val rawProdId = optRawId(o, "productId", "barangId", "idBarang", "itemId")
        val pId = prodIds.lookup(rawProdId) ?: 0L
        val matchedProd = productById[pId]
        val qty = optDouble(o, "quantity", "qty", "jumlah", "count") ?: 1.0
        val unitPrice = optDouble(o, "unitPrice", "hargaJual", "harga", "price", "sellPrice", "hargaSatuan")
            ?: matchedProd?.sellingPrice ?: 0.0
        val rawSub = optDouble(o, "subtotal", "total", "totalHarga", "lineTotal", "amount", "netTotal")
        val subtotal = if (rawSub != null && rawSub > 0.0) rawSub else (unitPrice * qty)
        val costSnap = optDouble(
            o, "purchasePriceSnapshot", "hargaBeli", "hargaModal", "modal", "cost", "costPrice", "hpp", "buyPrice"
        ) ?: matchedProd?.purchasePrice ?: 0.0
        return SaleItemEntity(
            id = optLong(o, "id") ?: (fallbackIndex + 1L),
            saleId = resolvedSaleId,
            productId = pId,
            productName = optStr(o, "productName", "namaBarang", "name", "itemName", "title")
                .ifBlank { matchedProd?.name ?: "Produk" },
            quantity = qty,
            unit = optStr(o, "unit", "satuan").ifBlank { matchedProd?.baseUnit ?: "pcs" },
            unitPrice = unitPrice,
            subtotal = subtotal,
            purchasePriceSnapshot = costSnap,
            variantName = optStr(o, "variantName", "varian"),
            serviceNominal = optDouble(o, "serviceNominal", "nominal"),
            storeAdminFee = optDouble(o, "storeAdminFee", "adminToko", "biayaAdmin", "adminFee") ?: 0.0,
            providerAdminFee = optDouble(o, "providerAdminFee", "adminProvider", "biayaProvider") ?: 0.0,
            agentCommission = optDouble(o, "agentCommission", "komisi", "komisiAgen") ?: 0.0
        )
    }

    private fun pickRows(
        tables: Map<String, List<JSONObject>>,
        roleRegistry: MutableMap<String, String>,
        roleLabel: String,
        vararg aliases: String
    ): List<JSONObject> {
        val merged = mutableListOf<JSONObject>()
        val normalizedMap = tables.entries.associateBy { normalizeKey(it.key) }
        val seenTables = mutableSetOf<String>()
        aliases.forEach { alias ->
            val entry = normalizedMap[normalizeKey(alias)]
            if (entry != null && seenTables.add(entry.key)) {
                roleRegistry[entry.key] = roleLabel
                merged.addAll(entry.value)
            }
        }
        return merged
    }

    private fun optRawId(o: JSONObject, vararg keys: String): String {
        keys.forEach { k ->
            val keyMatch = findKeyFlexible(o, k)
            if (keyMatch != null && !o.isNull(keyMatch)) {
                val raw = o.opt(keyMatch)?.toString()?.trim().orEmpty()
                if (raw.isNotBlank() && !raw.equals("null", ignoreCase = true)) {
                    return raw
                }
            }
        }
        return ""
    }

    private fun optNestedArray(o: JSONObject, vararg keys: String): JSONArray? {
        keys.forEach { k ->
            val keyMatch = findKeyFlexible(o, k)
            if (keyMatch != null && !o.isNull(keyMatch)) {
                o.optJSONArray(keyMatch)?.let { return it }
                val str = o.optString(keyMatch, "").trim()
                if (str.startsWith("[")) {
                    runCatching { return JSONArray(str) }
                }
            }
        }
        return null
    }

    private fun optStr(o: JSONObject, vararg keys: String): String {
        keys.forEach { k ->
            val keyMatch = findKeyFlexible(o, k)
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
            val keyMatch = findKeyFlexible(o, k)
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
            val keyMatch = findKeyFlexible(o, k)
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
            val keyMatch = findKeyFlexible(o, k)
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
            val keyMatch = findKeyFlexible(o, k)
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

    private fun normalizeKey(key: String): String =
        key.replace("_", "").replace("-", "").replace(" ", "").lowercase(Locale.US)

    private fun findKeyFlexible(o: JSONObject, target: String): String? {
        if (o.has(target)) return target
        val targetNorm = normalizeKey(target)
        val keys = o.keys()
        var normalizedMatch: String? = null
        while (keys.hasNext()) {
            val k = keys.next()
            if (k.equals(target, ignoreCase = true)) return k
            if (normalizedMatch == null && normalizeKey(k) == targetNorm) {
                normalizedMatch = k
            }
        }
        return normalizedMatch
    }

    internal fun parseFlexibleDouble(raw: String): Double? {
        var s = raw.trim()
            .replace("Rp", "", ignoreCase = true)
            .replace("IDR", "", ignoreCase = true)
            .replace(" ", "")
        if (s.isBlank()) return null
        return when {
            // Indonesian: 1.250.000,50 or 15.000,00
            Regex("^-?\\d{1,3}(\\.\\d{3})+,\\d+$").matches(s) ->
                s.replace(".", "").replace(",", ".").toDoubleOrNull()
            // US/International: 1,250,000.50 or 15,000.00
            Regex("^-?\\d{1,3}(,\\d{3})+\\.\\d+$").matches(s) ->
                s.replace(",", "").toDoubleOrNull()
            // Indonesian pure thousands: 15.000 or 1.250.000
            Regex("^-?\\d{1,3}(\\.\\d{3})+$").matches(s) ->
                s.replace(".", "").toDoubleOrNull()
            // US pure thousands: 15,000 or 1,250,000
            Regex("^-?\\d{1,3}(,\\d{3})+$").matches(s) ->
                s.replace(",", "").toDoubleOrNull()
            // Decimal comma without thousands separator: 12,5
            s.contains(",") && !s.contains(".") ->
                s.replace(",", ".").toDoubleOrNull()
            else -> s.toDoubleOrNull()
        }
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
