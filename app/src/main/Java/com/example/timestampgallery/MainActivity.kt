package com.example.timestampgallery

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.exifinterface.media.ExifInterface
import com.example.timestampgallery.databinding.ActivityMainBinding
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import java.io.ByteArrayInputStream
import kotlin.math.abs

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var binding: ActivityMainBinding
    private var baseBitmap: Bitmap? = null
    private var googleMap: GoogleMap? = null
    private val config = OverlayConfig()

    // Variabel Kamera & Flash
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var isBackFlashOn = false
    private var isFrontFlashOn = false

    // Variabel Sensor Kompas
    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null
    private val lastAccelerometer = FloatArray(3)
    private val lastMagnetometer = FloatArray(3)
    private var hasAccelerometer = false
    private var hasMagnetometer = false
    private var lastRenderedAzimuth = 0f

    private val requestCameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else Toast.makeText(this, "Izin kamera ditolak", Toast.LENGTH_SHORT).show()
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            val stream = contentResolver.openInputStream(it)
            baseBitmap = BitmapFactory.decodeStream(stream)
            showImageEditMode()
            updatePreview()
        }
    }

    private val pickLogoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            val stream = contentResolver.openInputStream(it)
            config.logoBitmap = BitmapFactory.decodeStream(stream)
            updatePreview()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Proteksi Lisensi Anti-Bypass
        if (!LicenseManager.isLocallyActivated(this)) {
            startActivity(Intent(this, LicenseActivity::class.java))
            finish()
            return
        }

        LicenseManager.verifyBackgroundStatus(this) {
            Toast.makeText(this, "Akses lisensi dinonaktifkan oleh Admin.", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, LicenseActivity::class.java))
            finish()
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        config.compassBitmap = ContextCompat.getDrawable(this, R.drawable.ic_compass)?.toBitmap()

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        binding.mapView.onCreate(savedInstanceState)
        binding.mapView.getMapAsync { map ->
            googleMap = map
            map.mapType = GoogleMap.MAP_TYPE_HYBRID
        }

        setupSpinners()
        setupSliders()
        setupCameraControls()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }
        private fun setupCameraControls() {
        binding.btnOpenCameraMode.setOnClickListener {
            showCameraLiveMode()
            startCamera()
        }

        binding.btnPickImage.setOnClickListener { pickImageLauncher.launch("image/*") }
        binding.btnPickLogo.setOnClickListener { pickLogoLauncher.launch("image/*") }

        binding.btnSwitchCamera.setOnClickListener {
            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                binding.btnSwitchCamera.text = "Kamera: Depan"
                CameraSelector.LENS_FACING_FRONT
            } else {
                binding.btnSwitchCamera.text = "Kamera: Belakang"
                CameraSelector.LENS_FACING_BACK
            }
            updateFlashButtonLabel()
            startCamera()
        }

        binding.btnToggleFlash.setOnClickListener {
            if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                isBackFlashOn = !isBackFlashOn
                camera?.cameraControl?.enableTorch(isBackFlashOn)
            } else {
                isFrontFlashOn = !isFrontFlashOn
                setScreenBrightness(if (isFrontFlashOn) 1.0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            }
            updateFlashButtonLabel()
        }

        binding.btnCapturePhoto.setOnClickListener {
            takePhoto()
        }

        binding.btnRenderSave.setOnClickListener {
            syncInputsToConfig()
            captureMapAndSave()
        }
    }

    private fun updateFlashButtonLabel() {
        val isOn = if (lensFacing == CameraSelector.LENS_FACING_BACK) isBackFlashOn else isFrontFlashOn
        val side = if (lensFacing == CameraSelector.LENS_FACING_BACK) "Belakang" else "Depan"
        binding.btnToggleFlash.text = "Lampu $side: ${if (isOn) "HIDUP" else "MATI"}"
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.cameraPreviewView.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()

            val cameraSelector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

            try {
                cameraProvider.unbindAll()
                camera = cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageCapture)

                if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    camera?.cameraControl?.enableTorch(isBackFlashOn)
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal membuka kamera: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return

        if (lensFacing == CameraSelector.LENS_FACING_FRONT && isFrontFlashOn) {
            binding.frontFlashOverlay.visibility = View.VISIBLE
            setScreenBrightness(1.0f)

            Handler(Looper.getMainLooper()).postDelayed({
                executeCapture(capture, turnOffFrontOverlayAfter = true)
            }, 350)
        } else {
            executeCapture(capture, turnOffFrontOverlayAfter = false)
        }
    }

    private fun executeCapture(capture: ImageCapture, turnOffFrontOverlayAfter: Boolean) {
        capture.takePicture(ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                if (turnOffFrontOverlayAfter) {
                    binding.frontFlashOverlay.visibility = View.GONE
                    setScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
                }

                baseBitmap = imageProxyToBitmap(image)
                image.close()

                showImageEditMode()
                updatePreview()
            }

            override fun onError(exception: ImageCaptureException) {
                if (turnOffFrontOverlayAfter) {
                    binding.frontFlashOverlay.visibility = View.GONE
                    setScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
                }
                Toast.makeText(this@MainActivity, "Gagal memotret: ${exception.message}", Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

        val exif = ExifInterface(ByteArrayInputStream(bytes))
        val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val rotationDegrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> image.imageInfo.rotationDegrees.toFloat()
        }

        val matrix = Matrix()
        matrix.postRotate(rotationDegrees)
        if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            matrix.postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
    }

    private fun setScreenBrightness(brightness: Float) {
        val params = window.attributes
        params.screenBrightness = brightness
        window.attributes = params
    }

    private fun showCameraLiveMode() {
        binding.cameraPreviewView.visibility = View.VISIBLE
        binding.cameraControlsBar.visibility = View.VISIBLE
        binding.btnCapturePhoto.visibility = View.VISIBLE
        binding.ivPreview.visibility = View.GONE
    }

    private fun showImageEditMode() {
        binding.cameraPreviewView.visibility = View.GONE
        binding.cameraControlsBar.visibility = View.GONE
        binding.btnCapturePhoto.visibility = View.GONE
        binding.ivPreview.visibility = View.VISIBLE
    }
        override fun onSensorChanged(event: SensorEvent?) {
        if (!binding.swAutoCompass.isChecked || event == null) return

        val alpha = 0.15f
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            for (i in 0..2) lastAccelerometer[i] = alpha * event.values[i] + (1 - alpha) * lastAccelerometer[i]
            hasAccelerometer = true
        } else if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            for (i in 0..2) lastMagnetometer[i] = alpha * event.values[i] + (1 - alpha) * lastMagnetometer[i]
            hasMagnetometer = true
        }

        if (hasAccelerometer && hasMagnetometer) {
            val rotationMatrix = FloatArray(9)
            val orientation = FloatArray(3)
            if (SensorManager.getRotationMatrix(rotationMatrix, null, lastAccelerometer, lastMagnetometer)) {
                SensorManager.getOrientation(rotationMatrix, orientation)
                val azimuthDegrees = ((Math.toDegrees(orientation[0].toDouble()) + 360) % 360).toFloat()

                if (abs(azimuthDegrees - lastRenderedAzimuth) >= 1.5f) {
                    lastRenderedAzimuth = azimuthDegrees
                    config.compassAzimuth = azimuthDegrees
                    updatePreview()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun setupSpinners() {
        val positions = OverlayPosition.values().map { it.label }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, positions)

        listOf(binding.spTextPos, binding.spMapPos, binding.spCompassPos, binding.spLogoPos).forEach {
            it.adapter = adapter
        }

        binding.spTextPos.setSelection(OverlayPosition.BOTTOM_LEFT.ordinal)
        binding.spMapPos.setSelection(OverlayPosition.BOTTOM_RIGHT.ordinal)
        binding.spCompassPos.setSelection(OverlayPosition.TOP_RIGHT.ordinal)
        binding.spLogoPos.setSelection(OverlayPosition.TOP_LEFT.ordinal)
    }

    private fun setupSliders() {
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                config.textScale = (binding.sbTextScale.progress.coerceAtLeast(20)) / 100f
                config.textAlpha = binding.sbTextAlpha.progress

                config.mapScale = (binding.sbMapScale.progress.coerceAtLeast(20)) / 100f
                config.mapAlpha = binding.sbMapAlpha.progress

                config.compassScale = (binding.sbCompassScale.progress.coerceAtLeast(20)) / 100f
                config.compassAlpha = binding.sbCompassAlpha.progress

                config.logoScale = (binding.sbLogoScale.progress.coerceAtLeast(20)) / 100f
                config.logoAlpha = binding.sbLogoAlpha.progress

                updatePreview()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        }

        listOf(
            binding.sbTextScale, binding.sbTextAlpha,
            binding.sbMapScale, binding.sbMapAlpha,
            binding.sbCompassScale, binding.sbCompassAlpha,
            binding.sbLogoScale, binding.sbLogoAlpha
        ).forEach { it.setOnSeekBarChangeListener(listener) }
    }

    private fun syncInputsToConfig() {
        config.fullName = binding.etName.text.toString()
        config.date = binding.etDate.text.toString()
        config.time = binding.etTime.text.toString()
        config.coordinates = binding.etCoords.text.toString()
        config.location = binding.etLocation.text.toString()
        config.altitude = binding.etAltitude.text.toString()
        config.speed = binding.etSpeed.text.toString()

        config.textPosition = OverlayPosition.values()[binding.spTextPos.selectedItemPosition]
        config.mapPosition = OverlayPosition.values()[binding.spMapPos.selectedItemPosition]
        config.compassPosition = OverlayPosition.values()[binding.spCompassPos.selectedItemPosition]
        config.logoPosition = OverlayPosition.values()[binding.spLogoPos.selectedItemPosition]
    }

    private fun captureMapAndSave() {
        val source = baseBitmap ?: run {
            Toast.makeText(this, "Ambil foto kamera atau pilih galeri terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }

        val coordsParts = config.coordinates.split(",")
        val lat = coordsParts.getOrNull(0)?.trim()?.toDoubleOrNull()
        val lng = coordsParts.getOrNull(1)?.trim()?.toDoubleOrNull()

        if (lat != null && lng != null && googleMap != null) {
            val targetLatLng = LatLng(lat, lng)
            googleMap?.clear()
            googleMap?.addMarker(MarkerOptions().position(targetLatLng))
            googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(targetLatLng, 16f))

            googleMap?.setOnMapLoadedCallback {
                googleMap?.snapshot { mapSnap ->
                    config.mapBitmap = mapSnap
                    val finalBitmap = ImageRenderer.render(source, config)
                    binding.ivPreview.setImageBitmap(finalBitmap)
                    saveBitmapToGallery(finalBitmap)
                }
            }
        } else {
            val finalBitmap = ImageRenderer.render(source, config)
            binding.ivPreview.setImageBitmap(finalBitmap)
            saveBitmapToGallery(finalBitmap)
        }
    }

    private fun updatePreview() {
        syncInputsToConfig()
        baseBitmap?.let {
            val preview = ImageRenderer.render(it, config)
            binding.ivPreview.setImageBitmap(preview)
        }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap) {
        val filename = "TS_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TimestampGallery")
            }
        }

        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            contentResolver.openOutputStream(it)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            Toast.makeText(this, "Berhasil disimpan ke Galeri!", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        magnetometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    override fun onPause() {
        super.onPause()
        binding.mapView.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.mapView.onDestroy()
    }
}
