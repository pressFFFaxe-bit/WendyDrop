package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.util.FileStorageHelper
import com.example.util.NetworkUtils
import com.example.util.QrCodeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("WendyDrop", appName)
    }

    @Test
    fun `parse hub and pc qr payloads accurately`() {
        val hub = QrCodeUtils.parseHubQr("WENDYDROP_HUB:192.168.43.1:8080")
        assertNotNull(hub)
        assertEquals("192.168.43.1", hub?.ip)
        assertEquals(8080, hub?.port)

        val pc = QrCodeUtils.parsePcQr("WENDYDROP_PC:192.168.1.42:8765:48291")
        assertNotNull(pc)
        assertEquals("192.168.1.42", pc?.ip)
        assertEquals(8765, pc?.port)
        assertEquals("48291", pc?.pin)

        assertNull(QrCodeUtils.parsePcQr("WENDYDROP_PC:127.0.0.1:8765:48291"))
        assertNull(QrCodeUtils.parsePcQr("WENDYDROP_PC:192.168.1.42:8765:123"))
        assertNull(QrCodeUtils.parseHubQr("NEARDROP:4821"))
    }

    @Test
    fun `validate lan ipv4 addresses and sanitize filenames`() {
        assertTrue(NetworkUtils.isValidLanIpv4("192.168.0.10"))
        assertFalse(NetworkUtils.isValidLanIpv4("127.0.0.1"))
        assertFalse(NetworkUtils.isValidLanIpv4("999.1.1.1"))
        assertEquals("report_12_30.pdf", FileStorageHelper.sanitizeFileName("../../report_12:30.pdf"))
    }
}
