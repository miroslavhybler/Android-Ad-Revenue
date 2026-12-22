package mir.oslav.adrevenue.di

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.MockScenario
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache

/** Test controls belong to the same process-scoped graph as the running mock app. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MockEntryPoint {
    fun scenario(): MockScenario
    fun cache(): PersistentAdMobCache
    fun repository(): AdMobRepository
    fun authClient(): AdMobAuthClient
    fun authSession(): AdMobAuthSession
}
