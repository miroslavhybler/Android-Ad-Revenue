import com.android.build.api.variant.BuildConfigField
import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension
import com.google.gms.googleservices.GoogleServicesTask
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

val admobWebClientId = readLocalProperty(name = "ADMOB_WEB_CLIENT_ID").escapedBuildConfigString()
val samplePublisher = "ca-app-pub-3940256099942544"
val sampleAppId = "$samplePublisher~3347511713"
val productionAppId = readLocalProperty("ADMOB_APP_ID").trim()
val productionBannerId = readLocalProperty("ADMOB_HOME_BANNER_AD_UNIT_ID").trim()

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
        versionCode = 2
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            versionNameSuffix = "-debug"
            manifestPlaceholders["adMobAppId"] = sampleAppId
        }
        release {
            manifestPlaceholders["adMobAppId"] = productionAppId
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
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = false
            }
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

// Only the production app uses Firebase. Debug and mock builds work without google-services.json.
tasks.withType<GoogleServicesTask>().configureEach {
    enabled = name == "processRealReleaseGoogleServices"
}

// Google's sample app and inline adaptive unit are used exclusively by realDebug.
androidComponents {
    onVariants(selector().withFlavor("dataSource" to "real")) { variant ->
        val debug = variant.buildType == "debug"
        val appId = if (debug) sampleAppId else productionAppId
        val bannerId = if (debug) "$samplePublisher/9214589741" else productionBannerId
        val fields = checkNotNull(variant.buildConfigFields)
        fields.put("ADMOB_APP_ID", BuildConfigField("String", "\"${appId.escapedBuildConfigString()}\"", null))
        fields.put(
            "ADMOB_HOME_BANNER_AD_UNIT_ID",
            BuildConfigField("String", "\"${bannerId.escapedBuildConfigString()}\"", null),
        )
    }
}

// Public checkouts can compile and test without a publisher account. Fail closed at packaging.
val missingReleaseConfig = buildList {
    if (admobWebClientId.isBlank()) add("ADMOB_WEB_CLIENT_ID")
    if (!productionAppId.matches(Regex("ca-app-pub-[0-9]{16}~[0-9]{10}")) || productionAppId.startsWith(samplePublisher)) {
        add("ADMOB_APP_ID")
    }
    if (!productionBannerId.matches(Regex("ca-app-pub-[0-9]{16}/[0-9]{10}")) ||
        productionBannerId.startsWith(samplePublisher) ||
        productionBannerId.substringBefore('/') != productionAppId.substringBefore('~')
    ) {
        add("ADMOB_HOME_BANNER_AD_UNIT_ID")
    }
}
if (missingReleaseConfig.isNotEmpty()) {
    val message = "Set valid production values in local.properties before packaging realRelease: " +
        missingReleaseConfig.joinToString()
    val verifyRealReleaseConfig = tasks.register("verifyRealReleaseConfig") {
        doLast {
            throw GradleException(message)
        }
    }
    tasks.matching { it.name == "packageRealRelease" || it.name == "packageRealReleaseBundle" }
        .configureEach { dependsOn(verifyRealReleaseConfig) }
}

val realReleaseImplementation = configurations.maybeCreate("realReleaseImplementation")

dependencies {
    realReleaseImplementation(platform(libs.firebase.bom))
    realReleaseImplementation(libs.firebase.crashlytics)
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
    "realImplementation"(libs.jet.admob.ads)
    "realImplementation"(libs.google.ump)
    "realImplementation"(libs.kotlinx.coroutines.play.services)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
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
