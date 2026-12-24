


package com.example.eightballai.capture
import android.graphics.Bitmap
import java.nio.ByteBuffer
import com.example.eightballai.vision.BoardDetector
import com.example.eightballai.vision.WhiteAimLineDetector
import com.example.eightballai.vision.LiveBoardState
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager

import org.opencv.android.OpenCVLoader
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

class CaptureService : Service() {

    companion object {
        const val ACTION_START = "com.example.eightballai.START_CAPTURE"
        const val ACTION_STOP = "com.example.eightballai.STOP_CAPTURE"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val CHANNEL_ID = "screen_capture_channel"
        private const val NOTIFICATION_ID = 8101
        private const val TAG = "8BallCapture"
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null

    @Volatile
    private var isCapturing = false

    private var openCvReady = false
    private var frameCount = 0L
    private var processedCount = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.i(TAG, "Screen capture stopped by system")
            releaseCapture()
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        workerThread = HandlerThread("PoolScreenCapture").apply {
            start()
        }
        workerHandler = Handler(workerThread!!.looper)

        openCvReady = try {
            OpenCVLoader.initLocal()
        } catch (e: Exception) {
            Log.e(TAG, "OpenCV initialization failed", e)
            false
        }

        Log.i(TAG, "OpenCV ready: $openCvReady")
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {

            ACTION_STOP -> {
                releaseCapture()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(
                    EXTRA_RESULT_CODE,
                    Activity.RESULT_CANCELED
                )

                @Suppress("DEPRECATION")
                val resultData =
                    intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    Log.e(TAG, "Screen capture permission missing")
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundNotification()

                try {
                    startCapture(resultCode, resultData)
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to start capture", e)
                    releaseCapture()
                    stopSelf()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, resultData: Intent) {

        if (isCapturing) return

        val manager = getSystemService(
            Context.MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        projection = manager.getMediaProjection(resultCode, resultData)

        val mediaProjection = projection
            ?: throw IllegalStateException("MediaProjection unavailable")

        val metrics = DisplayMetrics()

        @Suppress("DEPRECATION")
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)

        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        if (width <= 0 || height <= 0) {
            throw IllegalStateException("Invalid screen dimensions")
        }

        imageReader = ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            2
        )

        imageReader?.setOnImageAvailableListener({ reader ->

            var image: Image? = null

            try {
                image = reader.acquireLatestImage()

                if (image != null && isCapturing) {
                    frameCount++

                    // Process every third frame to reduce phone load.
                    if (frameCount % 3L == 0L && openCvReady) {
                        processFrame(image)
                    }

                    if (frameCount % 60L == 0L) {
                        Log.i(
                            TAG,
                            "Frames received: $frameCount, " +
                                "processed: $processedCount"
                        )
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Frame processing error", e)
            } finally {
                image?.close()
            }

        }, workerHandler)

        mediaProjection.registerCallback(
            projectionCallback,
            workerHandler
        )

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "8BallPoolAIScreen",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            workerHandler
        )

        if (virtualDisplay == null) {
            throw IllegalStateException("VirtualDisplay creation failed")
        }

        isCapturing = true
        frameCount = 0L
        processedCount = 0L

        Log.i(TAG, "Capture started: ${width}x${height}")

    }
    private fun processFrame(image: Image) {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        val width = image.width
        val height = image.height

        if (pixelStride != 4) return

        val rowBytes = width * 4
        val rgbaBytes = ByteArray(rowBytes * height)
        val rowBuffer = ByteArray(rowBytes)

        try {
            for (y in 0 until height) {
                buffer.position(y * rowStride)
                buffer.get(rowBuffer, 0, rowBytes)

                System.arraycopy(
                    rowBuffer, 0,
                    rgbaBytes, y * rowBytes,
                    rowBytes
                )
            }

            val bitmap = Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
            )

            try {
                bitmap.copyPixelsFromBuffer(
                    ByteBuffer.wrap(rgbaBytes)
                )

                val detectedBalls = BoardDetector.detect(bitmap)
                val detectedAimLine = WhiteAimLineDetector.detect(
                    bitmap,
                    detectedBalls
                )

                LiveBoardState.update(
                    detectedBalls,
                    width,
                    height,
                    detectedAimLine
                )

                processedCount++

                if (processedCount % 30L == 0L) {
                    Log.i(
                        TAG,
                        "Processed=$processedCount, " +
                            "Detected balls=${detectedBalls.size}"
                    )
                }
            } finally {
                bitmap.recycle()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Bitmap detection failed", e)
        }
    }
    private fun startForegroundNotification() {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("8 Ball Pool AI")
            .setContentText("Live screen image processing is running")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Screen Capture",
                NotificationManager.IMPORTANCE_LOW
            )

            val notificationManager =
                getSystemService(NotificationManager::class.java)

            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun releaseCapture() {

        isCapturing = false
LiveBoardState.clear()
        try {
            virtualDisplay?.release()
        } catch (e: Exception) {
            Log.e(TAG, "VirtualDisplay cleanup error", e)
        }
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (e: Exception) {
            Log.e(TAG, "ImageReader cleanup error", e)
        }
        imageReader = null

        try {
            projection?.unregisterCallback(projectionCallback)
            projection?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Projection cleanup error", e)
        }
        projection = null

        Log.i(TAG, "Screen capture released")
    }

    override fun onDestroy() {
        releaseCapture()

        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
