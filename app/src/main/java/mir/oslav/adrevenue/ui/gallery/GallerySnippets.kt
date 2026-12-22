package mir.oslav.adrevenue.ui.gallery

private const val SCREENS = "$LIBRARY_URL/blob/$GALLERY_LIBRARY_VERSION/" +
    "example-app/src/main/kotlin/com/jet/admob/example/screens"
private const val SDK_GUIDES = "https://developers.google.com/admob/android/next-gen"

internal val GalleryFormat.exampleUrl: String
    get() = when (this) {
        GalleryFormat.Banner -> "$SCREENS/BannersScreen.kt"
        GalleryFormat.Native -> "$SCREENS/NativeAdsScreen.kt"
        GalleryFormat.Interstitial -> "$SCREENS/InterstitialAdScreen.kt"
        GalleryFormat.Rewarded -> "$SCREENS/RewardedScreen.kt"
        GalleryFormat.RewardedInterstitial -> "$SDK_GUIDES/rewarded-interstitial"
        GalleryFormat.AppOpen -> "$SDK_GUIDES/app-open"
    }

internal val GalleryVariant.exampleUrl: String
    get() = when (this) {
        GalleryVariant.Anchored, GalleryVariant.LargeAnchored, GalleryVariant.Inline ->
            "$SCREENS/AdaptiveBannersScreen.kt"
        GalleryVariant.NativeFullScreen -> "$SCREENS/NativeAdFullScreenScreen.kt"
        else -> format.exampleUrl
    }

internal fun GalleryVariant.composeSnippet(): String = when (this) {
    GalleryVariant.Banner -> fixedBanner(size = "BANNER")
    GalleryVariant.LargeBanner -> fixedBanner(size = "LARGE_BANNER")
    GalleryVariant.MediumRectangle -> fixedBanner(size = "MEDIUM_RECTANGLE")
    GalleryVariant.FullBanner -> fixedBanner(size = "FULL_BANNER")
    GalleryVariant.Leaderboard -> fixedBanner(size = "LEADERBOARD")
    GalleryVariant.WideSkyscraper -> fixedBanner(
        size = "WIDE_SKYSCRAPER",
        testId = "ADAPTIVE_BANNER",
    )
    GalleryVariant.Anchored -> adaptiveBanner(
        method = "getCurrentOrientationAnchoredAdaptiveBannerAdSize",
    )
    GalleryVariant.LargeAnchored -> adaptiveBanner(method = "getLargeAnchoredAdaptiveBannerAdSize")
    GalleryVariant.Inline -> adaptiveBanner(
        method = "getInlineAdaptiveBannerAdSize",
        inline = true,
    )
    GalleryVariant.NativeSmall -> nativeAd(format = "Small")
    GalleryVariant.NativeMedium -> nativeAd(format = "Medium")
    GalleryVariant.NativeFullScreen -> fullScreenNativeAd()
    GalleryVariant.NativeVideo -> nativeAd(format = "Medium", testId = "NATIVE_VIDEO")
    GalleryVariant.Interstitial -> """
        val state = rememberAdMobInterstitialAdState(
            adUnitId = AdMobAdsUtil.TestIds
                .INTERSTITIAL,
        )
        Button(
            enabled = state.isAdLoaded,
            onClick = { state.show() },
        ) { Text(text = "Show ad") }
    """.trimIndent()
    GalleryVariant.Rewarded -> """
        val context = LocalContext.current
        val state = rememberAdMobRewardedAdState(
            adUnitId = AdMobAdsUtil.TestIds
                .REWARDED_ADS,
            onUserEarnedReward = {
                // Unlock the Echo Lake trail guide.
            },
        )
        val status by state.adStatus.collectAsState()
        Button(
            enabled = status == AdStatus.Loaded,
            onClick = { state.show(context) },
        ) {
            Text("Watch an ad to unlock the Echo Lake guide")
        }
    """.trimIndent()
    GalleryVariant.RewardedInterstitial -> rewardedInterstitial()
    GalleryVariant.AppOpen -> appOpen()
}

private fun fixedBanner(size: String, testId: String = "FIXED_SIZE_BANNER"): String = """
    val state = rememberAdMobBannerState(
        adUnitId = AdMobAdsUtil.TestIds
            .$testId,
        adSize = AdMobBannerState
            .$size,
    )
    AdMobBanner(
        state = state,
        preOccupySpace = true,
    )
""".trimIndent()

private fun adaptiveBanner(method: String, inline: Boolean = false): String {
    val argument = if (inline) "maxHeight = 128" else "context = LocalContext.current"
    return """
        BoxWithConstraints {
            val size = AdMobBannerState
                .$method(
                    width = maxWidth.value.toInt(),
                    $argument,
                )
            val state = rememberAdMobBannerState(
                adUnitId = AdMobAdsUtil.TestIds
                    .ADAPTIVE_BANNER,
                adSize = size,
            )
            key(state) { AdMobBanner(state = state) }
        }
    """.trimIndent()
}

private fun nativeState(testId: String): String = """
    var loaded by remember { mutableStateOf(false) }
    val state = rememberAdMobNativeAdState(
        adUnitId = AdMobAdsUtil.TestIds
            .$testId,
        adListener = object : AdMobAdListener() {
            override fun onAdLoaded() { loaded = true }
        },
    )
""".trimIndent()

private fun nativeAd(format: String, testId: String = "NATIVE"): String = nativeState(testId = testId) + "\n" + """
    if (loaded) Column {
        Text(text = "Ad")
        AdMobNative(
            state = state,
            adFormat = NativeAdFormat.$format,
            contentPadding = PaddingValues(
                top = 20.dp, bottom = 8.dp,
            ),
        )
    }
""".trimIndent()

private fun fullScreenNativeAd(): String = nativeState(testId = "NATIVE") + "\n" + """
    var showAd by remember { mutableStateOf(false) }
    Button(enabled = loaded, onClick = { showAd = true }) {
        Text(text = "Show test ad")
    }
    val close = { showAd = false }
    if (showAd) Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.safeDrawingPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "Ad", modifier = Modifier.weight(1f))
                    TextButton(onClick = close) {
                        Text(text = "Close ad")
                    }
                }
                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val width = minOf(maxWidth, 480.dp)
                    val media = width * (9f / 16f)
                    val scale = LocalDensity.current.fontScale
                    val details = 160.dp + 160.dp * scale
                    AdMobNative(
                        modifier = Modifier.widthIn(max = width)
                            .verticalScroll(rememberScrollState())
                            .height(maxOf(maxHeight, media + details)),
                        state = state,
                        adFormat = NativeAdFormat.FullScreen,
                        contentPadding = PaddingValues(0.dp),
                    )
                }
            }
        }
    }
""".trimIndent()

private fun rewardedInterstitial(): String {
    val load = loadAd(type = "RewardedInterstitialAd", testId = "REWARDED_INTERSTITIAL")
    return """
        // Place at a natural break between trails.
        val activity = LocalActivity.current ?: return
        var offer by remember(activity) {
            mutableStateOf<CompletableDeferred<Boolean>?>(null)
        }
        offer?.let { choice ->
            AlertDialog(
                onDismissRequest = { choice.complete(false) },
                text = {
                    Text("Watch a short ad to unlock the Echo Lake trail guide.")
                },
                confirmButton = {
                    TextButton(onClick = { choice.complete(true) }) {
                        Text("Watch ad")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { choice.complete(false) }) {
                        Text("Skip")
                    }
                },
            )
        }
        LaunchedEffect(activity) {
${load.prependIndent("            ")}
            try {
                val choice = CompletableDeferred<Boolean>()
                offer = choice
                val watch = choice.await()
                offer = null
                if (watch) {
                    ad.show(activity) {
                        // Unlock the Echo Lake trail guide.
                    }
                    closed.await()
                }
            } finally {
                ad.destroy()
            }
        }
    """.trimIndent()
}

private fun appOpen(): String {
    val load = loadAd(type = "AppOpenAd", testId = "APP_OPEN")
    return """
        // Pass in your app’s actual loading state.
        @Composable
        fun LaunchScreen(
            loading: Boolean,
            content: @Composable () -> Unit,
        ) {
            val activity = LocalActivity.current
            val stillLoading by rememberUpdatedState(loading)
            var showing by remember(activity) {
                mutableStateOf(false)
            }
            LaunchedEffect(activity) {
                if (activity == null || !stillLoading) {
                    return@LaunchedEffect
                }
${load.prependIndent("                ")}
                try {
                    if (stillLoading && activity.hasWindowFocus()) {
                        showing = true
                        ad.show(activity)
                        closed.await()
                    }
                } finally {
                    showing = false
                    ad.destroy()
                }
            }
            if (loading || showing) {
                CircularProgressIndicator()
            } else {
                content()
            }
        }
    """.trimIndent()
}

private fun loadAd(type: String, testId: String): String = """
    val request = AdRequest.Builder(
        AdMobAdsUtil.TestIds.$testId,
    ).build()
    val result = $type.load(request)
    if (result !is AdLoadResult.Success) {
        return@LaunchedEffect
    }
    val ad = result.ad
    val closed = CompletableDeferred<Unit>()
    ad.adEventCallback = object : ${type}EventCallback {
        override fun onAdDismissedFullScreenContent() {
            closed.complete(Unit)
        }
        override fun onAdFailedToShowFullScreenContent(
            fullScreenContentError: FullScreenContentError,
        ) {
            closed.complete(Unit)
        }
    }
""".trimIndent()
