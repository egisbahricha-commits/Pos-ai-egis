package com.example.ads

import android.content.Context
import android.util.Log
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.firebase.LicenseUiState
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.BorderDefault
import com.example.ui.theme.Slate500
import com.example.ui.theme.SurfaceWhite
import com.example.ui.viewmodel.Screen
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object KasLiteAdManager {
    private const val TAG = "KasLiteAdManager"
    const val GOOGLE_TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val GOOGLE_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

    private val initialized = AtomicBoolean(false)
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun initializeIfNeeded(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        initScope.launch {
            runCatching {
                MobileAds.initialize(appContext) {}
            }.onFailure { err ->
                initialized.set(false)
                Log.w(TAG, "MobileAds init skipped: ${err.message}")
            }
        }
    }

    fun resolveBannerAdUnitId(): String {
        val configured = BuildConfig.ADMOB_BANNER_AD_UNIT_ID.trim()
        return if (configured.startsWith("ca-app-pub-") && configured.contains("/")) {
            configured
        } else {
            GOOGLE_TEST_BANNER_UNIT_ID
        }
    }

    fun isUsingTestAds(): Boolean {
        val unit = resolveBannerAdUnitId()
        val appId = BuildConfig.ADMOB_APP_ID.trim()
        return unit.startsWith("ca-app-pub-3940256099942544") ||
            appId.startsWith("ca-app-pub-3940256099942544") ||
            appId.isBlank()
    }

    /**
     * Layar transaksi cepat (Kasir POS, Scan Barcode), formulir donasi/bug, dan Super Admin
     * bebas dari iklan agar tidak mengganggu alur kasir dan menghindari salah pencet.
     */
    fun isSafeAdScreen(screen: Screen): Boolean = when (screen) {
        Screen.POS_KASIR,
        Screen.SCAN_BARCODE,
        Screen.DONASI_PENGEMBANG,
        Screen.LAPOR_BUG,
        Screen.SUPER_ADMIN -> false
        else -> true
    }

    fun shouldDisplayBanner(
        isSuperAdmin: Boolean,
        licenseUiState: LicenseUiState,
        screen: Screen
    ): Boolean {
        if (isSuperAdmin) return false
        if (!licenseUiState.shouldShowAds) return false
        return isSafeAdScreen(screen)
    }
}

@Composable
fun KasLiteAdaptiveBannerAd(
    onRemoveAdsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPreview = LocalInspectionMode.current
    if (isPreview) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAdLoaded by remember { mutableStateOf(false) }
    var adFailed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        KasLiteAdManager.initializeIfNeeded(context)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("kaslite_ad_banner_container")
    ) {
        val adWidthDp = maxWidth.value.toInt().coerceIn(320, 728)
        val unitId = remember { KasLiteAdManager.resolveBannerAdUnitId() }

        val adView = remember(unitId, adWidthDp) {
            runCatching {
                AdView(context).apply {
                    adUnitId = unitId
                    setAdSize(
                        AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, adWidthDp)
                    )
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            isAdLoaded = true
                            adFailed = false
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isAdLoaded = false
                            adFailed = true
                        }
                    }
                    loadAd(AdRequest.Builder().build())
                }
            }.getOrNull()
        }

        if (adView == null) return@BoxWithConstraints

        DisposableEffect(lifecycleOwner, adView) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> runCatching { adView.resume() }
                    Lifecycle.Event.ON_PAUSE -> runCatching { adView.pause() }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching { adView.destroy() }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceWhite)
        ) {
            AnimatedVisibility(
                visible = isAdLoaded && !adFailed,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = BorderDefault)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (KasLiteAdManager.isUsingTestAds()) {
                                "Iklan Uji Coba AdMob • Mode Gratis"
                            } else {
                                "Iklan • Mode Gratis KASLITE"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Slate500,
                                fontSize = 10.sp
                            )
                        )
                        Text(
                            text = "Bebas Iklan",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = AccentBlue,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            modifier = Modifier
                                .clickable(onClick = onRemoveAdsClick)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("ad_banner_remove_ads_cta")
                        )
                    }
                    HorizontalDivider(color = BorderDefault)
                }
            }

            AndroidView(
                factory = { adView },
                modifier = if (isAdLoaded && !adFailed) {
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                } else {
                    // Collapse invisibly to 0dp when offline or waiting for ad fill
                    Modifier
                        .fillMaxWidth()
                        .height(0.dp)
                }
            )
        }
    }
}
