package com.example.eightballai.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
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
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.example.eightballai.OfflineLock
import com.example.eightballai.vision.BallTracker
import com.example.eightballai.vision.BoardDetector
import com.example.eightballai.vision.LiveBoardState
import com.example.eightballai.vision.TableDetector
import com.example.eightballai.vision.WhiteAimLineDetector
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import java.nio.ByteBuffer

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
    private var displayManager: DisplayManager? = null

    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null

    private val tracker = BallTracker()
    private val offlineLock by lazy {
        OfflineLock(this) {
            releaseCapture()
            stopSelf()
        }
    }

    // Reusable frame buffers to minimize GC pressure at 2400x1080.
    private var rowBuffer: ByteArray? = null
    private var rgbaBytes: ByteArray? = null
    private var rgbaBuffer: ByteBuffer? = null
    private var reusableBitmap: Bitmap? = null
    private var bufferWidth = 0
    private var bufferHeight = 0

    @Volatile
    private var isCapturing = false

    private var captureWidth = 0
    private var captureHeight = 0
    private var captureDensity = 0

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

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (isCapturing) {
                workerHandler?.post { syncCaptureSizeIfNeeded() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        workerThread = HandlerThread("PoolScreenCapture").apply {
            start()
        }
        workerHandler = Handler(workerThread!!.looper)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager?.registerDisplayListener(displayListener, workerHandler)

        openCvReady = try {
            OpenCVLoader.initLocal()
        } catch (e: Exception) {
            Log.e(TAG, "OpenCV initialization failed", e)
            false
        }

        LiveBoardState.setCaptureStatus(if (openCvReady) "OpenCV ready; waiting for screen permission" else "ERROR: OpenCV initialization failed")
        Log.i(TAG, "OpenCV ready: $openCvReady")
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isCapturing) {
            workerHandler?.post { syncCaptureSizeIfNeeded() }
        }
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
                    LiveBoardState.setCaptureStatus("ERROR: screen capture permission data missing")
                    Log.e(TAG, "Screen capture permission missing")
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundNotification()

                if (OfflineLock.isOnline(this)) {
                    OfflineLock.showBlocked(this)
                    stopSelf()
                    return START_NOT_STICKY
                }
                offlineLock.watch()
                LiveBoardState.setCaptureStatus("Screen permission accepted; starting capture...")

                try {
                    startCapture(resultCode, resultData)
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to start capture", e)
                    LiveBoardState.setCaptureStatus("ERROR starting capture: ${e.javaClass.simpleName}: ${e.message ?: "unknown"}")
                    releaseCapture()
                    stopSelf()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun getRealScreenSize(): Triple<Int, Int, Int> {
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.densityDpi

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), density)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
        }
    }

    private fun ensureBuffers(width: Int, height: Int) {
        if (bufferWidth == width && bufferHeight == height && reusableBitmap != null && !reusableBitmap!!.isRecycled) {
            return
        }
        releaseBuffers()
        val rowBytes = width * 4
        val bytes = ByteArray(rowBytes * height)
        rowBuffer = ByteArray(rowBytes)
        rgbaBytes = bytes
        rgbaBuffer = ByteBuffer.wrap(bytes)
        reusableBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bufferWidth = width
        bufferHeight = height
    }

    private fun releaseBuffers() {
        reusableBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        reusableBitmap = null
        rowBuffer = null
        rgbaBytes = null
        rgbaBuffer = null
        bufferWidth = 0
        bufferHeight = 0
    }

    private fun attachImageListener(reader: ImageReader) {
        reader.setOnImageAvailableListener({ r ->
            var image: Image? = null

            try {
                image = r.acquireLatestImage()

                if (image != null && isCapturing) {
                    val imgW = image.width
                    val imgH = image.height
                    val (realW, realH, _) = getRealScreenSize()

                    // If orientation changed, close this stale frame first and resize the display.
                    if (realW > 0 && realH > 0 && (imgW != realW || imgH != realH)) {
                        image.close()
                        image = null
                        syncCaptureSizeIfNeeded()
                        return@setOnImageAvailableListener
                    }

                    frameCount++

                    // Process every second frame for responsive tracking while keeping thermals low.
                    if (frameCount % 2L == 0L && openCvReady) {
                        processFrame(image)
                    }

                    if (frameCount % 60L == 0L) {
                        Log.i(
                            TAG,
                            "Frames received: $frameCount, " +
                                "processed: $processedCount, " +
                                "size: ${imgW}x${imgH}"
                        )
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Frame processing error", e)
            } finally {
                image?.close()
            }
        }, workerHandler)
    }

    private fun syncCaptureSizeIfNeeded() {
        val display = virtualDisplay ?: return
        if (!isCapturing) return

        val (width, height, density) = getRealScreenSize()
        if (width <= 0 || height <= 0) return
        if (width == captureWidth && height == captureHeight && density == captureDensity) {
            return
        }

        val oldReader = imageReader

        try {
            val newReader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                2
            )
            attachImageListener(newReader)

            oldReader?.setOnImageAvailableListener(null, null)
            display.resize(width, height, density)
            display.setSurface(newReader.surface)

            imageReader = newReader
            captureWidth = width
            captureHeight = height
            captureDensity = density

            releaseBuffers()
            TableDetector.reset()
            tracker.reset()
            LiveBoardState.clear()
            oldReader?.close()

            Log.i(TAG, "Capture resized for orientation change: ${width}x${height}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to resize capture surface", e)
        }
    }

    private fun startCapture(resultCode: Int, resultData: Intent) {

        if (isCapturing) return

        val manager = getSystemService(
            Context.MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        projection = manager.getMediaProjection(resultCode, resultData)

        val mediaProjection = projection
            ?: throw IllegalStateException("MediaProjection unavailable")

        val (width, height, density) = getRealScreenSize()

        if (width <= 0 || height <= 0) {
            throw IllegalStateException("Invalid screen dimensions")
        }

        val reader = ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            2
        )
        attachImageListener(reader)
        imageReader = reader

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
            reader.surface,
            null,
            workerHandler
        )

        if (virtualDisplay == null) {
            throw IllegalStateException("VirtualDisplay creation failed")
        }

        captureWidth = width
        captureHeight = height
        captureDensity = density
        isCapturing = true
        frameCount = 0L
        processedCount = 0L

        LiveBoardState.setCaptureStatus("Capture running (${width}x${height}); waiting for first frame")
        Log.i(TAG, "Capture started: ${width}x${height}")
    }

    private fun processFrame(image: Image) {
        val width = image.width
        val height = image.height

        // Ignore portrait frames so a landscape game is never analyzed while letterboxed.
        if (width < height) {
            LiveBoardState.setCaptureStatus("Capture active, but screen is portrait; rotate to landscape")
            LiveBoardState.clear()
            return
        }

        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        if (pixelStride != 4) return

        val startMs = SystemClock.elapsedRealtime()
        ensureBuffers(width, height)

        val bytes = rgbaBytes ?: return
        val row = rowBuffer ?: return
        val byteBuf = rgbaBuffer ?: return
        val bitmap = reusableBitmap ?: return

        val rowBytes = width * 4
        val rgbaMat = Mat()

        try {
            buffer.rewind()
            if (rowStride == rowBytes && buffer.remaining() >= bytes.size) {
                buffer.get(bytes, 0, bytes.size)
            } else {
                for (y in 0 until height) {
                    val offset = y * rowStride
                    if (offset + rowBytes > buffer.limit()) break
                    buffer.position(offset)
                    buffer.get(row, 0, rowBytes)
                    System.arraycopy(row, 0, bytes, y * rowBytes, rowBytes)
                }
            }

            byteBuf.rewind()
            bitmap.copyPixelsFromBuffer(byteBuf)

            // Convert once and share the RGBA Mat between TableDetector and BoardDetector.
            Utils.bitmapToMat(bitmap, rgbaMat)

            val table = TableDetector.detectFromRgba(rgbaMat, width, height)
            if (table == null) {
                LiveBoardState.setCaptureStatus("Capture active (${width}x${height}); pool table not detected")
                tracker.reset()
                LiveBoardState.update(
                    table = null,
                    balls = emptyList(),
                    width = width,
                    height = height,
                    aimLine = null,
                    processingMs = SystemClock.elapsedRealtime() - startMs
                )
                return
            }

            LiveBoardState.setCaptureStatus("Table detected; analyzing balls...")
            val rawBalls = BoardDetector.detectFromRgba(bitmap, rgbaMat, width, height, table)
            val trackedBalls = tracker.update(rawBalls)
            val detectedAimLine = WhiteAimLineDetector.detect(
                bitmap,
                trackedBalls.map { it.toLegacyBall() }
            )

            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            LiveBoardState.update(
                table = table,
                balls = trackedBalls,
                width = width,
                height = height,
                aimLine = detectedAimLine,
                processingMs = elapsedMs
            )

            LiveBoardState.setCaptureStatus("LIVE: table detected, ${trackedBalls.size} balls, ${elapsedMs}ms")
            processedCount++

            if (processedCount % 30L == 0L) {
                Log.i(
                    TAG,
                    "Processed=$processedCount, tableConf=${"%.2f".format(table.confidence)}, " +
                        "balls=${trackedBalls.size}, ms=$elapsedMs"
                )
            }
        } catch (e: Exception) {
            LiveBoardState.setCaptureStatus("ERROR analyzing frame: ${e.javaClass.simpleName}: ${e.message ?: "unknown"}")
            Log.e(TAG, "Frame analysis failed", e)
        } finally {
            rgbaMat.release()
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
        captureWidth = 0
        captureHeight = 0
        captureDensity = 0
        TableDetector.reset()
        tracker.reset()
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

        releaseBuffers()
        Log.i(TAG, "Screen capture released")
    }

    override fun onDestroy() {
        offlineLock.stop()
        displayManager?.unregisterDisplayListener(displayListener)
        displayManager = null

        releaseCapture()

        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
