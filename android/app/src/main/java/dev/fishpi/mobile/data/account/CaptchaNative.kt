package dev.fishpi.mobile.data.account

internal object CaptchaNative {
    init {
        System.loadLibrary("fishpi_sdk")
    }

    external fun install(handler: Any): String
}
