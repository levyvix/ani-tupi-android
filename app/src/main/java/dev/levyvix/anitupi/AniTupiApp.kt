package dev.levyvix.anitupi

import android.app.Application
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dev.levyvix.anitupi.data.net.Http

class AniTupiApp :
    Application(),
    Configuration.Provider {
    lateinit var container: AppContainer
        private set

    /** WorkManager starts only when airing downloads are configured (on-demand init). */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        SingletonImageLoader.setSafe { context: PlatformContext ->
            ImageLoader
                .Builder(context)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { Http.client })) }
                .crossfade(true)
                .build()
        }
    }
}
