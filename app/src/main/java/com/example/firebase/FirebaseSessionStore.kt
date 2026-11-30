package com.example.firebase

import android.content.Context
import android.os.Build
import java.util.UUID

class FirebaseSessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("gerai_una_firebase_prefs", Context.MODE_PRIVATE)

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val generated = "dev_" + UUID.randomUUID().toString().replace("-", "").take(10)
        prefs.edit().putString("device_id", generated).apply()
        return generated
    }

    fun getDeviceName(): String {
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Perangkat Android"
        return prefs.getString("device_name", model) ?: model
    }

    fun setOfflineBypass(enabled: Boolean) {
        prefs.edit().putBoolean("offline_bypass", enabled).apply()
    }

    fun isOfflineBypass(): Boolean = prefs.getBoolean("offline_bypass", false)

    fun setAutoSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("auto_sync_enabled", enabled).apply()
    }

    fun isAutoSyncEnabled(): Boolean = prefs.getBoolean("auto_sync_enabled", false)

    fun setLastSyncAt(timestamp: Long) {
        prefs.edit().putLong("last_sync_at", timestamp).apply()
    }

    fun getLastSyncAt(): Long = prefs.getLong("last_sync_at", 0L)

    fun setHasCloudSyncedBefore(synced: Boolean) {
        prefs.edit().putBoolean("has_cloud_synced_before", synced).apply()
    }

    fun hasCloudSyncedBefore(): Boolean = prefs.getBoolean("has_cloud_synced_before", false)

    fun setLastLoginEmail(email: String) {
        prefs.edit().putString("last_login_email", email).apply()
    }

    fun getLastLoginEmail(): String = prefs.getString("last_login_email", "") ?: ""

    fun setStoreNameHint(storeName: String) {
        prefs.edit().putString("store_name_hint", storeName).apply()
    }

    fun getStoreNameHint(): String = prefs.getString("store_name_hint", "Toko Saya") ?: "Toko Saya"

    fun saveSupabaseSession(
        accessToken: String,
        refreshToken: String,
        uid: String,
        email: String,
        fullName: String = "",
        expiresAtMillis: Long = 0L
    ) {
        prefs.edit()
            .putString("supa_access_token", accessToken)
            .putString("supa_refresh_token", refreshToken)
            .putString("supa_uid", uid)
            .putString("supa_email", email)
            .putString("supa_full_name", fullName)
            .putLong("supa_expires_at", expiresAtMillis)
            .apply()
        if (email.isNotBlank()) {
            setLastLoginEmail(email)
        }
    }

    fun getSupabaseAccessToken(): String = prefs.getString("supa_access_token", "") ?: ""

    fun getSupabaseRefreshToken(): String = prefs.getString("supa_refresh_token", "") ?: ""

    fun getSupabaseUid(): String = prefs.getString("supa_uid", "") ?: ""

    fun getSupabaseEmail(): String = prefs.getString("supa_email", "") ?: ""

    fun getSupabaseFullName(): String = prefs.getString("supa_full_name", "") ?: ""

    fun getSupabaseExpiresAtMillis(): Long = prefs.getLong("supa_expires_at", 0L)

    fun hasSupabaseSession(): Boolean =
        getSupabaseAccessToken().isNotBlank() && getSupabaseUid().isNotBlank()

    fun clearSupabaseSession() {
        prefs.edit()
            .remove("supa_access_token")
            .remove("supa_refresh_token")
            .remove("supa_uid")
            .remove("supa_email")
            .remove("supa_full_name")
            .remove("supa_expires_at")
            .apply()
    }

    fun saveLicenseSnapshot(snapshot: LocalLicenseSnapshot) {
        val now = System.currentTimeMillis()
        val oldMax = getMaxSeenClockMillis()
        val newMax = maxOf(oldMax, now, snapshot.maxSeenClockMillis)
        prefs.edit()
            .putString("lic_id", snapshot.licenseId)
            .putString("lic_key", snapshot.licenseKey)
            .putString("lic_owner_uid", snapshot.ownerUid)
            .putString("lic_owner_email", snapshot.ownerEmail)
            .putString("lic_owner_name", snapshot.ownerName)
            .putString("lic_store_name", snapshot.storeName)
            .putString("lic_phone", snapshot.phone)
            .putString("lic_device_id", snapshot.deviceId)
            .putString("lic_plan_type", snapshot.planType)
            .putString("lic_status", snapshot.status)
            .putLong("lic_demo_start", snapshot.demoStartedAtMillis)
            .putLong("lic_demo_exp", snapshot.demoExpiresAtMillis)
            .putLong("lic_activated_at", snapshot.activatedAtMillis)
            .putLong("lic_expires_at", snapshot.expiresAtMillis)
            .putLong("lic_last_verified", snapshot.lastVerifiedAtMillis)
            .putLong("lic_max_clock", newMax)
            .apply()
    }

    fun saveFromLicenseDoc(doc: LicenseDoc, nowMillis: Long = System.currentTimeMillis()): LocalLicenseSnapshot {
        val snap = LocalLicenseSnapshot(
            licenseId = doc.id.ifBlank { doc.licenseKey },
            licenseKey = doc.licenseKey.ifBlank { doc.id },
            ownerUid = doc.ownerUid,
            ownerEmail = doc.ownerEmail,
            ownerName = doc.ownerName,
            storeName = doc.storeName,
            phone = doc.phone,
            deviceId = doc.deviceId,
            planType = doc.planType.ifBlank { if (doc.status == "ACTIVE") "FULL" else "DEMO" },
            status = doc.status.ifBlank { "DEMO" },
            demoStartedAtMillis = doc.demoStartedAtMillis,
            demoExpiresAtMillis = doc.demoExpiresAtMillis,
            activatedAtMillis = doc.activatedAtMillis,
            expiresAtMillis = doc.expiresAtMillis,
            lastVerifiedAtMillis = nowMillis,
            maxSeenClockMillis = maxOf(getMaxSeenClockMillis(), nowMillis)
        )
        saveLicenseSnapshot(snap)
        return snap
    }

    fun getLicenseSnapshot(): LocalLicenseSnapshot? {
        val key = prefs.getString("lic_key", null).orEmpty()
        val id = prefs.getString("lic_id", null).orEmpty()
        val email = prefs.getString("lic_owner_email", null).orEmpty()
        if (key.isBlank() && id.isBlank() && email.isBlank()) return null
        return LocalLicenseSnapshot(
            licenseId = id.ifBlank { key },
            licenseKey = key.ifBlank { id },
            ownerUid = prefs.getString("lic_owner_uid", "") ?: "",
            ownerEmail = email,
            ownerName = prefs.getString("lic_owner_name", "") ?: "",
            storeName = prefs.getString("lic_store_name", "") ?: "",
            phone = prefs.getString("lic_phone", "") ?: "",
            deviceId = prefs.getString("lic_device_id", "") ?: "",
            planType = prefs.getString("lic_plan_type", "DEMO") ?: "DEMO",
            status = prefs.getString("lic_status", "DEMO") ?: "DEMO",
            demoStartedAtMillis = prefs.getLong("lic_demo_start", 0L),
            demoExpiresAtMillis = prefs.getLong("lic_demo_exp", 0L),
            activatedAtMillis = prefs.getLong("lic_activated_at", 0L),
            expiresAtMillis = prefs.getLong("lic_expires_at", 0L),
            lastVerifiedAtMillis = prefs.getLong("lic_last_verified", 0L),
            maxSeenClockMillis = prefs.getLong("lic_max_clock", 0L)
        )
    }

    fun updateMaxSeenClockMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val updated = maxOf(getMaxSeenClockMillis(), nowMillis)
        prefs.edit().putLong("lic_max_clock", updated).apply()
        return updated
    }

    fun getMaxSeenClockMillis(): Long = prefs.getLong("lic_max_clock", 0L)

    fun clearLicenseSnapshot() {
        prefs.edit()
            .remove("lic_id")
            .remove("lic_key")
            .remove("lic_owner_uid")
            .remove("lic_owner_email")
            .remove("lic_owner_name")
            .remove("lic_store_name")
            .remove("lic_phone")
            .remove("lic_device_id")
            .remove("lic_plan_type")
            .remove("lic_status")
            .remove("lic_demo_start")
            .remove("lic_demo_exp")
            .remove("lic_activated_at")
            .remove("lic_expires_at")
            .remove("lic_last_verified")
            .remove("lic_max_clock")
            .apply()
    }

    fun getPinLockoutRemainingSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
        val until = prefs.getLong("pin_lockout_until", 0L)
        if (until <= nowMillis) return 0
        return (((until - nowMillis) + 999L) / 1000L).toInt().coerceAtLeast(1)
    }

    fun recordFailedPinAttempt(nowMillis: Long = System.currentTimeMillis()): Int {
        val attempts = prefs.getInt("pin_failed_attempts", 0) + 1
        val editor = prefs.edit().putInt("pin_failed_attempts", attempts)
        var lockoutSec = 0
        if (attempts >= 5) {
            val lockoutDurationMs = 30_000L
            editor.putLong("pin_lockout_until", nowMillis + lockoutDurationMs)
            editor.putInt("pin_failed_attempts", 0)
            lockoutSec = 30
        }
        editor.apply()
        return lockoutSec
    }

    fun clearFailedPinAttempts() {
        prefs.edit()
            .remove("pin_failed_attempts")
            .remove("pin_lockout_until")
            .apply()
    }

    data class PersistentLoginSession(
        val isLoggedIn: Boolean = false,
        val userId: Long = 0L,
        val username: String = "",
        val userName: String = "",
        val role: String = "",
        val isSuperAdmin: Boolean = false,
        val userEmail: String = ""
    )

    fun savePersistentLoginSession(
        userId: Long,
        username: String,
        userName: String,
        role: String,
        isSuperAdmin: Boolean,
        userEmail: String
    ) {
        prefs.edit()
            .putBoolean("persist_logged_in", true)
            .putLong("persist_user_id", userId)
            .putString("persist_username", username)
            .putString("persist_user_name", userName)
            .putString("persist_role", role)
            .putBoolean("persist_is_super_admin", isSuperAdmin)
            .putString("persist_user_email", userEmail)
            .commit()
    }

    fun getPersistentLoginSession(): PersistentLoginSession? {
        if (!prefs.getBoolean("persist_logged_in", false)) return null
        val isSuper = prefs.getBoolean("persist_is_super_admin", false)
        val userId = prefs.getLong("persist_user_id", 0L)
        val username = prefs.getString("persist_username", "") ?: ""
        val userName = prefs.getString("persist_user_name", "") ?: ""
        val role = prefs.getString("persist_role", "") ?: ""
        val userEmail = prefs.getString("persist_user_email", "") ?: ""
        if (!isSuper && userName.isBlank() && username.isBlank()) return null
        return PersistentLoginSession(
            isLoggedIn = true,
            userId = userId,
            username = username,
            userName = userName,
            role = role,
            isSuperAdmin = isSuper,
            userEmail = userEmail
        )
    }

    fun clearPersistentLoginSession() {
        prefs.edit()
            .remove("persist_logged_in")
            .remove("persist_user_id")
            .remove("persist_username")
            .remove("persist_user_name")
            .remove("persist_role")
            .remove("persist_is_super_admin")
            .remove("persist_user_email")
            .commit()
    }
}
