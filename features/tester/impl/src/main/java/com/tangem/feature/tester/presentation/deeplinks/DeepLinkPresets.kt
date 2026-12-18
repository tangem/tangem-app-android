package com.tangem.feature.tester.presentation.deeplinks

/**
 * Sample links for the registered deep link keys. Upper-case values (`INVITE_ID`, `PROMO123`, …) need real data
 * before the handler does anything; the rest open a screen as they are, for a wallet holding ETH and USDT on Ethereum.
 */
internal object DeepLinkPresets {

    const val USER_WALLET_ID_PLACEHOLDER = "{user_wallet_id}"

    private val presets: Map<String, DeepLinkPreset> = listOf(
        preset("tangem://main", "tangem://main"),
        preset(
            key = "tangem://promo",
            template = "tangem://promo?promo_code=PROMO123&payment_network=ethereum&payment_currency=USDT",
        ),
        preset(
            key = "tangem://token",
            template = "tangem://token?user_wallet_id={user_wallet_id}&network_id=ethereum&token_id=ethereum",
        ),
        preset(
            key = "tangem://staking",
            template = "tangem://staking?user_wallet_id={user_wallet_id}&network_id=ethereum&token_id=ethereum",
        ),
        preset(
            key = "tangem://swap",
            template = "tangem://swap?user_wallet_id={user_wallet_id}&from_network_id=ethereum" +
                "&from_token_id=ethereum&to_network_id=ethereum&to_token_id=tether&from_amount=0.01",
        ),
        preset("tangem://onramp", "tangem://onramp?type=concierge_waitlist"),
        preset("tangem://buy", "tangem://buy"),
        preset("tangem://sell", "tangem://sell"),
        // Accepted only with the request_id of a sell this app started: take a real one from "Sell Redirect DeepLink"
        preset(
            key = "tangem://redirect_sell",
            template = "tangem://redirect_sell?currency_id=CURRENCY_ID&transactionId=TX&baseCurrencyAmount=0.1" +
                "&depositWalletAddress=ADDRESS&request_id=REQUEST_ID",
        ),
        preset("tangem://referral", "tangem://referral"),
        preset("tangem://support", "tangem://support"),
        preset("tangem://earn", "tangem://earn?network_id=ethereum&token_id=ethereum&product=staking"),
        preset("tangem://mcp.authorization", "tangem://mcp.authorization?user_code=ABCD-1234"),
        preset("tangem://intent", "tangem://intent?id=INTENT_ID&source=express&type=exchange"),
        preset("tangem://predictions", "tangem://predictions"),
        preset("tangem://services", "tangem://services?category=earn"),
        preset("wc:", "wc:TOPIC@2?relay-protocol=irn&symKey=SYM_KEY"),
        preset("tangem://wc", "tangem://wc?uri=wc%3ATOPIC%402%3Frelay-protocol%3Dirn%26symKey%3DSYM_KEY"),
        preset("tangem://campaigns", "tangem://campaigns?campaignId=1"),
        preset("tangem://markets", "tangem://markets?order=trending&interval=24h"),
        preset("tangem://token_chart", "tangem://token_chart?token_id=ethereum&section=news"),
        preset("tangem://token_exchanges", "tangem://token_exchanges?token_id=ethereum"),
        preset("https://tangem.com/news", "https://tangem.com/news/markets/12345-some-slug"),
        preset("tangem://news", "tangem://news?news_id=12345"),
        preset("tangem://discover", "tangem://discover?section=earn&type=yield&filter=network"),
        preset("tangem://yield", "tangem://yield?network_id=ethereum&token_id=tether"),
        preset("tangem://collectibles", "tangem://collectibles?user_wallet_id={user_wallet_id}"),
        preset("tangem://promo_page", "tangem://promo_page?page=https%3A%2F%2Ftangem.com%2Fpromo"),
        preset("tangem://survey", "tangem://survey?token=SURVEY_TOKEN&display_id=1"),
        preset(
            key = "tangem://native_survey",
            template = "tangem://native_survey?survey_id=1&channel=push&stage=onboarding&repeat_after_days=7",
        ),
        preset("https://tangem.com/joint-account/join", "https://tangem.com/joint-account/join/INVITE_ID"),
        preset(
            key = "tangem://joint_account",
            template = "tangem://joint_account?user_wallet_id={user_wallet_id}&account_id=JOINT_ACCOUNT_ID" +
                "&entry=members",
        ),
        preset("tangem://joint-account/onboarding", "tangem://joint-account/onboarding"),
        preset("tangem://pay-account", "tangem://pay-account?screen=add_funds"),
        preset("tangem://onboard-visa", "tangem://onboard-visa"),
        preset("https://tangem.com/pay-app", "https://tangem.com/pay-app"),
        preset("tangem://onboard-virtual-account", "tangem://onboard-virtual-account?entry=banner&id=1"),
        // No intent filter, and the app drops them when they come from outside: they arrive only in pushes
        preset(
            key = "tangem://pay-app-main",
            template = "tangem://pay-app-main?customer_wallet_id={user_wallet_id}&type=card_ready",
            isPushOnly = true,
        ),
        preset(
            key = "https://tangem.com/pay-app-main",
            template = "https://tangem.com/pay-app-main?customer_wallet_id={user_wallet_id}&type=threshold1_top_up",
            isPushOnly = true,
        ),
    ).associateBy(DeepLinkPreset::key)

    val all: Collection<DeepLinkPreset> get() = presets.values

    fun find(key: String): DeepLinkPreset? = presets[key]

    fun buildLink(key: String, selectedWalletId: String?): String {
        val template = presets[key]?.template ?: return key
        if (selectedWalletId == null) return template
        return template.replace(USER_WALLET_ID_PLACEHOLDER, selectedWalletId)
    }

    private fun preset(key: String, template: String, isPushOnly: Boolean = false) =
        DeepLinkPreset(key = key, template = template, isPushOnly = isPushOnly)
}

internal data class DeepLinkPreset(val key: String, val template: String, val isPushOnly: Boolean)