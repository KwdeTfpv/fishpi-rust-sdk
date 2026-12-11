package dev.fishpi.mobile.feature.profile

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.fishpi.mobile.data.MemberIdentity
import dev.fishpi.mobile.data.MemberMedal
import dev.fishpi.mobile.data.MemberProfiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal data class ProfileMedal(val id: String, val name: String, val type: String, val description: String, val expiresAt: Long, val displayed: Boolean?)
internal fun MemberMedal.presentation() = ProfileMedal(id, name, type, description, expiresAt, displayed)

internal data class MedalArt(val icon: ImageBitmap?, val bar: Int?, val ink: Int?)

private val medalArt = object : LinkedHashMap<String, MedalArt>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MedalArt>?) = size > 256
}

private val iconPattern = Regex("""href="data:image/[A-Za-z0-9.+-]+;base64,([^"]+)"""")
private val stopPattern = Regex("""id="(medal-bar|medal-text)"[\s\S]{0,400}?stop-color="(#[0-9A-Fa-f]{3,8})"""")

internal class ProfileMedalImages(handle: Long, private val publicOwner: MemberIdentity?) {
    private val member = MemberProfiles(handle)
    private val key = (publicOwner?.id ?: "self") + ":"

    fun cached(medal: ProfileMedal): MedalArt? = synchronized(medalArt) { medalArt[key + medal.id] }

    suspend fun load(medal: ProfileMedal): MedalArt {
        cached(medal)?.let { return it }
        val art = imageGate.withPermit {
            var failure: Exception? = null
            for (attempt in 0..1) {
                try {
                    return@withPermit fetch(medal)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = e
                    if (attempt == 0) delay(350)
                }
            }
            throw failure ?: IllegalStateException("勋章图片读取失败")
        }
        synchronized(medalArt) { medalArt[key + medal.id] = art }
        return art
    }

    private suspend fun fetch(medal: ProfileMedal): MedalArt {
        val svg = String(member.medalImage(publicOwner?.name, medal.id), Charsets.UTF_8)
        val stops = stopPattern.findAll(svg).toList().associate { it.groupValues[1] to parseColor(it.groupValues[2]) }
        return MedalArt(
            icon = iconPattern.find(svg)?.groupValues?.getOrNull(1)?.let(::decodeImage)?.let { bytes ->
                withContext(Dispatchers.Default) { decodeBitmap(bytes) }
            },
            bar = stops["medal-bar"],
            ink = stops["medal-text"],
        )
    }

    companion object {
        private val imageGate = Semaphore(2)
    }
}

private fun decodeImage(raw: String): ByteArray? = try {
    Base64.decode(raw, Base64.DEFAULT)
} catch (_: IllegalArgumentException) {
    null
}

private fun decodeBitmap(bytes: ByteArray): ImageBitmap? = try {
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
} catch (_: Exception) {
    null
}

private fun parseColor(raw: String): Int = try {
    when (raw.length) {
        4 -> 0xFF000000.toInt() or
            (raw[1].digit() * 17 shl 16 or (raw[2].digit() * 17 shl 8) or (raw[3].digit() * 17))
        7 -> 0xFF000000.toInt() or raw.substring(1).toInt(16)
        9 -> raw.substring(1).toLong(16).toInt()
        else -> 0
    }
} catch (_: NumberFormatException) {
    0
}

private fun Char.digit(): Int = this - '0'
