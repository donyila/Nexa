package com.delfan.tv.data.oskolkhan

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Verified constants and helpers for the OskolKhan native local proxy.
 *
 * The original application sends API and media requests through a local proxy
 * started by `libexo.so`. That proxy is proprietary, device-dependent, and is
 * not integrated into Nexa. See `analysis/OSKOLKHAN_NATIVE_PROXY.md`.
 *
 * This object keeps the verified URL shapes available for tests and diagnostics
 * without loading the native library or fabricating its handshake.
 */
object OskolKhanNativeProxy {
    const val HEADER_NAME = "x-oskol-pt"

    /** API path prefix used by the original application. */
    const val API_PATH_PREFIX = "/Ca8d5"

    /** Image and media path prefix used by the original application. */
    const val MEDIA_PATH_PREFIX = "/Ca8dA"

    /** First port tried by the original proxy services. */
    const val FIRST_PORT = 1180

    /** Number of ports scanned by the original proxy services. */
    const val PORT_SCAN_COUNT = 200

    /** Whether Nexa integrates the original native proxy. */
    const val IS_INTEGRATED = false

    fun isValidPort(port: Int): Boolean = port in 1024..65535

    /**
     * Builds the local proxy base URL verified in the original application:
     * `http://127.0.0.1:<port>/`.
     */
    fun localProxyBaseUrl(port: Int): String? {
        if (!isValidPort(port)) return null
        return "http://127.0.0.1:$port/"
    }

    /**
     * Builds the local media base URL verified in the original application:
     * `http://127.0.0.1:<port>/Ca8dA`.
     */
    fun localMediaBaseUrl(port: Int): String? {
        val base = localProxyBaseUrl(port) ?: return null
        return base.trimEnd('/') + MEDIA_PATH_PREFIX
    }
}

/**
 * Lifecycle wrapper for the OskolKhan native proxy.
 *
 * The original proxy cannot be reproduced safely in Nexa, so every start
 * attempt fails with a clear blocker and the state stays [State.UNAVAILABLE].
 */
class OskolKhanProxyLifecycle {
    enum class State {
        UNAVAILABLE,
    }

    private val _state = MutableStateFlow(State.UNAVAILABLE)
    val state: StateFlow<State> = _state.asStateFlow()

    fun isRunning(): Boolean = false

    /**
     * Always fails. Nexa does not bundle or call `libexo.so`.
     */
    fun start(port: Int): Result<Int> {
        if (!OskolKhanNativeProxy.isValidPort(port)) {
            return Result.failure(IllegalArgumentException("Invalid OskolKhan proxy port: $port"))
        }
        return Result.failure(
            IllegalStateException(
                "The OskolKhan native proxy is not integrated in Nexa. " +
                    "See analysis/OSKOLKHAN_NATIVE_PROXY.md."
            )
        )
    }

    fun stop() {
        // No-op: no native proxy is running.
    }
}
