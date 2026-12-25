package dev.fishpi.mobile.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import java.io.File
import java.security.Signature
import java.security.cert.CertificateFactory
import org.json.JSONObject

internal class UpdateVerification(private val context: Context) {
    private val manager = context.packageManager
    @Suppress("DEPRECATION")
    private val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION")
    private val installed = manager.getPackageInfo(context.packageName, flags)
    private val signer = installed.signer()
    private val key = CertificateFactory.getInstance("X.509").generateCertificate(signer.inputStream()).publicKey

    @Suppress("DEPRECATION")
    private fun PackageInfo.signer(): ByteArray {
        val certificates = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
        return certificates?.singleOrNull()?.toByteArray() ?: error("无法确认应用签名")
    }

    fun payload(raw: String): JSONObject {
        val envelope = JSONObject(raw)
        val bytes = Base64.decode(envelope.getString("payload"), Base64.DEFAULT)
        val signature = Base64.decode(envelope.getString("signature"), Base64.DEFAULT)
        val algorithm = when (key.algorithm) {
            "RSA" -> "SHA256withRSA"
            "EC" -> "SHA256withECDSA"
            else -> error("不支持当前应用的签名类型")
        }
        val verifier = Signature.getInstance(algorithm)
        verifier.initVerify(key)
        verifier.update(bytes)
        check(verifier.verify(signature)) { "更新清单签名不匹配" }
        return JSONObject(bytes.toString(Charsets.UTF_8))
    }

    @Suppress("DEPRECATION")
    fun verifyApk(file: File, info: ReleaseUpdateInfo) {
        val archive = manager.getPackageArchiveInfo(file.absolutePath, flags) ?: error("无法读取安装包或签名无效")
        check(archive.packageName == context.packageName) { "安装包与当前应用不匹配" }
        check(archive.signer().contentEquals(signer)) { "安装包与当前应用签名不同，无法覆盖安装" }
        val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        check(archive.versionName == info.versionName && (info.versionCode == null || code == info.versionCode.toLong())) {
            "安装包版本与发布信息不一致"
        }
    }
}
