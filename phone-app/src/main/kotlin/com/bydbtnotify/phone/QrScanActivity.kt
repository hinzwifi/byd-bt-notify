package com.bydbtnotify.phone

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.Camera
import android.os.Bundle
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.bydbtnotify.shared.SecureSession
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean

@Suppress("DEPRECATION")
class QrScanActivity : Activity(), SurfaceHolder.Callback, Camera.PreviewCallback {

    private var camera: Camera? = null
    private lateinit var surfaceView: SurfaceView
    private val handled = AtomicBoolean(false)
    private var lastDecodeMs = 0L

    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        surfaceView = SurfaceView(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        val hint = TextView(this).apply {
            text = "Point camera at the QR Code on your BYD Car screen"
            setTextColor(Color.WHITE)
            textSize = 17f
            setBackgroundColor(Color.parseColor("#B3000000"))
            setPadding(32, 24, 32, 24)
            gravity = Gravity.CENTER
        }
        root.addView(hint, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ))
        setContentView(root)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
        } else {
            surfaceView.holder.addCallback(this)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            surfaceView.holder.addCallback(this)
            startCameraSafe(surfaceView.holder)
        } else {
            finish()
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        startCameraSafe(holder)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        releaseCamera()
    }

    override fun onPause() {
        releaseCamera()
        super.onPause()
    }

    private fun startCameraSafe(holder: SurfaceHolder) {
        if (camera != null) return
        try {
            val cam = Camera.open()
            cam.setDisplayOrientation(90)
            val params = cam.parameters
            if (params.supportedFocusModes?.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE) == true) {
                params.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                cam.parameters = params
            }
            cam.setPreviewDisplay(holder)
            cam.setPreviewCallback(this)
            cam.startPreview()
            camera = cam
        } catch (_: Exception) {
            releaseCamera()
        }
    }

    private fun releaseCamera() {
        val cam = camera ?: return
        camera = null
        runCatching {
            cam.setPreviewCallback(null)
            cam.stopPreview()
            cam.release()
        }
    }

    override fun onPreviewFrame(data: ByteArray?, cam: Camera?) {
        if (data == null || cam == null || handled.get()) return
        val now = System.currentTimeMillis()
        if (now - lastDecodeMs < 200L) return
        lastDecodeMs = now

        val size = runCatching { cam.parameters.previewSize }.getOrNull() ?: return
        try {
            val source = PlanarYUVLuminanceSource(data, size.width, size.height, 0, 0, size.width, size.height, false)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val result = reader.decodeWithState(bitmap)
            val text = result.text.orEmpty()
            if (SecureSession.parseQrUri(text) != null && handled.compareAndSet(false, true)) {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_QR_URI, text))
                finish()
            }
        } catch (_: Exception) {
            // No QR code in frame
        } finally {
            reader.reset()
        }
    }

    companion object {
        private const val REQ_CAMERA = 901
        const val EXTRA_QR_URI = "qr_uri"
    }
}
