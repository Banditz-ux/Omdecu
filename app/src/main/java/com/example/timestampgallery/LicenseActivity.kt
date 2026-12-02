package com.example.timestampgallery

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.timestampgallery.databinding.ActivityLicenseBinding

class LicenseActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLicenseBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (LicenseManager.isLocallyActivated(this)) {
            goToMain()
            return
        }

        binding = ActivityLicenseBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val deviceId = LicenseManager.getDeviceId(this)
        binding.tvDeviceId.text = deviceId

        binding.btnCopyId.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Device ID", deviceId))
            Toast.makeText(this, "ID Perangkat disalin!", Toast.LENGTH_SHORT).show()
        }

        binding.btnActivate.setOnClickListener {
            val code = binding.etLicenseCode.text.toString()
            if (code.isBlank()) {
                Toast.makeText(this, "Masukkan kode lisensi terlebih dahulu", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            binding.btnActivate.isEnabled = false
            binding.btnActivate.text = "Memverifikasi..."

            LicenseManager.activateLicense(this, code) { success, message ->
                binding.btnActivate.isEnabled = true
                binding.btnActivate.text = "Aktivasi Sekarang"
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()

                if (success) {
                    goToMain()
                }
            }
        }
    }

    private fun goToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
