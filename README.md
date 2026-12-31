<p align="center">
  <img src="docs/ad-revenue.png" width="88" alt="">
</p>

<h1 align="center">Ad Revenue</h1>

<p align="center">
  Check today’s AdMob earnings, see which apps contributed, and find out what changed.
</p>

<p align="center">
  <a href="https://ad-revenue-android.lovable.app/">Website</a> ·
  <a href="#build-from-source">Build from source</a> ·
  <a href="https://ad-revenue-android.lovable.app/privacy-policy.html">Privacy policy</a> ·
  <a href="https://ad-revenue-android.lovable.app/terms-of-use.html">Terms of use</a>
</p>

<p align="center">
  <img src="docs/screenshots/phone-home.png" width="31%" alt="Home showing today’s earnings and five apps ranked by revenue">
  <img src="docs/screenshots/phone-trends.png" width="31%" alt="Four metric trends and daily earnings for the last seven complete days">
  <img src="docs/screenshots/phone-gallery.png" width="31%" alt="Gallery with six ad placement previews and a guide to Firebase">
</p>

Ad Revenue is an independent, open-source Android app for publishers and app developers. It uses read-only access to show **estimated earnings from the AdMob Network**. Revenue from third-party mediation sources is excluded. The screenshots use [sample data](#run-with-sample-data).

## Explore the app

- **Home** opens on Today. Scroll the app list to keep the total, report details, and refresh control in the top bar. Switch to Yesterday, 7 full days, or Last 30 days. Apps with missing amounts appear last. Hiding an app only changes the list on this device. The total still includes it.
- **Statistics** shows earnings over time, each app’s share, and contributions by ad format. Set a revenue target to compare against completed periods with reliable data.
- **App detail** keeps the selected dates when you open an app. Break down earnings by ad unit or format and inspect individual days.
- **Gallery and guides** are available before sign-in. Preview ad placements, copy Kotlin examples, search the built-in AdMob guides, or see [what linking AdMob to Firebase adds](app/src/main/res/raw/admob_firebase.md).
- **Settings** lets you switch publishers, reconnect, sign out, and manage saved reports. Choose the system, light, or dark theme, with optional dynamic colors on Android 12 and later.

### Why did earnings fall while impressions rose?

If impressions grow by 10% and earnings per thousand impressions (eCPM) drop by 20%, earnings fall by 12%. **Compare metrics** plots earnings, requests, impressions, and eCPM as percentage changes from the same starting date, so you can spot changes like this.

<p align="center">
  <img src="docs/screenshots/tablet-statistics.jpeg" width="100%" alt="Tablet showing weekly earnings and app contributions side by side, with the four metric trends below">
</p>

Tap a legend entry to highlight one line. Tap a date to see the actual values. Trends need at least two comparable days, or two complete months in the year view.

For **Last 30 days**, **Month**, and **Quarter** reports longer than a week, pinch either chart or use the zoom buttons. Drag sideways to move through time. Both charts follow the same dates. Zooming preserves the report totals and comparison baseline. Double-tap or choose **Reset** to return to the full period.

### Dates, missing data, and local storage

- Reports follow the publisher’s time zone. **7 full days** ends yesterday. **Last 30 days** includes today, so the latest figures may change.
- Missing dates leave gaps. A reported zero remains visible. If the account estimate and app amounts disagree, the app flags the difference.
- Reports are saved on this device by default. Check the update time when offline. Turning off **Settings → Local cache** removes saved reports, app lists, and documentation search results. Open reports and results remain visible for the session. Your sign-in, targets, and hidden apps are preserved.

### Search AdMob documentation

Typing filters the built-in guides on your device. Tap **Search Google documentation** or use the keyboard’s Search action to look up documentation. If there’s no reusable result, the app sends your query directly to Google’s [Developer Knowledge API](https://developers.google.com/knowledge/api) without credentials. Keep private details out of queries. If Google [limits requests](https://developers.google.com/knowledge/quota), you can still browse the built-in guides and saved results.

With **Local cache** enabled, the app saves up to 12 recent successful searches for the signed-in user. It matches repeat queries using a hash of the trimmed, lowercased text. Results can be reused for up to 24 hours, subject to Google’s caching instructions. Signing out or disabling the cache clears saved results. Guest searches stay out of device storage.

### Check earnings on your home screen

Add **Ad Revenue** from the Android widget picker. A small widget shows the publisher date, today’s estimate, and the last check time. Resize it to see impressions, requests, eCPM, clicks, match rate, and click-through rate as space allows. Tap the amount to open Today.

The widget requests an hourly check when connected. [Android can defer background work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work#schedule_periodic_work), and [AdMob reporting can lag](https://support.google.com/admob/answer/13291097). Use the refresh button where available.

| Widget status | Meaning |
| --- | --- |
| Checked | Last successful fetch in the publisher’s time zone. |
| Delayed | AdMob reported a delay. |
| Stale | A check failed or the saved result was at least two hours old at the last widget update. |
| Reconnect | Open the app to restore access. |

All widgets show the selected publisher’s earnings on your home screen. Home uses a newer widget estimate while refreshing individual app amounts. Sign out to clear the figures or remove the last widget to stop background checks.

## Build from source

The fastest way to try the app is `mockDebug`. It needs no Google account, OAuth client, or API key. Both debug variants can be installed on the same device.

| Variant | Application ID | What you can try |
| --- | --- | --- |
| `mockDebug` | `mir.oslav.adrevenue.mock` | Dashboard, charts, and widget with sample data. |
| `realDebug` | `mir.oslav.adrevenue` | Gallery and guides immediately. Personal reports after OAuth setup. |

### Get the source and set up Android

These instructions follow the `development` branch.

```sh
git clone --branch development https://github.com/miroslavhybler/Android-Ad-Revenue.git
cd Android-Ad-Revenue
```

1. Install **Android SDK Platform 37.1** (`platforms;android-37.1`). To run the app, use a device or emulator with **Android 7.0 (API 24)** or later.
2. Use the included Gradle wrapper. The [Gradle daemon](gradle/gradle-daemon-jvm.properties) requests **JDK 25**. The first build needs internet access to download dependencies.
3. Open the project in Android Studio and let it sync. For command-line builds, set `ANDROID_HOME` to your SDK directory or specify `sdk.dir` in the root `local.properties`.

Run the commands below from the repository root. On Windows, use `gradlew.bat` in place of `./gradlew`.

### Run with sample data

Select **mockDebug** in Android Studio’s **Build Variants** panel and run the app. You can also build the APK from the terminal without a connected device.

```sh
./gradlew :app:assembleMockDebug
```

The APK is at `app/build/outputs/apk/mock/debug/app-mock-debug.apk`. With a device or emulator connected, the following command builds and installs the app in one step.

```sh
./gradlew :app:installMockDebug
```

Open **Ad Revenue Mock**. The sample reports and widget use a fixed date and time, so refreshing can show the same values. Use this variant for screenshots and bug reports.

### Connect your own AdMob account

The real app requests the `admob.readonly` scope. Use a device or emulator with Google Play services and a Google account with access to an AdMob publisher.

1. Enable the AdMob API and configure [OAuth consent](https://developers.google.com/admob/api/v1/auth) in a Google Cloud project. If the consent screen is in testing, add your account as a test user.
2. Run `./gradlew :app:signingReport`. Register an Android OAuth client for `mir.oslav.adrevenue` and the [SHA-1 fingerprint](https://developers.google.com/android/guides/client-auth) of the certificate used for this build.
3. Create a **Web application** OAuth client in the same project. Add its [web client ID](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation) to the root `local.properties`. Keep any existing `sdk.dir` entry.

   ```properties
   ADMOB_WEB_CLIENT_ID=YOUR_WEB_CLIENT_ID
   ```

4. Select **realDebug** in Android Studio or run `./gradlew :app:installRealDebug`. Open **Ad Revenue** and sign in.

The web client ID is required for sign-in and for packaging `realRelease`. The app does not use a client secret. Release signing is separate and requires your own signing configuration and matching Android OAuth registration.

### Home banner and ad privacy

The real app displays one inline adaptive banner below Home earnings using [jet-admob-ads](https://github.com/miroslavhybler/jet-admob-ads). It scrolls with the report. The Gallery examples remain simulations. Mock builds omit both the ads and consent SDKs. `realDebug` always uses [Google’s test IDs](https://developers.google.com/admob/android/next-gen/test-ads).

For `realRelease`, add your production AdMob app ID and banner ad unit ID to the same untracked `local.properties` file. The [build script](app/build.gradle.kts) checks that the two IDs belong to the same publisher and rejects Google's sample IDs.

```properties
ADMOB_APP_ID=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
ADMOB_HOME_BANNER_AD_UNIT_ID=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ
```

These IDs are packaged in the app. They are separate from the OAuth client used to read reports. Configure and publish the relevant messages in AdMob **Privacy & messaging** for this app. At launch, [Google UMP](https://developers.google.com/admob/android/next-gen/privacy) checks whether to present a message. The banner waits until UMP allows ad requests. When UMP requires a privacy entry point, users can revisit their choices under **Settings → General → Ad privacy options**.

Keep `local.properties` out of Git. Neither build variant needs a Developer Knowledge API key or certificate for documentation search.

### Crash reports in production

Only `realRelease` includes [Firebase Crashlytics](https://firebase.google.com/docs/crashlytics/android/get-started). It automatically collects crash and app-not-responding diagnostics. The app does not include Google Analytics or attach custom user identifiers, report data or logs. Debug builds and both mock variants work without Firebase configuration.

To build `realRelease`, register `mir.oslav.adrevenue` in your Firebase project, enable Crashlytics and save the matching Android configuration as `app/google-services.json`. Git ignores this file. Google sign-in still uses `ADMOB_WEB_CLIENT_ID` from `local.properties`.

The Crashlytics Gradle plugin uploads the R8 mapping for a production build so you can read the original class and method names in stack traces. For a local packaging check without uploading a mapping, run the following command. Leave out the exclusion when building for distribution.

```sh
./gradlew :app:bundleRealRelease -x :app:uploadCrashlyticsMappingFileRealRelease
```

### Code and tests

The app uses Kotlin, Jetpack Compose, Material 3, and Navigation 3. ViewModels expose screen state. [Home](app/src/main/java/mir/oslav/adrevenue/ui/home) shows the publisher summary and app list. [Statistics](app/src/main/java/mir/oslav/adrevenue/ui/stats) shares charts and date controls with app detail.

[AdMobRepository](app/src/main/java/mir/oslav/adrevenue/data/AdMobRepository.kt) coordinates reports and the local DataStore cache. Hilt provides the [real](app/src/real/java/mir/oslav/adrevenue/data) or [mock](app/src/mock/java/mir/oslav/adrevenue/data) backend for the selected build variant.

Run the JVM tests for both variants, including mock UI tests.

```sh
./gradlew :app:testMockDebugUnitTest :app:testRealDebugUnitTest
```

Run the mock UI tests on a connected emulator or test device.

```sh
./gradlew :app:connectedMockDebugAndroidTest
```

## License

[Apache License 2.0](LICENSE)

Ad Revenue is an independent project and is not affiliated with Google.
