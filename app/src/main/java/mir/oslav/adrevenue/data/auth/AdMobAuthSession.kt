package mir.oslav.adrevenue.data.auth

import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mir.oslav.adrevenue.data.network.AdMobApiException

@Singleton
class AdMobAuthSession @Inject constructor(authClient: AdMobAuthClient) {
    private val _accessToken = MutableStateFlow(authClient.initialAccessToken)
    val accessToken: StateFlow<String?> = _accessToken.asStateFlow()
    private val _reconnectRequired = MutableStateFlow(false)
    val reconnectRequired = _reconnectRequired.asStateFlow()
    private val _reconnectFailed = MutableStateFlow(false)
    val reconnectFailed = _reconnectFailed.asStateFlow()
    private val _authorizing = MutableStateFlow(false)
    val authorizing = _authorizing.asStateFlow()

    // Process memory only. The provider may otherwise return its cached rejected token.
    var rejectedToken: String? = null
        private set
    private var activeRequest: String? = null
    var resolution: Resolution? = null
        private set

    data class Resolution(val id: String, val target: String)

    fun begin(): String? {
        if (activeRequest != null) return null
        _reconnectFailed.value = false
        _authorizing.value = true
        return UUID.randomUUID().toString().also { activeRequest = it }
    }

    fun isActive(request: String) = activeRequest == request

    fun awaitResolution(id: String, target: String): Resolution {
        check(isActive(id))
        return Resolution(id, target).also { resolution = it }
    }

    fun acceptsResolution(attempt: Resolution) = isActive(attempt.id) && resolution == attempt

    private fun finish() {
        activeRequest = null
        resolution = null
        _authorizing.value = false
    }

    fun setAccessToken(accessToken: String) {
        rejectedToken = null
        _reconnectFailed.value = false
        _accessToken.value = accessToken
        _reconnectRequired.value = false
        finish()
    }

    fun rejectIfUnauthorized(token: String, failure: Throwable): Boolean {
        if (token != accessToken.value || !failure.isAdMobAuthorizationFailure()) return false
        rejectedToken = token
        _reconnectRequired.value = true
        _accessToken.value = null
        return true
    }

    fun authorizationFailed(failed: Boolean) {
        _reconnectFailed.value = failed
        _reconnectRequired.value = true
        _accessToken.value = null
        finish()
    }

    fun clear() {
        _reconnectFailed.value = false
        rejectedToken = null
        _accessToken.value = null
        _reconnectRequired.value = false
        finish()
    }
}

// Other 403s can indicate quota or publisher permission issues.
internal fun Throwable.isAdMobAuthorizationFailure(): Boolean =
    this is AdMobApiException && (responseCode == 401 ||
        (responseCode == 403 && responseBody.contains("ACCESS_TOKEN_SCOPE_INSUFFICIENT")))
