package com.tangem.feature.wallet.presentation.wallet.analytics

import com.tangem.core.analytics.models.*
import com.tangem.domain.models.wallet.UserWalletId

sealed class WalletScreenAnalyticsEvent {

    sealed class MainScreen(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : AnalyticsEvent(category = "Main Screen", event = event, params = params) {

        enum class Status(val value: String) {
            Success(value = "Success"),
            Error(value = "Error"),
            Pending(value = "Pending"),
        }

        sealed class RateApp(val value: String) {
            data object Liked : RateApp("Liked")
            data object Disliked : RateApp("Disliked")
            data object Closed : RateApp("Close")
        }

        data class ScreenOpened(
            private val hasMobileWallet: Boolean,
            private val accountsCount: Int?,
            private val isBackedUp: Boolean,
            private val completedBackups: Set<AnalyticsParam.BackupType>,
            val theme: String,
            val isImported: Boolean,
            val referralId: String?,
            val appCurrency: String,
            private val jointAccountsCounts: JointAccountsCounts? = null,
        ) : MainScreen(
            event = "Screen opened",
            params = buildMap {
                put("Mobile Wallet", if (hasMobileWallet) "Yes" else "No")
                if (accountsCount != null) put("Accounts Count", accountsCount.toString())
                if (jointAccountsCounts != null) {
                    put("Joint Accounts Count", jointAccountsCounts.active.toString())
                    put("Pending Joint Accounts Count", jointAccountsCounts.pending.toString())
                }
                put("App Theme", theme)
                val seedPhrase = if (isImported) {
                    "Seed Phrase"
                } else {
                    "Seedless"
                }
                put("Wallet Type", seedPhrase)
                put("App Currency", appCurrency)
                put("Backuped", if (isBackedUp) "Yes" else "No")
                if (completedBackups.isNotEmpty()) {
                    put(AnalyticsParam.COMPLETED_BACKUPS, getCompletedBackupsValue(completedBackups))
                }
                putAll(getReferralParams(referralId))
            },
        ), AppsFlyerIncludedEvent, OtelIncludedEvent {

            // Product Type is injected by the card/hot-wallet context params interceptors
            override val otelMetric = OtelMetric.Counter(allowedParams = setOf(AnalyticsParam.PRODUCT_TYPE))

            /** [pending] is a joint account still waiting for its members or its activation */
            data class JointAccountsCounts(val active: Int, val pending: Int)
        }

        data class NoticeFinishActivation(
            private val activationState: ActivationState,
            private val balanceState: AnalyticsParam.EmptyFull,
        ) : MainScreen(
            event = "Notice - Finish Activation",
            params = mapOf(
                "Activation State" to activationState.value,
                "Balance State" to balanceState.value,
            ),
        ) {
            enum class ActivationState(val value: String) {
                NotStarted("Not Started"),
                Unfinished("Unfinished"),
            }
        }

        class ButtonFinalizeActivation : MainScreen(
            event = "Button - Finalize Activation",
        )

        class WalletSelected(val isImported: Boolean) : MainScreen(
            event = "Wallet Selected",
            params = mapOf(
                "Wallet Type" to if (isImported) "Seed Phrase" else "Seedless",
            ),
        )

        class EnableBiometrics(isEnabled: Boolean) : MainScreen(
            event = "Enable Biometric",
            params = mapOf("State" to if (isEnabled) "On" else "Off"),
        )

        class NoticeRateAppButton(result: RateApp) : MainScreen(
            event = "Notice - Rate The App Button Tapped",
            params = mapOf("Result" to result.value),
        )

        class NoticeBackupYourWalletTapped : MainScreen(event = "Notice - Backup Your Wallet Tapped")
        class NoticeScanYourCardTapped : MainScreen(event = "Notice - Scan Your Card Tapped")
        class WalletUnlockTapped : MainScreen(event = "Notice - Wallet Unlock Tapped")

        class NetworksUnreachable(
            tokens: List<String>,
        ) : MainScreen(
            event = "Notice - Networks Unreachable",
            params = mapOf("Tokens" to tokens.joinToString()),
        )

        class MissingAddresses : MainScreen(event = "Notice - Missing Addresses")

        class NoticeLinkWallet : MainScreen(event = "Notice - Link Wallet")

        class CardSignedTransactions : MainScreen(event = "Notice - Card Signed Transactions")

        class HowDoYouLikeTangem : MainScreen(event = "Notice - How Do You Like Tangem")

        class ProductSampleCard : MainScreen(event = "Notice - Product Sample Card")

        class TestnetCard : MainScreen(event = "Notice - Testnet Card")

        class DemoCard : MainScreen(event = "Notice - Demo Card")

        class DevelopmentCard : MainScreen(event = "Notice - Development Card")

        class WalletUnlock : MainScreen(event = "Notice - Wallet Unlock")

        class BackupYourWallet : MainScreen(event = "Notice - Backup Your Wallet")

        class BackupError : MainScreen(event = "Notice - Backup Error")

        class NoticeAddFunds : MainScreen(event = "Notice - Add Funds")

        class ButtonAddFundsPromo : MainScreen(event = "Button - Add Funds Promo")

        class NoticeUpgradeToColdWallet : MainScreen(event = "Notice - Upgrade To Cold Wallet")

        class ButtonUpgrade : MainScreen(event = "Button - Upgrade")

        class NoticePermanentUpgradeBanner(
            userWalletId: UserWalletId,
        ) : MainScreen(event = "Notice - Permanent Upgrade Banner"), OncePerSignInSessionEvent {
            override val oneTimeEventId: String = "$event ${userWalletId.stringValue}"
        }

        class NotePromo : MainScreen(event = "Notice - Note Promo")

        class NotePromoButton : MainScreen(event = "Note Promo Button")

        class UnlockAllWithBiometrics : MainScreen(event = "Button - Unlock All With Biometrics")

        class UnlockWithCardScan : MainScreen(event = "Button - Unlock With Card Scan")

        class EditWalletTapped : MainScreen(event = "Button - Edit Wallet Tapped")

        class DeleteWalletTapped : MainScreen(event = "Button - Delete Wallet Tapped")

        class NoticeUnrecognizedQr : MainScreen(
            event = "Notice - Unrecognized QR",
        )

        class NoticeNoAvailableTokens(blockchain: String?) : MainScreen(
            event = "Notice - No Available Tokens",
            params = buildMap {
                if (blockchain != null) put("Blockchain", blockchain)
            },
        )

        data class ButtonBuy(
            val status: Status,
            val screenType: String? = null,
        ) : MainScreen(
            event = "Button - Buy",
            params = buildMap {
                put(AnalyticsParam.STATUS, status.value)
                screenType?.let { put(AnalyticsParam.TYPE, it) }
            },
        )

        data class ButtonSwap(val status: Status) : MainScreen(
            event = "Button - Swap",
            params = mapOf(AnalyticsParam.STATUS to status.value),
        )

        data class ButtonSell(val status: Status) : MainScreen(
            event = "Button - Sell",
            params = mapOf(AnalyticsParam.STATUS to status.value),
        )

        data class ButtonAddFunds(val status: Status) : MainScreen(
            event = "Button - Add Funds",
            params = mapOf(AnalyticsParam.STATUS to status.value),
        )

        data class ButtonTransfer(val status: Status) : MainScreen(
            event = "Button - Transfer",
            params = mapOf(AnalyticsParam.STATUS to status.value),
        )

        class ButtonQrScan : MainScreen(event = "Button - QR Scan")

        class AccountShowTokens : MainScreen(event = "Button - Account Show Tokens")

        class AccountHideTokens : MainScreen(event = "Button - Account Hide Tokens")

        data class YieldPromo(val token: String, val blockchain: String) : MainScreen(
            event = "Yield Promo",
            params = mapOf(AnalyticsParam.Key.TOKEN_PARAM to token, AnalyticsParam.Key.BLOCKCHAIN to blockchain),
        )

        data class YieldPromoClicked(val token: String, val blockchain: String) : MainScreen(
            event = "Yield Promo Clicked",
            params = mapOf(AnalyticsParam.Key.TOKEN_PARAM to token, AnalyticsParam.Key.BLOCKCHAIN to blockchain),
        )

        class NoticeSoftUpdate : MainScreen(event = "Notice - Soft Update")
    }

    sealed class PushBannerPromo(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : AnalyticsEvent(category = "Promo", event = event, params = params) {

        class PushBanner : PushBannerPromo(event = "Push Banner")
        class ButtonAllowPush : PushBannerPromo(event = "Button - Allow Push")
        class ButtonLaterPush : PushBannerPromo(event = "Button - Later Push")
    }

    class MarketsScreenAutoOpen : AnalyticsEvent(category = "Markets", event = "Markets Screen Auto Open")

    class CollectiblesSyncAddressesClicked : AnalyticsEvent(
        category = "Collectibles Main Tangem Screen",
        event = "Button - Synchronize Addresses",
    )
}