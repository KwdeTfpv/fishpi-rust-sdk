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

    fun rhyPicThumbnail(url: String, width: Int, height: Int? = null): String {
        if (width !in 1..1024) return url
        if (!publicRhyPic.matches(url)) return url
        if (height != null && height in 1..1024) return "$url?imageView2/1/w/$width/h/$height"
        return "$url?imageView2/2/w/$width"
    }

    fun imageThumbnail(url: String, width: Int, height: Int? = null): String {
        if (width !in 1..1024) return url
        val scaledWidth = (width * 2).coerceAtMost(1024)
        val scaledHeight = height?.takeIf { it > 0 }?.let { (it * 2).coerceAtMost(1024) }
        return rhyPicThumbnail(url, scaledWidth, scaledHeight)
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
        if (source.substringBefore('?').endsWith(".gif", ignoreCase = true)) return chain.proceed()
        val width = (chain.size.width as? Dimension.Pixels)?.px?.takeIf { it > 0 } ?: return chain.proceed()
        val height = (chain.size.height as? Dimension.Pixels)?.px?.takeIf { it > 0 }
        val rewritten = FishPiImageUrls.rhyPicThumbnail(source, width.coerceAtMost(1024), height?.coerceAtMost(1024))
        if (rewritten == source) return chain.proceed()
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
                    add(FishPiImageThumbnailInterceptor())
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
