package mir.oslav.adrevenue.ui.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.MockAdMobBackend
import mir.oslav.adrevenue.data.MockScenario
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.GoogleSignInMethod
import mir.oslav.adrevenue.data.auth.MockAuthClient
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.UiMessageKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuthViewModelRecoveryTest {
    private val cache by lazy {
        EntryPointAccessors.fromApplication(RuntimeEnvironment.getApplication(), MockEntryPoint::class.java).cache()
    }
    private val models = mutableListOf<AuthViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        models.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    // Rebuild the in-memory session as well as the ViewModel on every simulated process start.
    private suspend fun signedOutModel(state: SavedStateHandle): AuthViewModel {
        val scenario = MockScenario()
        val client = MockAuthClient(scenario)
        client.signOut()
        val session = AdMobAuthSession(client)
        val repository = AdMobRepository(MockAdMobBackend(scenario), cache, scenario, session)
        return AuthViewModel(repository, session, state).also { model ->
            models += model
            model.uiState.first { !it.isRestoring }
        }
    }

    private fun SavedStateHandle.copyForRestart() = SavedStateHandle(keys().associateWith { get<Any>(it) })

    @Test
    fun interruptedConsentRestoresOneErrorWithoutRestoringThePendingGoogleAccount() = runTest {
        val saved = SavedStateHandle()
        val original = signedOutModel(saved)
        assertTrue(original.signInStarted(GoogleSignInMethod.Button))
        original.googleAccountSelected(MockAdMobFixtures.user)
        original.waitingForConsent()
        assertFalse(original.signInStarted(GoogleSignInMethod.AccountSheet))
        original.viewModelScope.cancel()

        val restored = saved.copyForRestart()
        val state = signedOutModel(restored).uiState.value
        assertEquals(AuthStep.SignIn, state.step)
        assertEquals(AuthOperation.Idle, state.operation)
        assertNull(state.signedInUser)
        assertEquals(UiMessageKind.SignInFailed, state.message?.kind)
        assertEquals(R.string.auth_interrupted, state.message?.authRecovery?.message)
        assertNull(signedOutModel(restored.copyForRestart()).uiState.value.message)
    }

    @Test
    fun savedStageTracksThePickerAndThenTheAdMobRequest() = runTest {
        val saved = SavedStateHandle()
        val original = signedOutModel(saved)
        assertTrue(original.signInStarted(GoogleSignInMethod.AccountSheet))
        val picker = saved.copyForRestart()
        original.googleAccountSelected(MockAdMobFixtures.user)
        val authorization = saved.copyForRestart()
        original.viewModelScope.cancel()

        assertEquals(R.string.auth_interrupted, signedOutModel(picker).uiState.value.message?.authRecovery?.message)
        assertEquals(R.string.auth_interrupted, signedOutModel(authorization).uiState.value.message?.authRecovery?.message)
    }

    @Test
    fun repeatedTapsKeepTheOriginalStageAndRetryClearsTheError() = runTest {
        val saved = SavedStateHandle()
        val model = signedOutModel(saved)
        assertTrue(model.signInStarted(GoogleSignInMethod.Button))
        assertFalse(model.signInStarted(GoogleSignInMethod.AccountSheet))
        model.signInFailed(GetCredentialCancellationException("private provider details"))
        runCurrent()
        assertEquals(AuthOperation.Idle, model.uiState.value.operation)
        assertEquals(R.string.auth_google_incomplete, model.uiState.value.message?.authRecovery?.message)
        val afterFailure = saved.copyForRestart()

        assertTrue(model.signInStarted(GoogleSignInMethod.AccountSheet))
        runCurrent()
        assertEquals(AuthOperation.SigningIn, model.uiState.value.operation)
        assertNull(model.uiState.value.message)
        assertNull(signedOutModel(afterFailure).uiState.value.message)
    }
}
