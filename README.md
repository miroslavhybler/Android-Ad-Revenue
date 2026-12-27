# Ad Revenue

Ad Revenue is a native Android app for Google AdMob publishers. Check today's estimated earnings, see which apps contributed, and investigate changes over time.

The app reads [AdMob Network reports](https://developers.google.com/admob/api/v1/getting-started). You can also [try it with sample data](#run-with-sample-data) without a Google account.

## Explore your earnings

| Screen | What you can do |
| --- | --- |
| **Home** | See today's earnings first. Switch to Yesterday, 7 full days, or the last 30 days. Apps are ranked by earnings, with missing amounts last. |
| **Statistics** | Start with the last seven complete days. Browse calendar periods, set a revenue target, and see how much each app or ad format contributed. |
| **App detail** | Open an app for the same dates. Break down its earnings by ad unit or format and inspect individual days. |
| **Gallery** | Preview ad placements, copy Kotlin examples, and learn [what linking AdMob to Firebase adds](app/src/main/res/raw/admob_firebase.md). |
| **Search** | Filter built-in guides as you type. Submit a query to search Google’s AdMob documentation, even before signing in. |
| **Settings** | Switch publishers, reconnect to AdMob, or sign out. Choose System, Light, or Dark mode, use dynamic colors on Android 12+, and manage offline reports. |

**How can earnings fall when impressions rise?** If impressions rise by 10% but earnings per thousand impressions (eCPM) fall by 20%, total earnings fall by 12%.

In Statistics and app detail, **Compare metrics** shows earnings, ad requests, impressions and eCPM together as percentage changes from a common starting date. Select a date to see the original values. Tap a metric in the legend to highlight its line and tap it again to restore the full view. Trends need at least two comparable days, or two complete months in the year view.

For **Last 30 days**, **Month**, and **Quarter** reports longer than a week, pinch either chart or use the zoom buttons. Drag sideways to move through the dates. Tap a bar or a point to select the same date in both charts. Double-tap or choose **Reset** to show the full period again. Zoom keeps the report totals and the comparison starting date unchanged.

## How to read reports

- Dates follow the publisher's reporting time zone. **7 full days** ends yesterday. **Last 30 days** includes today, so the latest day can still change.
- Hiding an app on Home only changes the list on this device. The total still includes every app.
- A reported zero is different from a missing value. Missing dates leave gaps. If the account estimate and app amounts disagree, the app flags the difference and keeps available readings visible.
- A saved revenue target is a reference. The app only reports how far earnings are above or below it for reliable, completed periods.
- Reports are saved on this device by default. Check the update time when viewing them offline or after a failed refresh. Turning off **Settings → Local cache** removes saved reports and app lists for all publishers. Loaded reports remain available during the current session. Your sign-in, revenue targets, and hidden apps are preserved.

## Search AdMob documentation

Tap **Search Google documentation** or use the keyboard’s Search action. The app checks for saved results first. If it needs an online answer, it sends the query directly to the [Developer Knowledge API](https://developers.google.com/knowledge/api) without credentials. Keep private details out of queries. If Google [limits requests](https://developers.google.com/knowledge/quota), you can keep browsing the built-in guides and saved results.

With **Settings → General → Local cache** on, the app saves up to 12 recent successful searches for the signed-in user. It matches repeated queries using a hash of the trimmed, lowercased text. Saved results can be reused for up to 24 hours, subject to Google’s caching instructions. Turn off Local cache or sign out to delete them. Guest searches stay out of device storage.

## Check earnings on your home screen

Open the Android widget picker and add **Ad Revenue**. Resize it in either direction. A small widget shows the publisher date, estimated earnings and check time. Larger sizes add impressions, requests, eCPM, clicks, match rate and click-through rate (CTR) as space allows. Tap the amount to open **Today**. Use the refresh button where available to check again.

All copies follow the publisher selected in the app. Placing a widget makes that publisher’s earnings visible on your home screen. Sign out to clear the figures, or remove the last widget to stop background checks.

When the widget has a newer estimate for **Today**, Home shows it immediately while refreshing the app list. Older app earnings show their own update time until the full report arrives.

The widget requests an hourly check when connected. [Android can defer background work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work#schedule_periodic_work), and [AdMob reporting can lag](https://support.google.com/admob/answer/13291097). **Checked** shows when the app last fetched the report in the publisher’s time zone. **Delayed** means AdMob reported a delay. **Stale** means a check failed or the saved result was at least two hours old when the widget last updated. Check the date after midnight. If access expires, tap **Reconnect** to continue in the app.

## Run with sample data

The `mockDebug` build opens with sample accounts, apps, and reports. It skips Google sign-in and installs alongside the real variant. Its widget uses the same fixed sample date and time as the app, so a refresh can show identical values.

The [build](app/build.gradle.kts) uses Android SDK Platform 37.1 and supports Android 7.0 (API 24) or later. The [Gradle daemon](gradle/gradle-daemon-jvm.properties) requests JDK 25.

Select `mockDebug` in Android Studio's **Build Variants** panel, or build from the repository root with the Gradle wrapper.

```sh
./gradlew :app:assembleMockDebug
```

With an emulator running or a device connected, install the app and open **Ad Revenue Mock**.

```sh
./gradlew :app:installMockDebug
```

## Connect your own AdMob account

The `realDebug` build uses Google sign-in and requests read-only AdMob access (`admob.readonly`). Use a Google account that has access to an AdMob publisher.

1. Enable the AdMob API and configure [OAuth consent](https://developers.google.com/admob/api/v1/auth) in your Google Cloud project.
2. Register an Android OAuth client for `mir.oslav.adrevenue` and the [SHA-1 fingerprint of your signing certificate](https://developers.google.com/android/guides/client-auth). Run `./gradlew :app:signingReport` to find the fingerprint for your build.
3. Create a Web application OAuth client in the same project. Add its [web client ID](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation) to `local.properties` in the repository root.

   ```properties
   ADMOB_WEB_CLIENT_ID=YOUR_WEB_CLIENT_ID
   ```

4. Select `realDebug` in Android Studio or run `./gradlew :app:installRealDebug`. Open the app and sign in.

The real debug build works without a web client ID, but sign-in and packaging `realRelease` require one. Keep `local.properties` out of Git. The app does not need an OAuth client secret. Use sample data when sharing screenshots or bug reports.

## Development

The app uses Kotlin, Jetpack Compose, Material 3, and Navigation 3. [Home](app/src/main/java/mir/oslav/adrevenue/ui/home) prioritizes earnings and the app list. [Statistics](app/src/main/java/mir/oslav/adrevenue/ui/stats) shares its charts and date controls with app detail.

ViewModels expose screen state. [AdMobRepository](app/src/main/java/mir/oslav/adrevenue/data/AdMobRepository.kt) coordinates report requests and the local DataStore cache. Hilt provides either the [real AdMob backend](app/src/real/java/mir/oslav/adrevenue/data) or the [mock backend](app/src/mock/java/mir/oslav/adrevenue/data).

Run the unit tests for both variants, including the mock UI tests that run on the JVM.

```sh
./gradlew :app:testMockDebugUnitTest :app:testRealDebugUnitTest
```

Run the mock app's end-to-end UI test on a connected emulator or test device.

```sh
./gradlew :app:connectedMockDebugAndroidTest
```

## License

[Apache License 2.0](LICENSE)
