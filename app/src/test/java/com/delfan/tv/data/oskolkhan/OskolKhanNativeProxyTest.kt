package com.delfan.tv.data.oskolkhan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OskolKhanNativeProxyTest {

    @Test
    fun validatesProxyPorts() {
        assertTrue(OskolKhanNativeProxy.isValidPort(1024))
        assertTrue(OskolKhanNativeProxy.isValidPort(8080))
        assertFalse(OskolKhanNativeProxy.isValidPort(80))
        assertFalse(OskolKhanNativeProxy.isValidPort(70000))
    }

    @Test
    fun buildsVerifiedLocalProxyUrls() {
        assertEquals(
            "http://127.0.0.1:1180/",
            OskolKhanNativeProxy.localProxyBaseUrl(1180),
        )
        assertEquals(
            "http://127.0.0.1:1180/Ca8dA",
            OskolKhanNativeProxy.localMediaBaseUrl(1180),
        )
        assertNull(OskolKhanNativeProxy.localProxyBaseUrl(99))
        assertNull(OskolKhanNativeProxy.localMediaBaseUrl(99))
    }

    @Test
    fun nativeProxyIsNotIntegrated() {
        assertFalse(OskolKhanNativeProxy.IS_INTEGRATED)
        assertEquals("x-oskol-pt", OskolKhanNativeProxy.HEADER_NAME)
        assertEquals("/Ca8dA", OskolKhanNativeProxy.MEDIA_PATH_PREFIX)
    }

    @Test
    fun lifecycleStartIsUnavailable() {
        val lifecycle = OskolKhanProxyLifecycle()
        assertEquals(OskolKhanProxyLifecycle.State.UNAVAILABLE, lifecycle.state.value)
        assertFalse(lifecycle.isRunning())

        val result = lifecycle.start(1180)
        assertTrue(result.isFailure)
        assertEquals(OskolKhanProxyLifecycle.State.UNAVAILABLE, lifecycle.state.value)
        assertFalse(lifecycle.isRunning())
    }

    @Test
    fun lifecycleRejectsInvalidPort() {
        val lifecycle = OskolKhanProxyLifecycle()
        val result = lifecycle.start(80)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }
}
