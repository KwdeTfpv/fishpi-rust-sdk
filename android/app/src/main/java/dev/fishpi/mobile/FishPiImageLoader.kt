package dev.fishpi.mobile

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import okhttp3.Interceptor
import okhttp3.OkHttpClient

private val secureScheme = Interceptor { chain ->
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
