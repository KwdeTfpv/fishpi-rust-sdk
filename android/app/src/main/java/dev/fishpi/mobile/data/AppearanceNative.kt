package dev.fishpi.mobile.data

internal object AppearanceNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun equipped(handle: Long): String
    external fun equip(handle: Long, bubble: String, frame: String, key: String): String
    external fun catalog(handle: Long): String
    external fun bubbles(handle: Long): String
    external fun inventory(handle: Long): String
    external fun membership(handle: Long): String
    external fun purchase(handle: Long, id: String, days: Int, revision: Long, points: Long, key: String): String
}
