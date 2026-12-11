package dev.fishpi.mobile.data

internal object CareerNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun catalog(owner: Long, page: Int): String
    external fun overview(owner: Long, page: Int): String
    external fun detail(owner: Long, id: String): String
    external fun records(owner: Long, id: String, page: Int): String
    external fun ranking(owner: Long, id: String, page: Int): String
    external fun guide(owner: Long, id: String): String
    external fun primary(owner: Long, id: String, key: String): String
    external fun skip(owner: Long, key: String): String
    external fun privacy(owner: Long, preset: String, visibility: String, key: String): String
    external fun publicProfile(owner: Long, name: String): String
}
