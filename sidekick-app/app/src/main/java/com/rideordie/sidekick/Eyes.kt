package com.rideordie.sidekick

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.coroutines.resume

/** The phone's camera, pointed at the TV: a live preview, and a photo when the sidekick needs to look. */
class Eyes(private val context: Context) {
    private var provider: ProcessCameraProvider? = null
    @Volatile private var capture: ImageCapture? = null
    private val worker = Executors.newSingleThreadExecutor()

    val bound: Boolean get() = capture != null

    /** Starts the camera for [owner], showing it in [view]. [onError] if there's no camera or it can't open. */
    fun bind(owner: LifecycleOwner, view: PreviewView, onReady: () -> Unit, onError: (String) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val selector = when {
                    has(p, CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    has(p, CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> {
                        onError("This phone has no camera the app can use")
                        return@addListener
                    }
                }
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(view.surfaceProvider)
                val ic = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(view.display?.rotation ?: Surface.ROTATION_0)
                    .build()
                p.unbindAll()
                p.bindToLifecycle(owner, selector, preview, ic)
                capture = ic
                onReady()
            } catch (e: Exception) {
                capture = null
                onError("The camera couldn't start: ${e.message ?: "unknown problem"}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun has(p: ProcessCameraProvider, s: CameraSelector): Boolean = try {
        p.hasCamera(s)
    } catch (e: Exception) {
        false
    }

    fun unbind() {
        capture = null
        try {
            provider?.unbindAll()
        } catch (e: Exception) {
        }
    }

    /** A photo of what the camera sees, as a JPEG no bigger than [maxSide] pixels; null if it couldn't take one. */
    suspend fun snap(maxSide: Int = 1024): ByteArray? = withTimeoutOrNull(8000) {
        suspendCancellableCoroutine { cont ->
            val ic = capture
            if (ic == null) {
                cont.resume(null)
                return@suspendCancellableCoroutine
            }
            try {
                ic.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val bytes = try {
                            shrink(image, maxSide)
                        } catch (e: Exception) {
                            null
                        } finally {
                            image.close()
                        }
                        if (cont.isActive) cont.resume(bytes)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun shrink(image: ImageProxy, maxSide: Int): ByteArray? {
        val bitmap: Bitmap = if (image.format == ImageFormat.JPEG) {
            val buf = image.planes[0].buffer
            val data = ByteArray(buf.remaining())
            buf.get(data)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
        } else {
            image.toBitmap()
        }
        val longest = maxOf(bitmap.width, bitmap.height)
        val scale = if (longest > maxSide) maxSide.toFloat() / longest else 1f
        val m = Matrix()
        m.postScale(scale, scale)
        m.postRotate(image.imageInfo.rotationDegrees.toFloat())
        val out = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        val bos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, 80, bos)
        if (out !== bitmap) out.recycle()
        bitmap.recycle()
        return bos.toByteArray()
    }

    fun release() {
        unbind()
        worker.shutdown()
    }
}
