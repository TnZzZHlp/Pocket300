package com.yamibo.pocket300.api

import okhttp3.OkHttpClient

/**
 * Process-wide base [OkHttpClient] shared via [OkHttpClient.newBuilder] so all API,
 * image, font, and update clients reuse a single connection pool and dispatcher.
 */
internal object SharedHttpClients {
    val base: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient()
    }
}
