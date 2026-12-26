import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

val admobWebClientId = readLocalProperty(name = "ADMOB_WEB_CLIENT_ID").escapedBuildConfigString()
val developerKnowledgeApiKey = readLocalProperty(name = "DEVELOPER_KNOWLEDGE_API_KEY").escapedBuildConfigString()
val developerKnowledgeAndroidCert = readLocalProperty(name = "DEVELOPER_KNOWLEDGE_ANDROID_CERT").escapedBuildConfigString()

fun readLocalProperty(name: String): String {
    val localPropertiesFile = rootProject.file("local.properties")
    if (!localPropertiesFile.isFile) return ""

    return Properties().apply {
        localPropertiesFile.inputStream().use(block = ::load)
    }.getProperty(name).orEmpty()
}

fun String.escapedBuildConfigString(): String {
    return this.replace(oldValue = "\\", newValue = "\\\\")
        .replace(oldValue = "\"", newValue = "\\\"")
}

android {
    namespace = "mir.oslav.adrevenue"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "mir.oslav.adrevenue"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "DEVELOPER_KNOWLEDGE_API_KEY", "\"$developerKnowledgeApiKey\"")
        buildConfigField("String", "DEVELOPER_KNOWLEDGE_ANDROID_CERT", "\"$developerKnowledgeAndroidCert\"")
    }

    buildTypes {
        debug {
            versionNameSuffix = "-debug"
        }
        release {
            isShrinkResources = true
            optimization {
                enable = true
            }
        }
    }

    flavorDimensions += "dataSource"
    productFlavors {
        create("real") {
            dimension = "dataSource"
            buildConfigField("String", "ADMOB_WEB_CLIENT_ID", "\"$admobWebClientId\"")
        }
        create("mock") {
            dimension = "dataSource"
            applicationIdSuffix = ".mock"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testOptions.unitTests.isIncludeAndroidResources = true

    buildFeatures {
        buildConfig = true
        compose = true
    }
}

// A public checkout must be able to build the sample and run tests without OAuth setup.
// Only the packaged real app requires a configured web client.
if (admobWebClientId.isBlank()) {
    val verifyRealReleaseAuth = tasks.register("verifyRealReleaseAuth") {
        doLast {
            throw GradleException("Set ADMOB_WEB_CLIENT_ID in local.properties before packaging realRelease.")
        }
    }
    tasks.matching { it.name == "packageRealRelease" || it.name == "packageRealReleaseBundle" }
        .configureEach { dependsOn(verifyRealReleaseAuth) }
}

dependencies {
    implementation(files("libs/jet-article-core-debug.aar"))
    implementation(files("libs/jet-article-ui-debug.aar"))
    implementation(libs.compose.charts)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.jet.utils)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.material3.adaptive.navigation3)
    implementation(libs.androidx.material3.adaptive.navigation.suite)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.work.runtime)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.ktor3)
    implementation(libs.hilt.android)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    "realImplementation"(libs.androidx.credentials.play.services.auth)
    "realImplementation"(libs.google.identity.googleid)
    "realImplementation"(libs.google.play.services.auth)
    "realImplementation"(libs.kotlinx.coroutines.play.services)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    "testMockImplementation"(libs.robolectric)
    "testMockImplementation"(libs.androidx.work.testing)
    "testMockImplementation"(platform(libs.androidx.compose.bom))
    "testMockImplementation"(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
