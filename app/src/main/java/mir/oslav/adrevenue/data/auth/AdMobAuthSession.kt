package mir.oslav.adrevenue.data.auth

import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mir.oslav.adrevenue.data.network.AdMobApiException

@Singleton
class AdMobAuthSession @Inject constructor(private val authClient: AdMobAuthClient) {
    private val _accessToken = MutableStateFlow(authClient.initialAccessToken)
    val accessToken: StateFlow<String?> = _accessToken.asStateFlow()
    private val _reconnectRequired = MutableStateFlow(false)
    val reconnectRequired = _reconnectRequired.asStateFlow()
    private val _reconnectFailed = MutableStateFlow(false)
    val reconnectFailed = _reconnectFailed.asStateFlow()
    private val _authorizing = MutableStateFlow(false)
    val authorizing = _authorizing.asStateFlow()

    // Process memory only. The provider may otherwise return its cached rejected token.
    @Volatile var rejectedToken: String? = null
        private set
    private val renewal = Mutex()
    // A previous login's response must never grant access after sign-out or a new attempt.
    @Volatile internal var generation = 0L
        private set
    private var activeRequest: String? = null
    var resolution: Resolution? = null
        private set

    data class Resolution(val id: String, val target: String)

    @Synchronized
    fun begin(): String? {
        if (activeRequest != null) return null
        generation++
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

    @Synchronized
    fun setAccessToken(accessToken: String) {
        generation++
        rejectedToken = null
        _reconnectFailed.value = false
        _accessToken.value = accessToken
        _reconnectRequired.value = false
        finish()
    }

    /** A restored account may have no in-memory token until its first network action. */
    internal suspend fun tokenForPublisherSelection(accountId: String): String? {
        accessToken.value?.let { return it }
        val attempt = begin() ?: return null
        try {
            val token = authClient.silentAccessToken(accountId)
            if (!isActive(attempt)) return null
            if (token == null) authorizationFailed(failed = false, requiresConsent = true)
            else setAccessToken(token)
            return token
        } finally {
            if (isActive(attempt)) authorizationFailed(failed = false)
        }
    }

    /** Retry an entire read once, before a rejected token reaches the cache or UI. */
    internal suspend fun <T> readWithRenewal(
        accountId: String,
        token: String,
        read: suspend (String) -> T,
    ): T {
        val started = generation
        try {
            return read(token)
        } catch (failure: AdMobApiException) {
            if (!failure.isAdMobAuthorizationFailure() || accountId.isBlank()) throw failure
            return renewal.withLock {
                if (started != generation || token != accessToken.value || authorizing.value) throw failure
                val replacement = try {
                    authClient.silentAccessToken(accountId, rejectedToken = token) ?: throw failure
                } catch (cancelled: CancellationException) {
                    // Play services can cancel its own task while the caller still needs an outcome.
                    currentCoroutineContext().ensureActive()
                    throw IOException("Token renewal was interrupted", cancelled)
                }
                currentCoroutineContext().ensureActive()
                if (started != generation) throw failure
                val result = try {
                    read(replacement)
                } catch (retry: AdMobApiException) {
                    // The provider may have cached the second token too.
                    synchronized(this) {
                        if (started == generation && retry.isAdMobAuthorizationFailure()) rejectedToken = replacement
                    }
                    throw retry
                }
                synchronized(this) {
                    if (started == generation) setAccessToken(replacement)
                }
                result
            }
        }
    }

    @Synchronized
    internal fun recoverFromWidget(started: Long, token: String) {
        if (started == generation && reconnectRequired.value && !authorizing.value) setAccessToken(token)
    }

    @Synchronized
    fun rejectIfUnauthorized(token: String, failure: Throwable): Boolean {
        if (token != accessToken.value || !failure.isAdMobAuthorizationFailure()) return false
        generation++
        rejectedToken = rejectedToken ?: token
        _reconnectRequired.value = true
        _accessToken.value = null
        return true
    }

    @Synchronized
    fun authorizationFailed(failed: Boolean, requiresConsent: Boolean = false) {
        if (requiresConsent) {
            _reconnectRequired.value = true
            _accessToken.value = null
        }
        _reconnectFailed.value = failed && reconnectRequired.value
        finish()
    }

    @Synchronized
    fun clear() {
        generation++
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
