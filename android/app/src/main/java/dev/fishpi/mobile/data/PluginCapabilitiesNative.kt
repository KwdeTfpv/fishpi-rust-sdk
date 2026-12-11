package dev.fishpi.mobile.data

internal object PluginCapabilitiesNative {
    init { System.loadLibrary("fishpi_sdk") }

    external fun progress(handle: Long, page: Int, size: Int): String
    external fun levels(handle: Long, id: String): String
    external fun records(handle: Long, id: String, page: Int, size: Int): String
    external fun ranking(handle: Long, id: String, page: Int, size: Int): String
    external fun call(handle: Long, method: String, args: String): String
    external fun catalog(): String
}
