package com.example.eightballai.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.core.content.ContextCompat

object ScreenCaptureManager {

    const val REQUEST_CAPTURE = 8102

    fun requestPermission(activity: Activity) {
        val manager = activity.getSystemService(
            Context.MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        activity.startActivityForResult(
            manager.createScreenCaptureIntent(),
            REQUEST_CAPTURE
        )
    }

    fun startCapture(
        context: Context,
        resultCode: Int,
        data: Intent
    ) {
        val intent = Intent(context, CaptureService::class.java).apply {
            action = CaptureService.ACTION_START
            putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(CaptureService.EXTRA_RESULT_DATA, data)
        }

        ContextCompat.startForegroundService(context, intent)
    }

    fun stopCapture(context: Context) {
        val intent = Intent(context, CaptureService::class.java).apply {
            action = CaptureService.ACTION_STOP
        }

        context.startService(intent)
    }
}
