package mir.oslav.adrevenue.ui.gallery

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.jet.admob.AdMobAdsUtil
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class SdkAvailability { Ready, Offline, Failed }

/** Serialize startup across activity recreation. Never keep an Activity or an ad in this scope. */
@Singleton
internal class GallerySdk @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val startup = Mutex()

    suspend fun prepare(): SdkAvailability = withContext(context = Dispatchers.IO) {
        try {
            val network = context.getSystemService(ConnectivityManager::class.java)
            val capabilities = network.getNetworkCapabilities(network.activeNetwork)
            if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) {
                return@withContext SdkAvailability.Offline
            }
            startup.withLock {
                if (!MobileAds.isInitialized) {
                    MobileAds.initialize(
                        context,
                        InitializationConfig.Builder(AdMobAdsUtil.TestIds.SAMPLE_APP_ID).build(),
                    )
                }
            }
            if (MobileAds.isInitialized) SdkAvailability.Ready else SdkAvailability.Failed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            SdkAvailability.Failed
        }
    }
}

@HiltViewModel
internal class GalleryViewModel @Inject constructor(
    private val sdk: GallerySdk,
) : ViewModel() {
    suspend fun prepareTestAd(): SdkAvailability = sdk.prepare()
}
