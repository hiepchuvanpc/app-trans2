package com.example.transapp.util

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Point
import android.view.WindowManager

/**
 * Class quản lý chụp màn hình sử dụng MediaProjection API
 */
class ScreenCaptureManager(private val context: Context) {
    companion object {
        private const val TAG = "ScreenCaptureManager"
        const val REQUEST_MEDIA_PROJECTION = 100

        // Singleton instance
        @Volatile private var instance: ScreenCaptureManager? = null

        fun getInstance(context: Context): ScreenCaptureManager {
            return instance ?: synchronized(this) {
                instance ?: ScreenCaptureManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var screenDensity: Int = 0
    private var screenWidth: Int = 0
    private var screenHeight: Int = 0
    private val handler = Handler(Looper.getMainLooper())

    // Callback interface
    interface OnScreenCaptureListener {
        fun onScreenCaptured(bitmap: Bitmap)
        fun onError(error: String)
    }

    init {
        // Lấy kích thước màn hình
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            // Cách mới và chính xác cho Android 11+
            val windowMetrics = wm.currentWindowMetrics
            val bounds = windowMetrics.bounds
            screenWidth = bounds.width()
            screenHeight = bounds.height()
        } else {
            // Cách cũ cho các phiên bản < 11
            @Suppress("DEPRECATION")
            val display = wm.defaultDisplay
            val size = Point()
            @Suppress("DEPRECATION")
            display.getRealSize(size)
            screenWidth = size.x
            screenHeight = size.y
        }
        screenDensity = context.resources.displayMetrics.densityDpi

        Log.d(TAG, "Screen size: $screenWidth x $screenHeight, density: $screenDensity")
    }

    /**
     * Khởi tạo MediaProjection từ kết quả của requestMediaProjectionPermission
     */
    fun setupMediaProjection(resultCode: Int, data: Intent) {
        val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = projectionManager.getMediaProjection(resultCode, data)
        Log.d(TAG, "MediaProjection initialized")
    }

    /**
     * Chụp toàn màn hình
     */
    fun captureScreen(listener: OnScreenCaptureListener) {
        if (mediaProjection == null) {
            listener.onError("MediaProjection not initialized. Request permission first.")
            return
        }

        try {
            // Tạo ImageReader để nhận frame
            imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)

            // Tạo VirtualDisplay để render màn hình vào Surface của ImageReader
            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "ScreenCapture",
                screenWidth, screenHeight, screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface, null, handler
            )

            // Delay một chút để đảm bảo VirtualDisplay đã được khởi tạo
            handler.postDelayed({
                // Lấy image từ ImageReader
                imageReader?.acquireLatestImage()?.use { image ->
                    val planes = image.planes
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * screenWidth

                    // Tạo bitmap từ buffer
                    val bitmap = Bitmap.createBitmap(
                        screenWidth + rowPadding / pixelStride,
                        screenHeight,
                        Bitmap.Config.ARGB_8888
                    )
                    bitmap.copyPixelsFromBuffer(buffer)

                    // Tạo bitmap với kích thước chính xác
                    val croppedBitmap = Bitmap.createBitmap(bitmap, 0, 0, screenWidth, screenHeight)
                    bitmap.recycle()

                    // Callback
                    listener.onScreenCaptured(croppedBitmap)

                    // Dọn dẹp
                    tearDown()
                } ?: run {
                    listener.onError("Failed to acquire image from screen capture")
                    tearDown()
                }
            }, 100)
        } catch (e: Exception) {
            Log.e(TAG, "Error capturing screen: ${e.message}")
            listener.onError("Error capturing screen: ${e.message}")
            tearDown()
        }
    }

    /**
     * Chụp một phần màn hình
     */
    fun captureScreenRegion(left: Int, top: Int, width: Int, height: Int, listener: OnScreenCaptureListener) {
        captureScreen(object : OnScreenCaptureListener {
            override fun onScreenCaptured(bitmap: Bitmap) {
                try {
                    // Đảm bảo tọa độ và kích thước nằm trong bitmap
                    val safeLeft = left.coerceIn(0, bitmap.width - 1)
                    val safeTop = top.coerceIn(0, bitmap.height - 1)
                    val safeWidth = width.coerceAtMost(bitmap.width - safeLeft)
                    val safeHeight = height.coerceAtMost(bitmap.height - safeTop)

                    if (safeWidth <= 0 || safeHeight <= 0) {
                        listener.onError("Invalid region dimensions")
                        bitmap.recycle()
                        return
                    }

                    // Cắt bitmap theo vùng đã chọn
                    val regionBitmap = Bitmap.createBitmap(
                        bitmap,
                        safeLeft,
                        safeTop,
                        safeWidth,
                        safeHeight
                    )

                    listener.onScreenCaptured(regionBitmap)
                    bitmap.recycle()
                } catch (e: Exception) {
                    Log.e(TAG, "Error cropping bitmap: ${e.message}")
                    listener.onError("Error cropping bitmap: ${e.message}")
                    bitmap.recycle()
                }
            }

            override fun onError(error: String) {
                listener.onError(error)
            }
        })
    }

    /**
     * Dọn dẹp resources
     */
    fun tearDown() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
    }

    /**
     * Giải phóng MediaProjection khi không cần nữa
     */
    fun release() {
        tearDown()
        mediaProjection?.stop()
        mediaProjection = null
    }
}
