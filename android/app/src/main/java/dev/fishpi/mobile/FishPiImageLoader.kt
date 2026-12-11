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
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageResult
import coil3.size.Dimension
import coil3.svg.SvgDecoder
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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

private val imageClient: OkHttpClient by lazy {
    OkHttpClient.Builder().addInterceptor(secureScheme).build()
}

private val imagePath = Regex("""\.(png|jpe?g|webp|bmp|avif|heic|tiff?|gif)$""", RegexOption.IGNORE_CASE)

private val imageWidths = intArrayOf(120, 240, 360, 540, 720, 900, 1080, 1440)

private class FishPiImageVariantInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        if (request.extras[FishPiOriginalImage] == true) return chain.proceed()
        val source = request.data as? String ?: return chain.proceed()
        val url = source.toHttpUrlOrNull() ?: return chain.proceed()
        if (url.host != "file.fishpi.cn") return chain.proceed()
        if (url.query != null) return chain.proceed()
        if (!imagePath.containsMatchIn(url.encodedPath)) return chain.proceed()
        val width = (chain.size.width as? Dimension.Pixels)?.px ?: return chain.proceed()
        if (width <= 0) return chain.proceed()
        if (url.encodedPath.endsWith(".gif", ignoreCase = true)) return chain.proceed()
        val target = imageWidths.firstOrNull { it >= width } ?: imageWidths.last()
        val rewritten = source + "?imageView2/2/w/$target/format/webp"
        return chain.withRequest(request.newBuilder().data(rewritten).build()).proceed()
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

    fun get(context: Context): ImageLoader {
        return shared ?: synchronized(this) {
            shared ?: ImageLoader.Builder(context)
                .components {
                    add(FishPiImageVariantInterceptor())
                    add(OkHttpNetworkFetcherFactory(callFactory = { imageClient }))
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
