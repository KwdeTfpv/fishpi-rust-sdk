package dev.fishpi.mobile.data

internal object NoticeNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun page(owner: Long, group: String, status: String, page: Int): String
    external fun counts(owner: Long): String
    external fun detail(owner: Long, id: String): String
    external fun change(owner: Long, action: String, target: String, key: String): String
}
