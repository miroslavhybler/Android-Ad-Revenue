package mir.oslav.adrevenue.ui

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import mir.oslav.adrevenue.data.network.AdMobApiException
import mir.oslav.adrevenue.data.PublisherUnavailable
import org.junit.Assert.*
import org.junit.Test

class RecoveryTest {
    @Test fun failuresAreActionableAndSanitized() {
        fun classify(error: Throwable) = UiMessage.fromThrowable(error, UiMessageKind.RefreshFailed).kind
        fun http(code: Int) = AdMobApiException(code, "", "", "unsafe")
        assertEquals(UiMessageKind.Timeout, classify(SocketTimeoutException()))
        assertEquals(UiMessageKind.Offline, classify(UnknownHostException()))
        assertEquals(UiMessageKind.AuthorizationRequired, classify(http(401)))
        assertEquals(UiMessageKind.RateLimited, classify(http(429)))
        assertEquals(UiMessageKind.Unavailable, classify(http(503)))
        assertEquals(UiMessageKind.NoPublisher, classify(PublisherUnavailable()))
        assertFalse(UiMessage.fromThrowable(http(400), UiMessageKind.RefreshFailed).toString().contains("unsafe"))
    }
}
