package dev.fishpi.mobile.data.account

internal object EnrollmentNative {
    init { System.loadLibrary("fishpi_sdk") }

    external fun captchaOptions(): String
    external fun options(referral: String): String
    external fun requestSms(name: String, phone: String, inviteCode: String, referral: String, proof: String): String
    external fun complete(phone: String, code: String, password: String, role: Int, mbti: String, referral: String): String
}
