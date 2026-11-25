package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.detection.QrBitmapHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @Test
    fun appNameMatchesQRShield() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("QRShield", appName)
    }

    @Test
    fun qrBitmapRoundTripDecodesWithZxing() {
        val payload = "https://examplebank.com/security/status"
        val bmp = QrBitmapHelper.generateQrBitmap(payload, sizePx = 320)
        assertNotNull(bmp)
        val decoded = QrBitmapHelper.decodeWithZxing(bmp!!)
        assertTrue(decoded.contains(payload))
    }
}
