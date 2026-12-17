package mir.oslav.adrevenue.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobBackend
import mir.oslav.adrevenue.data.MockAdMobBackend
import mir.oslav.adrevenue.data.MockScenario
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.MockAuthClient

@Module
@InstallIn(SingletonComponent::class)
/** Binds the deterministic mock backend for mock variants. */
abstract class BackendModule {
    @Binds @Singleton abstract fun bindBackend(backend: MockAdMobBackend): AdMobBackend
    @Binds @Singleton abstract fun bindAuthClient(client: MockAuthClient): AdMobAuthClient
    @Binds abstract fun bindPublisherClock(scenario: MockScenario): PublisherClock
    @Binds abstract fun bindNetworkMonitor(scenario: MockScenario): NetworkMonitor
}
