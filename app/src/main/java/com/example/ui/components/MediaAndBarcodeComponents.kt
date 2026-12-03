package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.entity.PrinterEntity
import com.example.data.entity.SaleEntity
import com.example.data.entity.StoreProfileEntity
import com.example.data.repository.CartItem
import androidx.compose.foundation.focusable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import android.os.SystemClock
import com.example.hardware.BarcodeInputSanitizer
import com.example.hardware.BluetoothSppScannerClient
import com.example.hardware.DetectedScannerDevice
import com.example.hardware.HardwareDeviceDiscovery
import com.example.hardware.ScannerFeedbackPlayer
import com.example.hardware.ScannerSettings
import com.example.hardware.ThermalPrinterEngine
import com.example.ui.theme.*
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

fun copyUriToInternalProductImage(context: Context, uri: Uri): String? {
    return try {
        val dir = File(context.filesDir, "product_images").apply {
            if (!exists()) mkdirs()
        }
        val destFile = File(dir, "prod_${UUID.randomUUID()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        } ?: return null
        if (destFile.exists() && destFile.length() > 0L) destFile.absolutePath else null
    } catch (_: Exception) {
        null
    }
}

@Composable
fun ProductThumbnail(
    imageUri: String,
    contentDescription: String,
    isDigital: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape = RoundedCornerShape(10.dp),
    iconSize: Dp = 22.dp,
    isTransfer: Boolean = false
) {
    val hasValidPhoto = remember(imageUri) {
        imageUri.isNotBlank() && (!imageUri.startsWith("/") || File(imageUri).exists())
    }
    val modelData: Any? = remember(imageUri) {
        when {
            imageUri.isBlank() -> null
            imageUri.startsWith("/") -> File(imageUri)
            else -> Uri.parse(imageUri)
        }
    }

    val containerBg = when {
        isTransfer -> Emerald50
        isDigital -> Sapphire50
        else -> SurfaceStrong
    }
    val fallbackIcon = when {
        isTransfer -> Icons.Default.SwapHoriz
        isDigital -> Icons.Default.PhoneAndroid
        else -> Icons.Default.Inventory2
    }
    val iconTint = when {
        isTransfer -> HeaderTeal
        isDigital -> AccentBlue
        else -> Slate500
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerBg),
        contentAlignment = Alignment.Center
    ) {
        if (hasValidPhoto && modelData != null) {
            AsyncImage(
                model = modelData,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Reusable screen-level hardware barcode scanner capture for USB OTG (HID), Bluetooth HID,
 * and Bluetooth SPP scanners. Automatically maintains focus on the container while [enabled]
 * is true so keystrokes trigger scanning even when no search text field is focused.
 */
@Composable
fun hardwareBarcodeCaptureModifier(
    enabled: Boolean,
    scannerSettings: ScannerSettings,
    onBarcodeScanned: (code: String, source: String) -> Unit
): Modifier {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentOnScan by rememberUpdatedState(onBarcodeScanned)
    val stripWhitespace by rememberUpdatedState(scannerSettings.stripWhitespace)
    val focusRequester = remember { FocusRequester() }
    val keyBuffer = remember { StringBuilder() }
    var lastKeyAtMs by remember { mutableLongStateOf(0L) }
    var pulseCount by remember { mutableIntStateOf(0) }
    var pendingTerminatorKey by remember { mutableStateOf<Key?>(null) }

    LaunchedEffect(enabled) {
        if (enabled) {
            delay(60)
            runCatching { focusRequester.requestFocus() }
        } else {
            keyBuffer.setLength(0)
            pendingTerminatorKey = null
        }
    }

    LaunchedEffect(pulseCount, enabled) {
        if (enabled && pulseCount > 0) {
            delay(260)
            val buffered = BarcodeInputSanitizer.cleanBarcodeValue(keyBuffer.toString(), stripWhitespace)
            if (buffered.length >= 3) {
                keyBuffer.setLength(0)
                currentOnScan(buffered, "HID_SCANNER")
            }
        }
    }

    DisposableEffect(enabled, scannerSettings.selectedScannerId) {
        val selectedId = scannerSettings.selectedScannerId
        if (enabled && selectedId.startsWith("BT:")) {
            val mac = selectedId.removePrefix("BT:")
            val client = BluetoothSppScannerClient()
            client.startListening(
                context = context,
                macAddress = mac,
                scope = coroutineScope,
                onBarcodeRead = { code ->
                    val cleaned = BarcodeInputSanitizer.cleanBarcodeValue(code, stripWhitespace)
                    if (cleaned.isNotEmpty()) {
                        currentOnScan(cleaned, "BLUETOOTH_SPP")
                    }
                },
                onStatusChanged = { _, _ -> }
            )
            onDispose { client.stop() }
        } else {
            onDispose { }
        }
    }

    return Modifier
        .focusRequester(focusRequester)
        .focusable()
        .onPreviewKeyEvent { keyEvent ->
            if (!enabled) return@onPreviewKeyEvent false
            val native = keyEvent.nativeKeyEvent
            if (!BarcodeInputSanitizer.isHardwareScannerKeyEvent(native)) return@onPreviewKeyEvent false

            if (native.action == android.view.KeyEvent.ACTION_MULTIPLE) {
                val chars = native.characters.orEmpty()
                if (chars.isNotEmpty()) {
                    val ready = BarcodeInputSanitizer.extractTerminatedBarcodes(keyBuffer, chars, stripWhitespace)
                    if (ready.isNotEmpty()) {
                        ready.forEach { currentOnScan(it, "HID_SCANNER") }
                    } else {
                        val cleaned = BarcodeInputSanitizer.cleanBarcodeValue(keyBuffer.toString(), stripWhitespace)
                        if (cleaned.isNotEmpty()) {
                            keyBuffer.setLength(0)
                            currentOnScan(cleaned, "HID_SCANNER")
                        }
                    }
                    return@onPreviewKeyEvent true
                }
            }

            when (keyEvent.type) {
                KeyEventType.KeyDown -> {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastKeyAtMs > 1500L) {
                        keyBuffer.setLength(0)
                    }
                    lastKeyAtMs = now
                    if (BarcodeInputSanitizer.isTerminatorKeyCode(native.keyCode)) {
                        val code = BarcodeInputSanitizer.cleanBarcodeValue(keyBuffer.toString(), stripWhitespace)
                        keyBuffer.setLength(0)
                        if (code.isNotEmpty()) {
                            pendingTerminatorKey = keyEvent.key
                            currentOnScan(code, "HID_SCANNER")
                            true
                        } else {
                            false
                        }
                    } else {
                        val ch = BarcodeInputSanitizer.extractPrintableChar(native)
                        if (ch != null) {
                            keyBuffer.append(ch)
                            pulseCount++
                            true
                        } else {
                            false
                        }
                    }
                }
                KeyEventType.KeyUp -> {
                    if (pendingTerminatorKey == keyEvent.key) {
                        pendingTerminatorKey = null
                        true
                    } else {
                        keyBuffer.isNotEmpty() && BarcodeInputSanitizer.extractPrintableChar(native) != null
                    }
                }
                else -> false
            }
        }
}

@Composable
fun BarcodeScannerDialog(
    title: String = "Scan Barcode Produk",
    scannerSettings: ScannerSettings = ScannerSettings(),
    onOpenScannerSettings: (() -> Unit)? = null,
    onBarcodeDetected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember(scannerSettings.preferredMode) {
        mutableStateOf(if (scannerSettings.preferredMode == "HARDWARE") "SCANNER" else "KAMERA")
    }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var torchEnabled by remember(scannerSettings.defaultTorchOn) {
        mutableStateOf(scannerSettings.defaultTorchOn)
    }
    var isProcessingPhoto by remember { mutableStateOf(false) }
    var photoStatusMessage by remember { mutableStateOf<String?>(null) }
    var candidateBarcodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var manualOrHidCode by remember { mutableStateOf("") }
    var alreadyEmitted by remember { mutableStateOf(false) }
    var detectedScanners by remember { mutableStateOf<List<DetectedScannerDevice>>(emptyList()) }
    var hasBtPerm by remember { mutableStateOf(HardwareDeviceDiscovery.hasBluetoothConnectPermission(context)) }
    val coroutineScope = rememberCoroutineScope()
    val dialogHidBuffer = remember { StringBuilder() }
    var dialogLastHidAtMs by remember { mutableLongStateOf(0L) }
    var dialogPendingTerminatorKey by remember { mutableStateOf<Key?>(null) }

    fun emitDetectedCode(rawCode: String) {
        val cleaned = BarcodeInputSanitizer.cleanBarcodeValue(rawCode, scannerSettings.stripWhitespace)
        if (cleaned.isNotEmpty() && !alreadyEmitted) {
            alreadyEmitted = true
            ScannerFeedbackPlayer.playSuccess(context, scannerSettings.beepOnScan, scannerSettings.vibrateOnScan)
            onBarcodeDetected(cleaned)
        }
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasBtPerm = HardwareDeviceDiscovery.hasBluetoothConnectPermission(context)
        detectedScanners = HardwareDeviceDiscovery.detectConnectedScanners(context)
    }

    LaunchedEffect(activeTab) {
        alreadyEmitted = false
        if (activeTab == "SCANNER") {
            hasBtPerm = HardwareDeviceDiscovery.hasBluetoothConnectPermission(context)
            detectedScanners = HardwareDeviceDiscovery.detectConnectedScanners(context)
        }
    }

    DisposableEffect(activeTab, scannerSettings.selectedScannerId) {
        val selectedId = scannerSettings.selectedScannerId
        if (activeTab == "SCANNER" && selectedId.startsWith("BT:")) {
            val mac = selectedId.removePrefix("BT:")
            val client = BluetoothSppScannerClient()
            client.startListening(
                context = context,
                macAddress = mac,
                scope = coroutineScope,
                onBarcodeRead = { code -> emitDetectedCode(code) },
                onStatusChanged = { _, _ -> }
            )
            onDispose { client.stop() }
        } else {
            onDispose { }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isProcessingPhoto = true
            photoStatusMessage = "Memindai barcode dari foto..."
            candidateBarcodes = emptyList()
            try {
                val inputImage = InputImage.fromFilePath(context, uri)
                val scanner = BarcodeScanning.getClient()
                scanner.process(inputImage)
                    .addOnSuccessListener { barcodes ->
                        isProcessingPhoto = false
                        val values = barcodes.mapNotNull { it.rawValue?.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                        when {
                            values.isEmpty() -> {
                                photoStatusMessage = "Barcode tidak ditemukan pada foto. Pastikan foto tajam dan tidak blur."
                            }
                            values.size == 1 -> {
                                emitDetectedCode(values.first())
                            }
                            else -> {
                                candidateBarcodes = values
                                photoStatusMessage = "Ditemukan ${values.size} barcode. Pilih salah satu:"
                            }
                        }
                    }
                    .addOnFailureListener {
                        isProcessingPhoto = false
                        photoStatusMessage = "Gagal membaca gambar. Coba pilih foto lain."
                    }
            } catch (_: Exception) {
                isProcessingPhoto = false
                photoStatusMessage = "Foto tidak dapat diakses."
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("barcode_scanner_dialog")
                .onPreviewKeyEvent { keyEvent ->
                    if (activeTab != "SCANNER") return@onPreviewKeyEvent false
                    val native = keyEvent.nativeKeyEvent
                    if (!BarcodeInputSanitizer.isHardwareScannerKeyEvent(native)) return@onPreviewKeyEvent false
                    val isSubmitKey = BarcodeInputSanitizer.isTerminatorKeyCode(native.keyCode)
                    when (keyEvent.type) {
                        KeyEventType.KeyDown -> {
                            val now = SystemClock.elapsedRealtime()
                            if (now - dialogLastHidAtMs > 1500L) {
                                dialogHidBuffer.setLength(0)
                            }
                            dialogLastHidAtMs = now
                            if (isSubmitKey) {
                                val fromField = BarcodeInputSanitizer.cleanBarcodeValue(manualOrHidCode, scannerSettings.stripWhitespace)
                                val fromBuf = BarcodeInputSanitizer.cleanBarcodeValue(dialogHidBuffer.toString(), scannerSettings.stripWhitespace)
                                val code = fromField.ifEmpty { fromBuf }
                                dialogHidBuffer.setLength(0)
                                if (code.isNotEmpty()) {
                                    dialogPendingTerminatorKey = keyEvent.key
                                    emitDetectedCode(code)
                                    true
                                } else false
                            } else {
                                BarcodeInputSanitizer.extractPrintableChar(native)?.let { ch ->
                                    dialogHidBuffer.append(ch)
                                }
                                false // Let focused OutlinedTextField still receive typed characters smoothly
                            }
                        }
                        KeyEventType.KeyUp -> {
                            if (dialogPendingTerminatorKey == keyEvent.key) {
                                dialogPendingTerminatorKey = null
                                true
                            } else false
                        }
                        else -> false
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = Slate900),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onOpenScannerSettings != null) {
                            IconButton(
                                onClick = onOpenScannerSettings,
                                modifier = Modifier.testTag("dialog_scanner_settings_button")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = "Pengaturan Scanner", tint = AccentBlue)
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup", tint = Slate400)
                        }
                    }
                }

                DesignSegmentedTabs(
                    options = listOf(
                        "KAMERA" to "Kamera",
                        "FOTO" to "Dari Foto",
                        "SCANNER" to "Alat Scanner"
                    ),
                    selectedKey = activeTab,
                    onSelect = { activeTab = it }
                )

                when (activeTab) {
                    "KAMERA" -> {
                        if (!hasCameraPermission) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = BgCanvas,
                                border = BorderStroke(1.dp, BorderDefault),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Default.CameraAlt, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(36.dp))
                                    Text(
                                        "Izin Kamera Diperlukan",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Slate900)
                                    )
                                    Text(
                                        "Aktifkan kamera untuk scan barcode langsung, atau gunakan tab Dari Foto / Alat Scanner.",
                                        style = MaterialTheme.typography.bodySmall.copy(color = Slate500),
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Izinkan Kamera", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            CameraBarcodePreviewBox(
                                torchEnabled = torchEnabled,
                                onToggleTorch = { torchEnabled = !torchEnabled },
                                onBarcodeDetected = { code ->
                                    if (!alreadyEmitted) {
                                        alreadyEmitted = true
                                        onBarcodeDetected(code)
                                    }
                                }
                            )
                            Text(
                                "Arahkan kamera ke barcode atau QR produk",
                                style = MaterialTheme.typography.bodySmall.copy(color = Slate500),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    "FOTO" -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BgCanvas,
                            border = BorderStroke(1.dp, BorderDefault),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(36.dp))
                                Text(
                                    "Deteksi Barcode dari Foto",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Slate900)
                                )
                                Text(
                                    "Pilih foto kemasan barang, label harga, atau struk untuk membaca kode barcode secara otomatis.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = Slate500),
                                    textAlign = TextAlign.Center
                                )
                                if (isProcessingPhoto) {
                                    CircularProgressIndicator(modifier = Modifier.size(26.dp), color = AccentBlue)
                                } else {
                                    Button(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("scan_from_photo_pick_btn")
                                    ) {
                                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Pilih Foto Barcode", fontWeight = FontWeight.Bold)
                                    }
                                }

                                if (photoStatusMessage != null) {
                                    Text(
                                        text = photoStatusMessage!!,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = if (candidateBarcodes.isNotEmpty()) Emerald700 else Amber500,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        textAlign = TextAlign.Center
                                    )
                                }

                                candidateBarcodes.forEach { code ->
                                    Surface(
                                        onClick = {
                                            if (!alreadyEmitted) {
                                                alreadyEmitted = true
                                                onBarcodeDetected(code)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = SurfaceWhite,
                                        border = BorderStroke(1.dp, AccentBlue),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(code, fontWeight = FontWeight.Bold, color = Slate900)
                                            Text("Gunakan", color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "SCANNER" -> {
                        val focusRequester = remember { FocusRequester() }
                        var fieldPendingTerminator by remember { mutableStateOf<Key?>(null) }
                        LaunchedEffect(activeTab) {
                            if (activeTab == "SCANNER") {
                                delay(60)
                                runCatching { focusRequester.requestFocus() }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BgCanvas,
                            border = BorderStroke(1.dp, BorderDefault),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Keyboard, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "Scanner USB / Bluetooth",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Slate900)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            hasBtPerm = HardwareDeviceDiscovery.hasBluetoothConnectPermission(context)
                                            detectedScanners = HardwareDeviceDiscovery.detectConnectedScanners(context)
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Deteksi Ulang Scanner", tint = AccentBlue, modifier = Modifier.size(18.dp))
                                    }
                                }

                                if (!hasBtPerm) {
                                    Surface(
                                        onClick = {
                                            val perms = HardwareDeviceDiscovery.requiredBluetoothPermissions()
                                            if (perms.isNotEmpty()) btPermLauncher.launch(perms)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = AmberWarningBg,
                                        border = BorderStroke(1.dp, Amber500.copy(alpha = 0.5f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Default.Bluetooth, contentDescription = null, tint = Amber500, modifier = Modifier.size(16.dp))
                                            Text(
                                                "Ketuk untuk izinkan deteksi scanner Bluetooth",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Slate900
                                            )
                                        }
                                    }
                                }

                                if (detectedScanners.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            "Terdeteksi di perangkat (${detectedScanners.size}):",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Emerald700
                                        )
                                        detectedScanners.take(3).forEach { sc ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = SurfaceWhite,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (sc.isConnectedNow) Emerald500.copy(alpha = 0.5f) else BorderDefault
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (sc.transport.contains("USB", true)) Icons.Default.Usb else Icons.Default.Bluetooth,
                                                        contentDescription = null,
                                                        tint = if (sc.isConnectedNow) Emerald700 else Slate500,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(sc.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Slate900, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("${sc.transport} • ${sc.detail}", fontSize = 10.sp, color = Slate500, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    if (sc.isConnectedNow) {
                                                        Icon(Icons.Default.CheckCircle, contentDescription = "Terhubung", tint = Emerald700, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        "Belum ada scanner eksternal terdeteksi. Hubungkan scanner USB OTG atau pair lewat Bluetooth lalu tembak barcode di bawah.",
                                        style = MaterialTheme.typography.bodySmall.copy(color = Slate500, fontSize = 11.sp)
                                    )
                                }

                                OutlinedTextField(
                                    value = manualOrHidCode,
                                    onValueChange = { raw ->
                                        if (BarcodeInputSanitizer.hasTerminatorChar(raw)) {
                                            val cleaned = BarcodeInputSanitizer.cleanBarcodeValue(raw, scannerSettings.stripWhitespace)
                                            dialogHidBuffer.setLength(0)
                                            if (cleaned.isNotEmpty()) {
                                                emitDetectedCode(cleaned)
                                            } else {
                                                manualOrHidCode = ""
                                            }
                                        } else {
                                            manualOrHidCode = BarcodeInputSanitizer.cleanBarcodeValue(raw, stripWhitespace = false)
                                        }
                                    },
                                    placeholder = { Text("Menunggu tembakan alat scanner / ketik SKU...") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            emitDetectedCode(manualOrHidCode)
                                        },
                                        onSearch = {
                                            emitDetectedCode(manualOrHidCode)
                                        }
                                    ),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = SurfaceWhite,
                                        unfocusedContainerColor = SurfaceWhite,
                                        focusedBorderColor = AccentBlue,
                                        unfocusedBorderColor = BorderInput,
                                        focusedTextColor = Slate900,
                                        unfocusedTextColor = Slate900
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                        .testTag("scanner_dialog_hid_input")
                                        .onPreviewKeyEvent { keyEvent ->
                                            val isSubmitKey = keyEvent.key == Key.Enter ||
                                                keyEvent.key == Key.NumPadEnter ||
                                                keyEvent.key == Key.Tab
                                            if (!isSubmitKey) return@onPreviewKeyEvent false

                                            val cleaned = BarcodeInputSanitizer.cleanBarcodeValue(manualOrHidCode, scannerSettings.stripWhitespace)
                                            when (keyEvent.type) {
                                                KeyEventType.KeyDown -> {
                                                    if (cleaned.isNotEmpty()) {
                                                        fieldPendingTerminator = keyEvent.key
                                                        dialogHidBuffer.setLength(0)
                                                        emitDetectedCode(cleaned)
                                                        true
                                                    } else false
                                                }
                                                KeyEventType.KeyUp -> {
                                                    if (fieldPendingTerminator == keyEvent.key) {
                                                        fieldPendingTerminator = null
                                                        true
                                                    } else if (cleaned.isNotEmpty() && keyEvent.key != Key.Tab) {
                                                        dialogHidBuffer.setLength(0)
                                                        emitDetectedCode(cleaned)
                                                        true
                                                    } else false
                                                }
                                                else -> false
                                            }
                                        }
                                )
                                Button(
                                    onClick = { emitDetectedCode(manualOrHidCode) },
                                    enabled = manualOrHidCode.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Gunakan Kode Barcode", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraBarcodePreviewBox(
    torchEnabled: Boolean,
    onToggleTorch: () -> Unit,
    onBarcodeDetected: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember { BarcodeScanning.getClient() }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(boundCamera, torchEnabled) {
        runCatching {
            boundCamera?.cameraControl?.enableTorch(torchEnabled)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            analyzerExecutor.shutdown()
            barcodeScanner.close()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
    ) {
        if (cameraError != null) {
            Text(
                text = cameraError!!,
                color = Color.White,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val imageAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()

                            imageAnalysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                                val mediaImage = imageProxy.image
                                if (mediaImage != null) {
                                    val inputImage = InputImage.fromMediaImage(
                                        mediaImage,
                                        imageProxy.imageInfo.rotationDegrees
                                    )
                                    barcodeScanner.process(inputImage)
                                        .addOnSuccessListener { barcodes ->
                                            val detected = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue?.trim()
                                            if (!detected.isNullOrEmpty()) {
                                                onBarcodeDetected(detected)
                                            }
                                        }
                                        .addOnCompleteListener {
                                            imageProxy.close()
                                        }
                                } else {
                                    imageProxy.close()
                                }
                            }

                            cameraProvider.unbindAll()
                            boundCamera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageAnalysis
                            )
                        } catch (e: Exception) {
                            cameraError = "Kamera tidak tersedia: ${e.localizedMessage ?: "Periksa perangkat"}"
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Viewfinder frame overlay
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(width = 210.dp, height = 110.dp)
                .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
        )

        IconButton(
            onClick = onToggleTorch,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.45f))
        ) {
            Icon(
                imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                contentDescription = "Lampu Kilat",
                tint = Color.White
            )
        }
    }
}

object ReceiptPrintHelper {
    fun printReceipt(
        context: Context,
        sale: SaleEntity,
        items: List<CartItem>,
        storeProfile: StoreProfileEntity?,
        printer: PrinterEntity? = null,
        forceSystemPrint: Boolean = false,
        onResult: ((Boolean, String) -> Unit)? = null
    ): Boolean {
        val useDirectThermal = !forceSystemPrint &&
            printer != null &&
            printer.bluetoothAddress.isNotBlank() &&
            !ThermalPrinterEngine.isSystemPrintAddress(printer.bluetoothAddress)

        if (useDirectThermal && printer != null) {
            CoroutineScope(Dispatchers.Main).launch {
                val payload = if (printer.language.equals("tspl", ignoreCase = true)) {
                    ThermalPrinterEngine.buildTsplReceiptBytes(printer, sale, items, storeProfile)
                } else {
                    ThermalPrinterEngine.buildEscPosReceiptBytes(printer, sale, items, storeProfile)
                }
                val result = ThermalPrinterEngine.sendToPrinter(context, printer, payload)
                result.onSuccess { msg ->
                    onResult?.invoke(true, msg)
                }.onFailure { err ->
                    onResult?.invoke(false, err.localizedMessage ?: "Gagal mencetak ke printer ${printer.name}")
                }
            }
            return true
        }

        val ok = printViaSystemPrintManager(context, sale, items, storeProfile)
        if (ok) {
            onResult?.invoke(true, "Membuka dialog cetak sistem Android...")
        } else {
            onResult?.invoke(false, "Layanan cetak sistem tidak tersedia")
        }
        return ok
    }

    fun printViaSystemPrintManager(
        context: Context,
        sale: SaleEntity,
        items: List<CartItem>,
        storeProfile: StoreProfileEntity?
    ): Boolean {
        return try {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
            val storeName = storeProfile?.name?.ifBlank { "KASLITE POS" } ?: "KASLITE POS"
            val storeAddress = storeProfile?.address.orEmpty()
            val storePhone = storeProfile?.phone.orEmpty()
            val footer = storeProfile?.receiptFooter?.ifBlank { "Terima kasih telah berbelanja!" }
                ?: "Terima kasih telah berbelanja!"
            val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date(sale.date))

            val itemsHtml = items.joinToString("") { item ->
                val lineTotal = item.unitPrice * item.quantity + item.storeAdminFee
                val qtyStr = if (item.quantity % 1.0 == 0.0) item.quantity.toLong().toString() else String.format(Locale.US, "%.2f", item.quantity).trimEnd('0').trimEnd('.')
                val adminLine = if (item.storeAdminFee > 0.0) {
                    "<div class='sub'>+ Admin Layanan: Rp ${formatRupiah(item.storeAdminFee)}</div>"
                } else ""
                """
                <div class='item-row'>
                  <div><b>${escapeHtml(item.productName)}</b></div>
                  <div class='flex'>
                    <span>$qtyStr ${escapeHtml(item.unitName)} x Rp ${formatRupiah(item.unitPrice)}</span>
                    <span>Rp ${formatRupiah(lineTotal)}</span>
                  </div>
                  $adminLine
                </div>
                """.trimIndent()
            }

            val html = """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8" />
                  <style>
                    body { font-family: monospace; font-size: 12px; width: 280px; margin: 0 auto; color: #111; }
                    h2 { text-align: center; margin: 4px 0; font-size: 15px; }
                    .center { text-align: center; font-size: 11px; color: #444; }
                    .hr { border-top: 1px dashed #666; margin: 8px 0; }
                    .flex { display: flex; justify-content: space-between; margin: 2px 0; }
                    .item-row { margin-bottom: 6px; }
                    .sub { font-size: 10px; color: #444; }
                    .total { font-size: 14px; font-weight: bold; }
                  </style>
                </head>
                <body>
                  <h2>${escapeHtml(storeName)}</h2>
                  ${if (storeAddress.isNotBlank()) "<div class='center'>${escapeHtml(storeAddress)}</div>" else ""}
                  ${if (storePhone.isNotBlank()) "<div class='center'>Telp: ${escapeHtml(storePhone)}</div>" else ""}
                  <div class='hr'></div>
                  <div class='flex'><span>Faktur</span><span>${escapeHtml(sale.invoiceNumber)}</span></div>
                  <div class='flex'><span>Waktu</span><span>$dateStr</span></div>
                  <div class='flex'><span>Kasir</span><span>${escapeHtml(sale.cashierName)}</span></div>
                  <div class='flex'><span>Pelanggan</span><span>${escapeHtml(sale.customerName)}</span></div>
                  <div class='hr'></div>
                  $itemsHtml
                  <div class='hr'></div>
                  <div class='flex'><span>Subtotal</span><span>Rp ${formatRupiah(sale.subtotal)}</span></div>
                  ${if (sale.storeAdminFee > 0) "<div class='flex'><span>Admin Layanan</span><span>+Rp ${formatRupiah(sale.storeAdminFee)}</span></div>" else ""}
                  ${if (sale.shippingCost > 0) "<div class='flex'><span>Ongkir</span><span>+Rp ${formatRupiah(sale.shippingCost)}</span></div>" else ""}
                  ${if (sale.additionalFee > 0) "<div class='flex'><span>Biaya Tambahan</span><span>+Rp ${formatRupiah(sale.additionalFee)}</span></div>" else ""}
                  ${if (sale.discount + sale.promoDiscount > 0) "<div class='flex'><span>Diskon</span><span>-Rp ${formatRupiah(sale.discount + sale.promoDiscount)}</span></div>" else ""}
                  ${if (sale.tax > 0) "<div class='flex'><span>Pajak</span><span>+Rp ${formatRupiah(sale.tax)}</span></div>" else ""}
                  ${if (sale.depositUsed > 0) "<div class='flex'><span>Deposit</span><span>-Rp ${formatRupiah(sale.depositUsed)}</span></div>" else ""}
                  <div class='flex total'><span>TOTAL</span><span>Rp ${formatRupiah(sale.finalAmount)}</span></div>
                  <div class='flex'><span>Metode</span><span>${escapeHtml(sale.paymentMethod)}</span></div>
                  ${if (sale.paymentMethod == "TUNAI" || sale.paymentMethod == "SPLIT") """
                    <div class='flex'><span>Bayar</span><span>Rp ${formatRupiah(sale.amountPaid)}</span></div>
                    <div class='flex'><span>Kembali</span><span>Rp ${formatRupiah(sale.changeAmount)}</span></div>
                  """.trimIndent() else ""}
                  <div class='hr'></div>
                  <div class='center'>${escapeHtml(footer)}</div>
                </body>
                </html>
            """.trimIndent()

            val webView = WebView(context)
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    val printAdapter = webView.createPrintDocumentAdapter("Struk-${sale.invoiceNumber}")
                    printManager.print(
                        "Struk ${sale.invoiceNumber}",
                        printAdapter,
                        PrintAttributes.Builder().build()
                    )
                }
            }
            webView.loadDataWithBaseURL(null, html, "text/HTML", "UTF-8", null)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun escapeHtml(raw: String): String {
        return raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }
}
