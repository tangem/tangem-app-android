@file:Suppress("NullableToStringCall")

package com.tangem.common.routing

import android.annotation.SuppressLint
import android.os.Bundle
import com.tangem.common.routing.bundle.RouteBundleParams
import com.tangem.common.routing.bundle.bundle
import com.tangem.common.routing.entity.AddressBookOpenMode
import com.tangem.common.routing.entity.CollectiblesStartRoute
import com.tangem.common.routing.entity.InitScreenLaunchMode
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.navigation.Route
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PreselectedMarketsOrder
import com.tangem.domain.markets.PreselectedTokenDetailsSection
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.domain.models.tangempay.TangemPayDetailsInitialRoute
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.serialization.SerializedBigDecimal
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.nft.models.NFTAsset
import com.tangem.domain.onramp.model.OnrampSource
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.domain.tokens.model.details.NavigationAction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@SuppressLint("UnsafeOptInUsageError")
@Serializable
sealed class AppRoute(val path: String) : Route {

    @Serializable
    data object Initial : AppRoute(path = "/initial")

    @Serializable
    data class Home(
        val launchMode: InitScreenLaunchMode = InitScreenLaunchMode.Standard,
        val entryReason: EntryReason = EntryReason.Launch,
    ) : AppRoute(path = "/home") {

        @Serializable
        enum class EntryReason {
            Launch,
            LastWalletForgotten,
        }
    }

    @Serializable
    data class Welcome(
        @Deprecated("No longer used, will be removed in future releases")
        val launchMode: InitScreenLaunchMode = InitScreenLaunchMode.Standard,
    ) : AppRoute(path = "/welcome"), RouteBundleParams {

        override fun getBundle(): Bundle = bundle(serializer())
    }

    @Serializable
    data class Disclaimer(
        val isTosAccepted: Boolean,
        val nextRoute: AppRoute? = null,
    ) : AppRoute(path = "/disclaimer${if (isTosAccepted) "/tos_accepted" else ""}")

    @Serializable
    data object Wallet : AppRoute(path = "/wallet")

    @Serializable
    data class CurrencyDetails(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val navigationAction: NavigationAction? = null,
        val shouldShowMarketBlock: Boolean = true,
    ) : AppRoute(path = "/currency_details/${userWalletId.stringValue}/${currency.id.value}")

    @Serializable
    data class Send(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val transactionId: String? = null,
        val amount: String? = null,
        val tag: String? = null,
        val destinationAddress: String? = null,
        val entryType: EntryType = EntryType.Manual,
        val intentId: String? = null,
    ) : AppRoute(
        path = "/send/${userWalletId.stringValue}/${currency.id.value}?" +
            "&$transactionId" +
            "&$amount" +
            "&$tag" +
            "&$destinationAddress" +
            "&$intentId",
    ) {
        @Serializable
        enum class EntryType {
            Manual,
            QR,
        }
    }

    @Serializable
    data class Details(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/details/${userWalletId.stringValue}")

    /**
     * Support chat (Usedesk) screen.
     *
     * @property walletMetaInfo   wallet meta info; its user wallet id is the client email unless [clientEmail] is set
     * @property source           source of the chat opening (Settings by default). Drives both
     *                            analytics and the Usedesk additional fields mapped by the component.
     * @property prefilledMessage optional message sent to the chat on behalf of the user right after init
     * @property clientEmail      client email for Usedesk, for flows that have no wallet yet
     * @property subject          passed as is to the logs provider of the [source] topic, e.g. a failed tx id
     * @property swap             swap the chat is opened about, attached to the ticket for support
     */
    @Serializable
    data class Usedesk(
        val walletMetaInfo: WalletMetaInfo,
        val source: AnalyticsParam.ScreensSources = AnalyticsParam.ScreensSources.Settings,
        val prefilledMessage: String? = null,
        val clientEmail: String? = null,
        val subject: String? = null,
        val swap: SupportChatSwapInfo? = null,
    ) : AppRoute(path = "/usedesk/${walletMetaInfo.userWalletId}")

    @Serializable
    data class CardSettings(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/card_settings/${userWalletId.stringValue}")

    @Serializable
    data object AppSettings : AppRoute(path = "/app_settings")

    @Serializable
    data class Collectibles(
        val userWalletId: UserWalletId,
        val startRoute: CollectiblesStartRoute,
    ) : AppRoute(path = "/collectibles")

    @Serializable
    data class ManageTokens(
        val source: Source,
        val accountId: AccountId? = null,
    ) : AppRoute(path = "${source.name.lowercase()}/manage_tokens/${accountId?.value}") {

        /**
         * Source of launching the screen.
         * ManageTokens screen launched from Onboarding by another route. See `OnboardingRoute.ManageTokens`.
         */
        enum class Source {
            SETTINGS,
            ACCOUNT,
            WALLET,
        }
    }

    data class ChooseManagedTokens(
        val userWalletId: UserWalletId,
        val initialCurrency: CryptoCurrency,
        val selectedCurrency: CryptoCurrency?,
        val source: Source,
        val shouldShowSendViaSwapNotification: Boolean,
        val analyticsCategoryName: String,
    ) : AppRoute(path = "/$source/choose_managed_tokens/$userWalletId/${initialCurrency.id.value}") {
        enum class Source {
            SendViaSwap,
        }
    }

    @Serializable
    data class WalletConnectSessions(val userWalletId: UserWalletId) : AppRoute(path = "/wallet_connect_sessions")

    @Serializable
    data class AddressBook(
        val addressBookOpenMode: AddressBookOpenMode = AddressBookOpenMode.Default,
    ) : AppRoute(
        path = when (addressBookOpenMode) {
            is AddressBookOpenMode.WithContactCreation ->
                "/address_book/${addressBookOpenMode.address}-${addressBookOpenMode.networkId}"
            is AddressBookOpenMode.ContactSelection -> "/address_book/select/${addressBookOpenMode.networkId}"
            AddressBookOpenMode.Default -> "/address_book"
        },
    )

    @Serializable
    data class QrScanning(val source: Source) : AppRoute(path = "/$source/qr_scanning${source.path}") {

        @Serializable
        sealed class Source {
            val path: String
                get() = when (this) {
                    is Send -> "/$networkName"
                    WalletConnect -> ""
                    MainScreen -> ""
                    AddressBook -> ""
                }

            data class Send(val networkName: String) : Source()

            data object WalletConnect : Source()

            data object MainScreen : Source()

            data object AddressBook : Source()
        }
    }

    @Serializable
    data class ReferralProgram(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/referral_program")

    @Serializable
    data class Swap(
        val userWalletId: UserWalletId,
        val fromCryptoCurrency: CryptoCurrency? = null,
        val screenSource: String,
        val fromCurrencyPosition: CurrencyPosition = CurrencyPosition.ANY,
        val accountFlow: AccountFlow? = null,
        val toCryptoCurrency: CryptoCurrency? = null,
        val fromAmount: SerializedBigDecimal? = null,
        val providerId: String? = null,
        val intentId: String? = null,
    ) : AppRoute(
        path = "/swap" +
            "/${fromCryptoCurrency?.id?.value}" +
            "/${userWalletId.stringValue}",
    ) {
        @Serializable
        enum class CurrencyPosition {
            FROM,
            TO,
            ANY,
        }

        /**
         * Explicit mode for account top-up / withdraw flows opened on the swap screen.
         * TopUp anchors the account as an abstract TO; Withdraw anchors it as the concrete FROM.
         * Single Payment account per wallet — resolved by userWalletId on the swap side, no id needed here.
         * PredictionWithdraw anchors the prediction account as the concrete FROM; the debit is not signed with
         * a wallet key but submitted as a signed batch through our backend.
         * PredictionTopUp anchors the prediction account as the concrete TO — its deposit token at the bridge
         * address — and is the only way the app funds that account through the swap screen.
         * CollectiblesWithdraw anchors the Collectibles vault's USDC as the concrete FROM; the vault is a program
         * account, so the debit is signed by the account's owner key, not by the token's own derivation.
         * MoneyTopUp anchors the Money account's USDC as the concrete TO at its deposit address.
         * MoneyWithdraw anchors the Money account's USDC as the concrete FROM, spent with the wallet's key at the
         * account's derivation path.
         */
        @Serializable
        sealed interface AccountFlow {
            @Serializable data object TopUp : AccountFlow

            @Serializable data object Withdraw : AccountFlow

            @Serializable data object PredictionWithdraw : AccountFlow

            @Serializable data object PredictionTopUp : AccountFlow

            @Serializable data object CollectiblesTopUp : AccountFlow

            @Serializable data object CollectiblesWithdraw : AccountFlow

            @Serializable data object MoneyTopUp : AccountFlow

            @Serializable data object MoneyWithdraw : AccountFlow
        }
    }

    @Serializable
    data object AppCurrencySelector : AppRoute(path = "/app_currency_selector")

    @Serializable
    data class Staking(
        val userWalletId: UserWalletId,
        val cryptoCurrency: CryptoCurrency,
        val integrationId: StakingIntegrationID,
        val source: AnalyticsParam.ScreensSources? = null,
    ) : AppRoute(path = "/staking/${userWalletId.stringValue}/${cryptoCurrency.id.value}/${integrationId.value}")

    @Serializable
    data class PushNotification(
        val source: Source,
        val nextRoute: AppRoute? = null,
    ) : AppRoute(path = "/push_notification") {
        enum class Source {
            /** Launch-time ask after accepting the ToS on the Disclaimer screen, before any wallet exists. */
            Stories,

            /** Bottom sheet on the wallet screen. */
            Main,

            /** Address-sync wizard step, which serves both a first sign-in and adding a wallet later. */
            Onboarding,

            /** Card activation wizard, after the wallet is registered. */
            ColdCreation,

            /** Mobile wallet activation and backup. */
            HotCreation,

            /** Card scan and mobile import: a wallet that is new to this install. */
            FirstSignIn,
        }
    }

    @Serializable
    data class WalletSettings(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/wallet_settings/${userWalletId.stringValue}")

    @Serializable
    data class PushNotificationSettings(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/push_notification_settings/${userWalletId.stringValue}")

    @Serializable
    data class WalletBackup(
        val userWalletId: UserWalletId,
        val isColdWalletOptionShown: Boolean,
    ) : AppRoute(path = "/wallet_backup/${userWalletId.stringValue}/$isColdWalletOptionShown")

    @Serializable
    data class WalletHardwareBackup(
        val userWalletId: UserWalletId,
        val source: Source,
    ) : AppRoute(path = "/wallet_hardware_backup/${userWalletId.stringValue}") {

        /** Entry point the hardware wallet upgrade was started from, passed on through the story if one is shown */
        enum class Source {
            UPGRADE_BANNER,
            PERMANENT_BANNER,
            WALLET_SETTINGS,
            BACKUP,
        }
    }

    @Serializable
    data class HardwareUpgradeStories(
        val userWalletId: UserWalletId,
        val source: WalletHardwareBackup.Source,
    ) : AppRoute(path = "/hardware_upgrade_stories/${userWalletId.stringValue}")

    @Serializable
    data class CreateCloudBackup(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/create_cloud_backup/${userWalletId.stringValue}")

    @Serializable
    data class Markets(
        val preselectedOrder: PreselectedMarketsOrder? = null,
        val preselectedInterval: PreselectedMarketsInterval? = null,
    ) : AppRoute(path = "/markets")

    @Serializable
    data class MarketsTokenDetails(
        val token: TokenMarketParams,
        val appCurrency: AppCurrency,
        val shouldShowPortfolio: Boolean,
        val analyticsParams: AnalyticsParams? = null,
        val preselectedSection: PreselectedTokenDetailsSection? = null,
        val shouldOpenExchanges: Boolean = false,
        val exchangesCount: Int? = null,
    ) : AppRoute(path = "/markets_token_details/${token.id}/$shouldShowPortfolio") {

        @Serializable
        data class AnalyticsParams(
            val blockchain: String?,
            val source: String,
        )
    }

    @Serializable
    data class Onramp(
        val source: OnrampSource,
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val initialFiatAmount: SerializedBigDecimal? = null,
    ) : AppRoute(path = "/onramp/${userWalletId.stringValue}/${currency.symbol}"), RouteBundleParams {
        override fun getBundle(): Bundle = bundle(serializer())
    }

    @Serializable
    data class OnrampSuccess(
        val txId: String,
    ) : AppRoute(path = "/onramp/success/$txId"), RouteBundleParams {
        override fun getBundle(): Bundle = bundle(serializer())
    }

    @Serializable
    data class BuyCrypto(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/buy_crypto/${userWalletId.stringValue}")

    @Serializable
    data class SellCrypto(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/sell_crypto/${userWalletId.stringValue}")

    /**
     * Onboarding V2
     * @property scanResponse scan response, determines onboarding route by the product type
     * @property mode (MultiWallet param, doesn't affect other types) onboarding mode
     */
    @Serializable
    data class Onboarding(
        val scanResponse: ScanResponse,
        val mode: Mode = Mode.Onboarding,
    ) : AppRoute(path = "/onboarding_v2/$mode") {

        @Serializable
        sealed class Mode {
            data object Onboarding : Mode() // general Mode
            data object AddBackupWallet1 : Mode() // continue backup process for existing wallet 1
            data object WelcomeOnlyTwin : Mode() // show welcome screen and then navigate to wallet for twins
            data object RecreateWalletTwin : Mode() // reset twins
            data object ContinueFinalize : Mode() // continue finalize process (unfinished backup dialog)
            data class UpgradeHotWallet(val userWalletId: UserWalletId) : Mode() // upgrade hot wallet
            data class AddressSync(val userWalletId: UserWalletId, val isWalletStarted: Boolean) : Mode()
        }
    }

    @Serializable
    data class Stories(
        val storyId: String,
        val nextScreen: AppRoute? = null,
        val screenSource: String,
        val shouldMarkAsSeenOnClose: Boolean = true,
    ) : AppRoute(path = "/stories$storyId")

    @Serializable
    data class NFT(
        val userWalletId: UserWalletId,
        val walletName: String,
    ) : AppRoute(path = "/nft/${userWalletId.stringValue}")

    @Serializable
    data class NFTSend(
        val userWalletId: UserWalletId,
        val nftAsset: NFTAsset,
        val nftCollectionName: String,
    ) : AppRoute(path = "/send/nft/${userWalletId.stringValue}/$nftCollectionName/${nftAsset.id}")

    @Serializable
    object CreateWalletSelection : AppRoute(path = "/create_wallet_selection")

    @Serializable
    data object CreateWalletStart : AppRoute(path = "/create_wallet_start")

    @Serializable
    data class CreateHardwareWallet(
        val source: AnalyticsParam.ScreensSources,
    ) : AppRoute(path = "/create_hardware_wallet")

    @Serializable
    data class CreateMobileWallet(
        val source: AnalyticsParam.ScreensSources,
    ) : AppRoute(path = "/create_mobile_wallet")

    @Serializable
    data class UpgradeWallet(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/upgrade_wallet/${userWalletId.stringValue}")

    @Serializable
    data class AddExistingWallet(
        val mode: Mode = Mode.RecoveryPhrase,
        val shouldSendOnboardingStarted: Boolean = false,
        val analyticsSource: AnalyticsParam.ScreensSources = AnalyticsParam.ScreensSources.ImportWallet,
    ) : AppRoute(path = "/add_existing_wallet") {

        @Serializable
        enum class Mode { RecoveryPhrase, CloudRestore }
    }

    @Serializable
    data class WalletActivation(
        val userWalletId: UserWalletId,
        val isBackupExists: Boolean,
    ) : AppRoute(path = "/wallet_activation/${userWalletId.stringValue}")

    @Serializable
    data class CreateWalletBackup(
        val userWalletId: UserWalletId,
        val analyticsSource: String,
        val analyticsAction: String,
        val isUpgradeFlow: Boolean = false,
        val nextScreen: AppRoute? = null,
        val shouldShowBackButton: Boolean = true,
    ) : AppRoute(path = "/create_wallet_backup/${userWalletId.stringValue}")

    @Serializable
    data class UpdateAccessCode(
        val userWalletId: UserWalletId,
        val source: String,
        val nextScreen: AppRoute? = null,
        val shouldShowBackButton: Boolean = true,
        val canSkip: Boolean = false,
    ) : AppRoute(path = "/update_access_code/${userWalletId.stringValue}")

    @Serializable
    data class ViewPhrase(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/view_seed_phrase/${userWalletId.stringValue}")

    @Serializable
    data class ForgetWallet(
        val userWalletId: UserWalletId,
        val shouldDeleteCloudBackup: Boolean = false,
        val shouldDeleteSocialRecovery: Boolean = false,
    ) : AppRoute(path = "/forget_wallet/${userWalletId.stringValue}")

    @Serializable
    data class SendEntryPoint(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val shouldStartWithSwap: Boolean = false,
    ) : AppRoute(
        path = "/send_entry_point/${userWalletId.stringValue}/${currency.id.value}?",
    )

    @Serializable
    data class CreateAccount(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/create_account/${userWalletId.stringValue}")

    /** Crypto account intro for callers that can't tell which wallet: it asks, then opens [CreateAccount]. */
    @Serializable
    data class CryptoAccountIntro(
        val source: AnalyticsParam.ScreensSources,
    ) : AppRoute(path = "/crypto_account_intro")

    /** [userWalletId] is null when the caller can't tell which wallet: the flow asks after its intro. */
    @Serializable
    data class JointAccountCreation(
        val userWalletId: UserWalletId?,
        val source: Source,
    ) : AppRoute(path = "/joint_account_creation" + userWalletId?.let { "/${it.stringValue}" }.orEmpty()) {

        enum class Source {
            AddAccount,
            MainScreen,
            AllServices,
        }
    }

    @Serializable
    data class JointAccountJoin(
        val inviteId: String,
    ) : AppRoute(path = "/joint_account_join/$inviteId")

    @Serializable
    /** [cryptoAccountId] is null only in navigation state saved before the field existed: the screen falls back
     * to the wallet's first joint account. */
    data class JointAccountMembers(
        val userWalletId: UserWalletId,
        val cryptoAccountId: String? = null,
    ) : AppRoute(
        path = "/joint_account_members/${userWalletId.stringValue}" + cryptoAccountId?.let { "/$it" }.orEmpty(),
    )

    @Serializable
    data class EditAccount(
        val account: Account.Personal,
    ) : AppRoute(path = "/edit_account/${account.accountId.value}")

    @Serializable
    data class AccountDetails(
        val account: Account.CryptoPortfolio,
    ) : AppRoute(path = "/account_details/${account.accountId.value}")

    @Serializable
    data class ArchivedAccountList(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/archived_account/${userWalletId.stringValue}")

    @Serializable
    data class TangemPayDetails(
        val status: AccountStatus.Payment,
        val initialRoute: TangemPayDetailsInitialRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS,
        val isOpenedFromKycPush: Boolean = false,
    ) : AppRoute(path = "/tangem_pay_details/${status.account}")

    @Serializable
    data object TangemPayHotWalletOnboarding : AppRoute(path = "/tangem_pay_hot_wallet_onboarding")

    @Serializable
    data object AllServices : AppRoute(path = "/all_services")

    @Serializable
    data class TangemPayCampaign(
        val campaignKey: String,
    ) : AppRoute(path = "/tangem_pay_campaign")

    @Serializable
    data class TangemPayOnboarding(
        val mode: Mode,
    ) : AppRoute(path = "/tangem_pay_onboarding/$mode") {

        @Serializable
        sealed class Mode {
            @Serializable
            data class Deeplink(
                val deeplink: String,
            ) : Mode()

            @Serializable
            data class ContinueOnboarding(
                val userWalletId: UserWalletId,
            ) : Mode()

            @Serializable
            data class FirstSetup(
                val userWalletId: UserWalletId,
            ) : Mode()

            @Serializable
            data object FromBannerOnMain : Mode()

            @Serializable
            data object FromBannerInSettings : Mode()

            @Serializable
            data object FromAllServices : Mode()

            @Serializable
            data object MobileOnboardingDeeplink : Mode()
        }
    }

    @Serializable
    data class TangemPayVerified(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/tangem_pay_verified")

    @Serializable
    data class TangemPayOnboardingSuccess(
        @SerialName("product") val product: Product,
    ) : AppRoute(path = "/tangem_pay_onboarding_success") {

        @Serializable
        enum class Product {
            @SerialName("tangem_pay")
            TANGEM_PAY,

            @SerialName("money_account")
            MONEY_ACCOUNT,
        }
    }

    @Serializable
    data class Kyc(val userWalletId: UserWalletId) : AppRoute(path = "/kyc")

    @Serializable
    data class TangemPayEligibility(
        val userWalletId: UserWalletId,
    ) : AppRoute(path = "/tangem_pay_eligibility")

    @Serializable
    data class MoneyAccountDetails(
        val userWalletId: UserWalletId,
        val isOpenedFromKycPush: Boolean = false,
    ) : AppRoute(path = "/money_account_details/${userWalletId.stringValue}")

    @Serializable
    data class Survey(val token: String, val displayId: String? = null) : AppRoute(path = "/survey")

    /**
     * @property stage the lifecycle stage label of the entry point, empty when it has none
     * @property repeatAfterDays how long an answer closes the survey on this device; null closes it for good
     * @property isAlreadyAnswered opens straight on the thank-you screen, for a survey answered within its term
     * @property isFromCache the entry point got the survey from the cache, without a request to the vendor
     * @property retryAfterCloseDays how long a first refusal keeps the invitation sheet away; null falls back to
     *                               [repeatAfterDays]
     */
    @Serializable
    data class NativeSurvey(
        val surveyId: Long,
        val source: Source,
        val stage: String,
        val repeatAfterDays: Int?,
        val userWalletId: UserWalletId,
        val isAlreadyAnswered: Boolean,
        val isFromCache: Boolean,
        val retryAfterCloseDays: Int? = null,
    ) : AppRoute(path = "/native_survey/$surveyId") {

        enum class Source { SHEET, PUSH, BANNER, LINK }
    }

    @Serializable
    data class YieldSupplyEntry(
        val userWalletId: UserWalletId,
        val cryptoCurrency: CryptoCurrency,
        val apy: String,
        val account: AccountKind = AccountKind.Portfolio,
        val source: AnalyticsParam.ScreensSources? = null,
    ) : AppRoute(path = "/yield_supply_entry/${userWalletId.stringValue}/${cryptoCurrency.symbol}") {

        /**
         * The kind of account the flow was opened from; its currencies are looked up and refreshed there only.
         * A wallet has a single Money account, so the kind identifies it without an id.
         */
        @Serializable
        enum class AccountKind {
            Portfolio,
            Money,
            ;

            val isHeldOutsidePortfolio: Boolean
                get() = this == Money
        }
    }

    @Serializable
    data class EarnEntry(
        val userWalletId: UserWalletId,
        val cryptoCurrency: CryptoCurrency,
        val source: Source,
        val start: Start = Start.Auto,
    ) : AppRoute(path = "/earn_entry/${userWalletId.stringValue}/${cryptoCurrency.symbol}") {

        @Serializable
        enum class Source { TokenPage, Markets, Deeplink, EarnBanner, YieldSheet, ForYou }

        @Serializable
        sealed interface Start {

            @Serializable
            data object Auto : Start

            @Serializable
            data class Picker(val preselected: EarnProductId? = null) : Start

            @Serializable
            data class Info(val productId: EarnProductId) : Start
        }
    }

    @Serializable
    data class Polymarket(
        val userWalletId: UserWalletId? = null,
    ) : AppRoute(path = "/polymarket")

    @Serializable
    data class NewsDetails(val newsId: Int) : AppRoute(path = "/news_details/$newsId")

    @Serializable
    data class News(
        val categoryId: Int? = null,
    ) : AppRoute(path = "/news")

    /**
     * With [isTypeLocked] and a [preselectedEarnType], opens Earn for that type only (its intro, then its
     * assets) instead of the Earn feed with the type preselected.
     */
    @Serializable
    data class Earn(
        val preselectedEarnType: PreselectedEarnType? = null,
        val preselectedNetworkId: String? = null,
        val isTypeLocked: Boolean = false,
        val source: AnalyticsParam.ScreensSources? = null,
    ) : AppRoute(path = "/earn")

    @Serializable
    data class PromoPage(val url: String) : AppRoute(path = "/promo_page")
}