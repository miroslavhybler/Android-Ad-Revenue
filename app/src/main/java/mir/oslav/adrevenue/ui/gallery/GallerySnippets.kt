package mir.oslav.adrevenue.ui.gallery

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
            onUserEarnedReward = { /* Grant reward */ },
        )
        val status by state.adStatus.collectAsState()
        Button(
            enabled = status == AdStatus.Loaded,
            onClick = { state.show(context) },
        ) { Text(text = "Watch for a reward") }
    """.trimIndent()
    GalleryVariant.RewardedInterstitial -> nextGenAd(
        type = "RewardedInterstitialAd",
        testId = "REWARDED_INTERSTITIAL",
        rewarded = true,
    )
    GalleryVariant.AppOpen -> nextGenAd(type = "AppOpenAd", testId = "APP_OPEN")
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

private fun nativeAd(format: String, testId: String = "NATIVE"): String = """
    val state = rememberAdMobNativeAdState(
        adUnitId = AdMobAdsUtil.TestIds
            .$testId,
    )
    Column {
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

private fun fullScreenNativeAd(): String = """
    var showAd by remember { mutableStateOf(false) }
    Button(onClick = { showAd = true }) {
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
        val state = rememberAdMobNativeAdState(
            adUnitId = AdMobAdsUtil.TestIds.NATIVE,
        )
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

private fun nextGenAd(type: String, testId: String, rewarded: Boolean = false): String {
    val listener = if (rewarded) " { /* Grant reward */ }" else ""
    val action = if (rewarded) "Watch for a reward" else "Show ad"
    return """
        val activity = LocalActivity.current ?: return
        var ready by remember(activity) {
            mutableStateOf<$type?>(null)
        }
        LaunchedEffect(activity) {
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
            try {
                ready = ad
                closed.await()
            } finally {
                ad.destroy()
            }
        }
        Button(
            enabled = ready != null,
            onClick = {
                val ad = ready ?: return@Button
                ready = null
                ad.show(activity)$listener
            },
        ) { Text(text = "$action") }
    """.trimIndent()
}
