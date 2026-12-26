package dev.fishpi.mobile

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.Extras
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.intercept.Interceptor
import coil3.annotation.ExperimentalCoilApi
import coil3.network.DeDupeConcurrentRequestStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.Dimension
import coil3.svg.SvgDecoder
import okhttp3.Interceptor as OkHttpInterceptor
import okhttp3.OkHttpClient

internal val FishPiOriginalImage = Extras.Key(false)

private val secureScheme = OkHttpInterceptor { chain ->
    val request = chain.request()
    val url = request.url
    if (url.scheme == "http") {
        chain.proceed(request.newBuilder().url(url.newBuilder().scheme("https").build()).build())
    } else {
        chain.proceed(request)
    }
}

internal object FishPiImageUrls {
    private val publicRhyPic = Regex("""^https://file\.fishpi\.cn/[^?#\s"<>\\]+\.(?:png|jpe?g|gif|webp|bmp|avif|heic|tiff?)$""", RegexOption.IGNORE_CASE)

    fun preview(url: String, width: Int = 1024, height: Int? = null): String {
        if (!publicRhyPic.matches(url) || url.endsWith(".gif", ignoreCase = true)) return url
        val edge = when (maxOf(width, height ?: width)) {
            in 1..96 -> 96
            in 97..192 -> 192
            in 193..256 -> 256
            else -> 1024
        }
        val format = when (url.substringAfterLast('.').lowercase()) {
            "png", "jpg", "jpeg", "bmp" -> "/format/webp"
            else -> ""
        }
        return "$url?imageView2/2/w/$edge/h/$edge$format"
    }
}

private val imageClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .addInterceptor(secureScheme)
        .build()
}

private class FishPiImageThumbnailInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        if (request.extras[FishPiOriginalImage] == true) return chain.proceed()
        val source = request.data as? String ?: return chain.proceed()
        val width = (chain.size.width as? Dimension.Pixels)?.px ?: return chain.proceed()
        val height = (chain.size.height as? Dimension.Pixels)?.px
        val preview = FishPiImageUrls.preview(source, width, height)
        if (preview == source) return chain.proceed()
        val result = chain.withRequest(request.newBuilder().data(preview).build()).proceed()
        if (result !is ErrorResult) return result
        val error = result.throwable
        val unsupported = error is coil3.network.HttpException && error.response.code in setOf(400, 404, 415, 422)
        return if (unsupported || error is IllegalArgumentException) chain.proceed() else result
    }
}

@Composable
internal fun rememberFishPiImageLoader(): ImageLoader {
    val context = LocalContext.current
    return remember(context) {
        FishPiImageLoaderHolder.get(context.applicationContext)
    }
}

private object FishPiImageLoaderHolder {
    @Volatile
    private var shared: ImageLoader? = null

    @OptIn(ExperimentalCoilApi::class)
    fun get(context: Context): ImageLoader {
        return shared ?: synchronized(this) {
            shared ?: ImageLoader.Builder(context)
                .components {
                    add(FishPiImageThumbnailInterceptor())
                    add(OkHttpNetworkFetcherFactory(
                        callFactory = { imageClient },
                        concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() },
                    ))
                    if (Build.VERSION.SDK_INT >= 28) {
                        add(AnimatedImageDecoder.Factory())
                    } else {
                        add(GifDecoder.Factory())
                    }
                    add(SvgDecoder.Factory())
                }
                .build()
                .also { shared = it }
        }
    }
}
