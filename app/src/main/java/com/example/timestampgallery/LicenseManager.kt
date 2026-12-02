package com.example.timestampgallery

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

object LicenseManager {

    // GANTI DENGAN URL WEB APP GOOGLE APPS SCRIPT ANDA
    private const val SCRIPT_URL = "https://script.google.com/macros/s/AKfycbyqmOzIRRSeLvlztUfR1ZILmSfJZ4gf8rvf9kGJPfP2DPzCwfNl-EtuhdOA18HRsYidTg/exec"

    private const val PREF_NAME = "secure_license_prefs"
    private const val KEY_IS_ACTIVATED = "is_activated"
    private const val KEY_LICENSE_CODE = "license_code"

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        val rawId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN"
        val bytes = MessageDigest.getInstance("SHA-256").digest(rawId.toByteArray())
        return bytes.joinToString("") { "%02X".format(it) }.take(12)
    }

    private fun getSecurePrefs(context: Context) = EncryptedSharedPreferences.create(
        context,
        PREF_NAME,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun isLocallyActivated(context: Context): Boolean {
        return getSecurePrefs(context).getBoolean(KEY_IS_ACTIVATED, false)
    }

    fun getSavedLicenseCode(context: Context): String? {
        return getSecurePrefs(context).getString(KEY_LICENSE_CODE, null)
    }

    fun activateLicense(
        context: Context,
        inputCode: String,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val cleanCode = inputCode.trim().uppercase()
        val currentDeviceId = getDeviceId(context)

        sendRequestToSheet("activate", cleanCode, currentDeviceId) { success, message ->
            if (success) {
                getSecurePrefs(context).edit()
                    .putBoolean(KEY_IS_ACTIVATED, true)
                    .putString(KEY_LICENSE_CODE, cleanCode)
                    .apply()
            }
            onResult(success, message)
        }
    }

    fun verifyBackgroundStatus(context: Context, onRevoked: () -> Unit) {
        val savedCode = getSavedLicenseCode(context) ?: return
        val currentDeviceId = getDeviceId(context)

        sendRequestToSheet("check", savedCode, currentDeviceId) { success, message ->
            if (!success && !message.startsWith("ERROR_NETWORK")) {
                getSecurePrefs(context).edit().clear().apply()
                onRevoked()
            }
        }
    }

    private fun sendRequestToSheet(
        action: String,
        code: String,
        deviceId: String,
        callback: (Boolean, String) -> Unit
    ) {
        executor.execute {
            try {
                val url = URL(SCRIPT_URL)
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.doOutput = true
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 10000
                conn.readTimeout = 10000

                val payload = JSONObject().apply {
                    put("action", action)
                    put("code", code)
                    put("deviceId", deviceId)
                }

                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

                val responseText = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(responseText)
                val success = json.getBoolean("success")
                val message = json.getString("message")

                mainHandler.post { callback(success, message) }
            } catch (e: Exception) {
                mainHandler.post { callback(false, "ERROR_NETWORK: Periksa koneksi internet Anda.") }
            }
        }
    }
}
