package mir.oslav.adrevenue.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.data.AdMobBackend
import mir.oslav.adrevenue.data.RealAdMobBackend
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.GoogleAuthClient

@Module
@InstallIn(SingletonComponent::class)
/** Binds the production backend for real variants. */
abstract class BackendModule {
    @Binds @Singleton abstract fun bindBackend(backend: RealAdMobBackend): AdMobBackend
    @Binds @Singleton abstract fun bindAuthClient(client: GoogleAuthClient): AdMobAuthClient

    companion object {
        @Provides
        fun providePublisherClock(): PublisherClock = PublisherClock(System::currentTimeMillis)
    }
}
