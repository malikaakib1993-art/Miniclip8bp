package com.example.eightballai

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.eightballai.capture.CaptureService
import com.example.eightballai.overlay.AimOverlayService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The screen guide must stop whenever the phone has a connection. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OfflineLockTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    private fun goOffline() {
        for (network in manager.allNetworks) shadowOf(manager).setNetworkCapabilities(network, null)
        assertFalse(OfflineLock.isOnline(context))
    }

    private fun goOnline() {
        val capabilities = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, capabilities)
        assertTrue(OfflineLock.isOnline(context))
    }

    private fun connectionAppears() {
        val callbacks = shadowOf(manager).networkCallbacks.toList()
        assertEquals(1, callbacks.size)
        callbacks.forEach { it.onAvailable(manager.activeNetwork!!) }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun overlayDoesNotStartOnline() {
        goOnline()
        val service = Robolectric.buildService(AimOverlayService::class.java).create()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
        service.destroy()
    }

    @Test
    fun overlayStopsWhenAConnectionAppears() {
        goOffline()
        val service = Robolectric.buildService(AimOverlayService::class.java).create()
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        connectionAppears()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
        assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
    }

    @Test
    fun captureDoesNotStartOnline() {
        goOnline()
        val intent = Intent(context, CaptureService::class.java)
            .setAction(CaptureService.ACTION_START)
            .putExtra(CaptureService.EXTRA_RESULT_CODE, Activity.RESULT_OK)
            .putExtra(CaptureService.EXTRA_RESULT_DATA, Intent())
        val service = Robolectric.buildService(CaptureService::class.java, intent).create().startCommand(0, 1)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("locked"))
        assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
        service.destroy()
    }
}
