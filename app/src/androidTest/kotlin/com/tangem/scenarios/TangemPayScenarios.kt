package com.tangem.scenarios

import android.net.Uri
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.espresso.Espresso
import arrow.core.getOrElse
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.HOLD_DURATION_MS
import com.tangem.common.constants.TestConstants.QUOTES_API_SCENARIO
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_SCENARIO
import com.tangem.common.constants.TestConstants.USER_TOKENS_API_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_SHORT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_VERY_LONG
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_WALLET_CREATION
import com.tangem.common.extensions.assertSnackbarWithText
import com.tangem.common.extensions.assertTextContainsSafe
import com.tangem.common.extensions.assertVisibility
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.extensions.extractText
import com.tangem.common.extensions.isDisplayedSafely
import com.tangem.common.extensions.parseNumericBalance
import com.tangem.common.extensions.restartApp
import com.tangem.common.utils.assertClipboardTextEquals
import com.tangem.common.utils.clearClipboard
import com.tangem.common.utils.decodeQrCode
import com.tangem.common.utils.findWireMockRequestQueryParamValues
import com.tangem.common.utils.findWireMockRequestUrls
import com.tangem.common.utils.getWireMockRequestCount
import com.tangem.common.utils.getWireMockRequestCountByQueryParam
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.BaseButtonTestTags
import com.tangem.core.ui.test.BaseDialogTestTags
import com.tangem.core.ui.test.HotWalletAccessCodeTestTags
import com.tangem.core.ui.test.SwapTokenScreenTestTags
import com.tangem.core.ui.test.TangemPayTestTags
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.screens.*
import com.tangem.screens.moneyaccount.onMoneyAccountScreen
import com.tangem.screens.tangempay.*
import com.tangem.tap.domain.sdk.mocks.content.WalletMockContent
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.Allure.step
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert
import java.math.BigDecimal
import kotlin.reflect.KClass

/** A fiat balance rendered with a currency symbol and two decimals, e.g. `$1,234.00`. */
private val FIAT_BALANCE_REGEX = """^\D\d[\d,]*\.\d{2}$""".toRegex()

/** Token pickers label the Pay account row with `Account.accountName`, not with the 'Payment account' UI string. */
val PAY_ACCOUNT_ROW_NAME: String
    get() = Account.Payment(UserWalletId(stringValue = PAY_ACCOUNT_WALLET_ID_STUB)).accountName.value

private const val PAY_ACCOUNT_WALLET_ID_STUB = "00"

const val SINGLE_CARD_TILE_SUBTITLE = "*4242"

/** Endpoint the app calls to disable Tangem Pay for the wallet — the account-removal request. */
private const val PAY_ENABLED_ENDPOINT = "/bff-v2/v1/customer/pay-enabled"
private const val FEES_ENDPOINT = "/bff-v2/v1/fees"
private const val FEES_ACCOUNT_TYPE_PARAM = "account_type"
private const val FEES_PAYMENT_ACCOUNT_TYPE = "PAYMENT_ACCOUNT"
private const val FEES_GROUPS_PARAM = "groups"
private const val FEES_ONRAMP_GROUP = "ONRAMP"

private const val ACCESS_TOKEN_EXPIRES_AT_KEY = "uitest.tangempay.access_token_expires_at"

private const val PER_WALLET_CUSTOMER_KEY = "uitest.tangempay.per_wallet_customer"

private const val REAL_AUTH_KEY = "uitest.tangempay.real_auth"

private const val PAYMENT_STATUS_READ_TIMEOUT_MILLIS = 1_000L

fun expireTangemPayAccessToken() {
    val expiredAt = System.currentTimeMillis() / 1000 - 1
    System.setProperty(ACCESS_TOKEN_EXPIRES_AT_KEY, expiredAt.toString())
}

fun restoreTangemPayAccessToken() {
    System.clearProperty(ACCESS_TOKEN_EXPIRES_AT_KEY)
}

fun enableTangemPayPerWalletCustomers() {
    System.setProperty(PER_WALLET_CUSTOMER_KEY, "1")
}

fun disableTangemPayPerWalletCustomers() {
    System.clearProperty(PER_WALLET_CUSTOMER_KEY)
}

fun enableTangemPayRealAuth() {
    System.setProperty(REAL_AUTH_KEY, "1")
}

fun disableTangemPayRealAuth() {
    System.clearProperty(REAL_AUTH_KEY)
}

fun BaseTestCase.openTangemPay(accessCode: String = "") {
    // Existing customer: callers set the `tangem_pay_eligibility` scenario to PaeraCustomer (in
    // additionalBeforeSection, before this runs), which drives the checkCustomerWalletId mock -> Payment account.
    importTangemPayHotWallet(accessCode)
    // The tile only renders once the customer check resolves, so it can lag behind the Main screen.
    step("Click on Tangem Pay tile") {
        awaitSuccess { onTangemPayMainScreen { mainScreenTile.assertIsDisplayed() } }
        clickTangemPayTileUntilPaymentAccountOpens()
    }
    step("Assert payment account balance is displayed") {
        onTangemPayMainScreen { balance.assertIsDisplayed() }
    }
}

fun BaseTestCase.importTangemPayHotWallet(accessCode: String = "") {
    val suffix = if (accessCode.isEmpty()) "" else " (with access code)"
    step("Import hot wallet from Tangem Pay seed phrase$suffix") {
        openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12, accessCode = accessCode)
    }
}

// A tap that lands right after the tile renders is swallowed and Main stays open, so tap again until it opens.
fun BaseTestCase.clickTangemPayTileUntilPaymentAccountOpens() {
    awaitAssert(WAIT_UNTIL_TIMEOUT_LONG) {
        runCatching { onTangemPayMainScreen { mainScreenTile.performClick() } }
        onTangemPayMainScreen { balance.assertIsDisplayed() }
    }
}

/** Imports the hot wallet and stays on Main with the Tangem Pay tile rendered. */
fun BaseTestCase.openMainScreenWithTangemPayTile(accessCode: String = "") {
    importTangemPayHotWallet(accessCode)
    step("Assert Tangem Pay tile is displayed") {
        awaitSuccess { onTangemPayMainScreen { mainScreenTile.assertIsDisplayed() } }
    }
}

/**
 * Imports the Tangem Pay hot wallet on a `TwoAccountsSameUsdt` portfolio and lands on Main with both the
 * regular accounts and the Pay tile rendered. Callers set the WireMock scenarios themselves.
 */
fun BaseTestCase.openMainScreenWithPayAndTwoAccounts() {
    importPayWalletWithTwoSyncedAccounts()
    // Without the tile the wallet has no Pay account, and every "Pay is absent" assertion passes vacuously.
    step("Assert Tangem Pay tile is displayed on Main") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { mainScreenTile.assertIsDisplayed() }
        }
    }
}

fun BaseTestCase.importPayWalletWithTwoSyncedAccounts() {
    // Imported without an access code on purpose: deriving the second account's addresses would otherwise
    // stop on the unlock prompt, and Tangem Pay itself does not need the code.
    step("Import hot wallet from Tangem Pay seed phrase") {
        openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
    }
    step("Click on 'Synchronize addresses' button") {
        // The prompt only appears once the imported wallet finishes restoring, which outlasts the
        // ordinary timeout on a busy emulator.
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_WALLET_CREATION) {
            onMainScreen { synchronizeAddressesButton.assertIsDisplayed() }
        }
        onMainScreen { synchronizeAddressesButton.performClick() }
    }
    step("Wait for addresses to be generated") {
        waitForAddressesGenerated()
    }
}

/**
 * WireMock state shared by every "Pay account is hidden in account lists" test: an eligible Pay customer
 * whose portfolio holds two regular accounts.
 */
fun BaseTestCase.setTangemPayWithTwoAccountsScenarios() {
    val eligibilityPaeraCustomerState = "PaeraCustomer"
    val userTokensTwoAccountsState = "TwoAccountsSameUsdt"
    val ethCallScenario = "eth_call_api"
    val ethBalanceScenario = "eth_network_balance"
    val startedState = "Started"

    step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityPaeraCustomerState'") {
        setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityPaeraCustomerState)
    }
    step("Set WireMock scenario '$USER_TOKENS_API_SCENARIO' to '$userTokensTwoAccountsState'") {
        setWireMockScenarioState(USER_TOKENS_API_SCENARIO, userTokensTwoAccountsState)
    }
    step("Set WireMock scenario '$ethCallScenario' to '$startedState'") {
        setWireMockScenarioState(ethCallScenario, startedState)
    }
    step("Set WireMock scenario '$ethBalanceScenario' to '$startedState'") {
        setWireMockScenarioState(ethBalanceScenario, startedState)
    }
}

/**
 * WireMock state shared by every multichain-deposit test: an eligible Pay customer whose account spans
 * five networks — two issued, one issuable on demand and two disabled.
 */
fun BaseTestCase.setTangemPayMultiNetworkScenarios() {
    val eligibilityPaeraCustomerState = "PaeraCustomer"
    val balanceScenario = "tangem_pay_balance_update"
    val balanceMultiNetworkState = "MultiNetworkStatuses"
    val historyScenario = "tangem_pay_transaction_history"
    val historyEmptyState = "InitialEmpty"

    step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityPaeraCustomerState'") {
        setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityPaeraCustomerState)
    }
    step("Set WireMock scenario '$balanceScenario' to '$balanceMultiNetworkState'") {
        setWireMockScenarioState(balanceScenario, balanceMultiNetworkState)
    }
    step("Set WireMock scenario '$historyScenario' to '$historyEmptyState'") {
        setWireMockScenarioState(historyScenario, historyEmptyState)
    }
}

fun BaseTestCase.setTangemPayCrossWalletSwapScenarios() {
    val eligibilityPaeraCustomerState = "PaeraCustomer"
    val userTokensTetherState = "USDT"
    val ethCallScenario = "eth_call_api"
    val ethBalanceScenario = "eth_network_balance"
    val startedState = "Started"
    val expressAssetsScenario = "express_api_assets"
    val expressPayTetherState = "PayUsdtEthereum"
    val exchangeStatusScenario = "exchange_status_provider"
    val exchangeStatusChangellyState = "Changelly"
    val quotesWithUsdtAndUsdcState = "USDTAndUSDC"
    val balanceScenario = "tangem_pay_balance_update"
    val balanceInitialState = "InitialBalance"
    val historyScenario = "tangem_pay_transaction_history"
    val historyEmptyState = "InitialEmpty"

    step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityPaeraCustomerState'") {
        setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityPaeraCustomerState)
    }
    step("Set WireMock scenario '$USER_TOKENS_API_SCENARIO' to '$userTokensTetherState'") {
        setWireMockScenarioState(USER_TOKENS_API_SCENARIO, userTokensTetherState)
    }
    step("Set WireMock scenario '$ethCallScenario' to '$startedState'") {
        setWireMockScenarioState(ethCallScenario, startedState)
    }
    step("Set WireMock scenario '$ethBalanceScenario' to '$startedState'") {
        setWireMockScenarioState(ethBalanceScenario, startedState)
    }
    step("Set WireMock scenario '$expressAssetsScenario' to '$expressPayTetherState'") {
        setWireMockScenarioState(expressAssetsScenario, expressPayTetherState)
    }
    step("Set WireMock scenario '$exchangeStatusScenario' to '$exchangeStatusChangellyState'") {
        setWireMockScenarioState(exchangeStatusScenario, exchangeStatusChangellyState)
    }
    step("Set WireMock scenario '$QUOTES_API_SCENARIO' to '$quotesWithUsdtAndUsdcState'") {
        setWireMockScenarioState(QUOTES_API_SCENARIO, quotesWithUsdtAndUsdcState)
    }
    step("Set WireMock scenario '$balanceScenario' to '$balanceInitialState'") {
        setWireMockScenarioState(balanceScenario, balanceInitialState)
    }
    step("Set WireMock scenario '$historyScenario' to '$historyEmptyState'") {
        setWireMockScenarioState(historyScenario, historyEmptyState)
    }
}

/**
 * WireMock state shared by the multichain withdraw tests: the multichain account plus the Express pair
 * set that takes its BSC USDT to Bitcoin. The quotes fixture is the USDT one on purpose — the default
 * prices no USDT, and a zero rate makes the quote loader divide by zero.
 */
fun BaseTestCase.setTangemPayMultiNetworkWithdrawScenarios() {
    val bitcoinScenario = "bitcoin_utxo"
    val bitcoinStartedState = "Started"
    val expressAssetsScenario = "express_api_assets"
    val expressAssetsMultiNetworkState = "BitcoinExchangeEnabledMultinetwork"
    val exchangeStatusScenario = "exchange_status_provider"
    val exchangeStatusChangellyState = "Changelly"
    val quotesScenario = "quotes_api"
    val quotesWithUsdtState = "USDTHotWalletSvS"

    setTangemPayMultiNetworkScenarios()
    step("Set WireMock scenario '$bitcoinScenario' to '$bitcoinStartedState'") {
        setWireMockScenarioState(bitcoinScenario, bitcoinStartedState)
    }
    step("Set WireMock scenario '$expressAssetsScenario' to '$expressAssetsMultiNetworkState'") {
        setWireMockScenarioState(expressAssetsScenario, expressAssetsMultiNetworkState)
    }
    step("Set WireMock scenario '$exchangeStatusScenario' to '$exchangeStatusChangellyState'") {
        setWireMockScenarioState(exchangeStatusScenario, exchangeStatusChangellyState)
    }
    step("Set WireMock scenario '$quotesScenario' to '$quotesWithUsdtState'") {
        setWireMockScenarioState(quotesScenario, quotesWithUsdtState)
    }
}

/** From Main, opens the 'Choose token' sheet behind the 'Add funds' button. */
fun BaseTestCase.openAddFundsChooseTokenSheet() {
    step("Click on 'Add funds' button") {
        awaitSuccess { onMainScreen { addFundsButton.assertIsDisplayed() } }
        onMainScreen { clickActionButtonViaOnClickAction(getResourceString(CoreResR.string.common_add_funds)) }
    }
    step("Assert 'Choose token' sheet is displayed") {
        awaitSuccess { onChooseTokenBottomSheet { title.assertIsDisplayed() } }
    }
}

/** From Main, opens the 'Choose token' sheet behind the 'Transfer' button — the same selector, Transfer flow. */
fun BaseTestCase.openTransferChooseTokenSheet() {
    step("Click on 'Transfer' button") {
        awaitSuccess { onMainScreen { transferButton.assertIsDisplayed() } }
        onMainScreen { clickActionButtonViaOnClickAction(getResourceString(CoreResR.string.common_transfer)) }
    }
    step("Assert 'Choose token' sheet is displayed") {
        awaitSuccess { onChooseTokenBottomSheet { title.assertIsDisplayed() } }
    }
}

/** From Main, opens the account picker behind 'Add tokens' in the Add & Manage sheet. */
fun BaseTestCase.openAddTokensPortfolioSelector() {
    step("Open 'Add & Manage' bottom sheet") {
        onMainScreen { clickDisplayedAddAndManageButton() }
    }
    step("Click on 'Add tokens' button") {
        onAddAndManageBottomSheet { addTokensButton.clickWithAssertion() }
    }
}

/** Opens [tokenName] in Markets and taps 'Add', then opens the portfolio picker on the 'Add token' sheet. */
fun BaseTestCase.openMarketsAddToPortfolioSelector(tokenName: String) {
    step("Open 'Markets' screen") {
        onMainScreen { marketsSheetDragHandle.clickWithAssertion() }
        waitForIdle()
    }
    step("Search for '$tokenName' token") {
        searchTokenInMarkets(tokenName)
    }
    step("Click on '$tokenName' token") {
        awaitSuccess { onMarketsScreen { tokenWithTitle(tokenName).assertIsDisplayed() } }
        onMarketsScreen { tokenWithTitle(tokenName).performClick() }
    }
    step("Click on 'Add' button") {
        awaitSuccess { onMarketsScreen { addButton.assertIsDisplayed() } }
        onMarketsScreen { addButton.performClick() }
    }
    step("Click on the selected portfolio row") {
        awaitSuccess { onAddToPortfolioScreen { selectedPortfolioRow.assertIsDisplayed() } }
        onAddToPortfolioScreen { selectedPortfolioRow.performClick() }
    }
}

/** From Main, walks wallet settings into the referral program and opens its 'Account for rewards' picker. */
fun BaseTestCase.openReferralPortfolioSelector() {
    openWalletSettingsScreen()
    step("Click on 'Referral program' button") {
        onWalletSettingsScreen {
            scrollToReferralProgram()
            referralProgramButton.clickWithAssertion()
        }
    }
    step("Click on the rewards account row") {
        awaitSuccess { onReferralProgramScreen { rewardsAccountRow.assertIsDisplayed() } }
        onReferralProgramScreen { rewardsAccountRow.performClick() }
    }
}

fun BaseTestCase.selectTangemPayResidency(
    country: String,
    region: String,
    timeoutMillis: Long = WAIT_UNTIL_TIMEOUT_LONG,
) {
    step("Assert 'Country of residence' screen is displayed") {
        awaitSuccess(timeoutMillis = timeoutMillis) { onTangemPayResidencyScreen { countryTitle.assertIsDisplayed() } }
    }
    step("Click on country: '$country'") {
        awaitSuccess { onTangemPayResidencyScreen { item(country).performClick() } }
    }
    step("Assert 'Select state' screen is displayed") {
        awaitSuccess { onTangemPayResidencyScreen { regionTitle.assertIsDisplayed() } }
    }
    step("Click on state: '$region'") {
        awaitSuccess { onTangemPayResidencyScreen { item(region).performClick() } }
    }
}

/**
 * Waits for the KYC screen the card-issuing flow hands over to and leaves it back to Main. The Sumsub SDK
 * never launches under WireMock — its access-token endpoint is unmocked — so the screen stays on its loader.
 */
fun BaseTestCase.exitTangemPayKycScreen(timeoutMillis: Long = WAIT_UNTIL_TIMEOUT_LONG) {
    step("Assert KYC screen is displayed") {
        awaitSuccess(timeoutMillis = timeoutMillis) {
            onTangemPayKycScreen { screenContainer.assertIsDisplayed() }
        }
    }
    step("Click on 'Back' button") {
        onTangemPayKycScreen { backButton.clickWithAssertion() }
    }
    step("Assert 'Main' screen is displayed") {
        awaitSuccess { onMainScreen { screenContainer.assertIsDisplayed() } }
    }
}

/** Scrolls the payment-account list down to the [name] transaction row and asserts it is displayed. */
fun BaseTestCase.assertTangemPayTransactionRowDisplayed(name: String) {
    step("Assert '$name' transaction row is displayed") {
        // When the row comes from the cache, it lands only once the failing history request gives up.
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen {
                scrollToTransactionWithText(name)
                transactionRowWithText(name).assertIsDisplayed()
            }
        }
    }
}

/** Asserts the Main tile renders the persisted account data flagged as stale. */
fun BaseTestCase.assertTangemPayTileShowsCachedData(balance: String, cardsSubtitle: String) {
    step("Assert Main tile shows the cached balance '$balance'") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { tileBalance.assertTextContainsSafe(balance, substring = true) }
        }
    }
    step("Assert Main tile shows the cached card data '$cardsSubtitle'") {
        onTangemPayMainScreen { tileWithSubtitle(cardsSubtitle).assertIsDisplayed() }
    }
    step("Assert cached-data icon is displayed on the Tangem Pay tile") {
        // The icon is composed only while the tile serves cached data, and it only turns up once the
        // failing refresh has downgraded the status to ONLY_CACHE.
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { tileCacheIcon.assertIsDisplayed() }
        }
    }
}

/** Asserts the session-expired banner and its 'Renew session' action are displayed. */
fun BaseTestCase.assertTangemPaySessionExpiredBanner() {
    step("Assert 'Payment account session expired' banner is displayed") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { sessionExpiredBannerTitle.assertIsDisplayed() }
        }
        onTangemPayMainScreen { sessionExpiredBannerMessage.assertIsDisplayed() }
    }
    step("Assert 'Renew session' button is displayed on the banner") {
        onTangemPayMainScreen { renewSessionButton.assertIsDisplayed() }
    }
}

fun BaseTestCase.renewTangemPaySession(accessCode: String) {
    step("Click on 'Renew session' button") {
        onTangemPayMainScreen { renewSessionButton.performClick() }
    }
    enterHotWalletUnlockAccessCode(accessCode)
}

@OptIn(ExperimentalTestApi::class)
fun BaseTestCase.enterHotWalletUnlockAccessCode(accessCode: String) {
    step("Enter access code") {
        // Raw Compose on purpose: the dialog content waits for frames a 10 s Kakao retry would not advance.
        composeTestRule.waitUntilAtLeastOneExists(unlockDialogAccessCodeInputMatcher, WAIT_UNTIL_TIMEOUT)
        onHotWalletAccessCodeScreen { unlockDialogAccessCodeInput.performTextInput(accessCode) }
    }
    step("Dismiss keyboard") {
        Espresso.closeSoftKeyboard()
        waitForIdle()
    }
}

@OptIn(ExperimentalTestApi::class)
fun BaseTestCase.waitForHotWalletUnlockDialog() {
    composeTestRule.waitUntilAtLeastOneExists(unlockDialogAccessCodeInputMatcher, WAIT_UNTIL_TIMEOUT)
}

@OptIn(ExperimentalTestApi::class)
fun BaseTestCase.cancelHotWalletUnlock() {
    step("Assert access code dialog is displayed") { waitForHotWalletUnlockDialog() }
    step("Click on 'Back' button of the access code dialog") {
        onHotWalletAccessCodeScreen { unlockDialogBackButton.performClick() }
    }
    step("Assert access code dialog is not displayed") {
        composeTestRule.waitUntilDoesNotExist(unlockDialogAccessCodeInputMatcher, WAIT_UNTIL_TIMEOUT)
    }
}

fun BaseTestCase.assertTangemPayRenewSessionAvailableAfterFailure() {
    step("Assert 'Renew session' button stops loading") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { renewSessionProgress.assertDoesNotExist() }
        }
    }
    step("Assert 'Renew session' button is displayed") {
        onTangemPayMainScreen { renewSessionButton.assertIsDisplayed() }
    }
    step("Assert error dialog is not displayed") {
        onDialog { dialogContainer.assertDoesNotExist() }
    }
}

/** Asserts the connection-issues banner is displayed. */
fun BaseTestCase.assertTangemPayConnectionIssuesBanner() {
    step("Assert 'Connection issues' banner is displayed") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { connectionIssuesBannerTitle.assertIsDisplayed() }
        }
        onTangemPayMainScreen { connectionIssuesBannerMessage.assertIsDisplayed() }
    }
}

/** Asserts the payment account keeps serving its cached data with every money action out of reach. */
fun BaseTestCase.assertTangemPayStaleState(cachedBalance: String, cachedTransaction: String) {
    step("Assert payment account balance shows the cached '$cachedBalance'") {
        onTangemPayMainScreen { balance.assertTextContainsSafe(cachedBalance, substring = true) }
    }
    step("Assert 'Add funds' and 'Withdraw' buttons are disabled") {
        onTangemPayMainScreen {
            addFundsButtonControl.assertIsNotEnabled()
            withdrawButtonControl.assertIsNotEnabled()
        }
    }
    step("Assert card is disabled") {
        onTangemPayMainScreen { cardButton.assertIsNotEnabled() }
    }
    assertTangemPayTransactionRowDisplayed(cachedTransaction)
}

/** From the open payment account screen, opens the details bottom sheet for transaction [name]. */
fun BaseTestCase.openTangemPayTransactionDetails(name: String) {
    assertTangemPayTransactionRowDisplayed(name)
    step("Click on '$name' transaction row") {
        onTangemPayMainScreen { transactionRowWithText(name).performClick() }
    }
    step("Assert transaction details bottom sheet is displayed") {
        awaitSuccess { onTangemPayTransactionDetailsSheet { amount.assertIsDisplayed() } }
    }
}

/** On the open transaction details sheet, asserts the Card field shows [cardNumber] with [cardName] under it. */
fun BaseTestCase.assertTangemPayTransactionCardField(cardNumber: String, cardName: String) {
    step("Assert 'Card' field shows '$cardNumber' and '$cardName'") {
        // The Card row arrives with the separate single-transaction request, after the sheet opens.
        awaitSuccess {
            onTangemPayTransactionDetailsSheet {
                cardFieldTitle.assertIsDisplayed()
                cardFieldValue(cardNumber).assertIsDisplayed()
                cardFieldValue(cardName).assertIsDisplayed()
            }
        }
    }
}

/** Asserts the payment-account elements that are on screen while the transaction history is empty. */
fun BaseTestCase.assertTangemPayEmptyPaymentAccountElements() {
    step("Assert 'Payment account' title and 'Multinetwork' subtitle are displayed") {
        onTangemPayMainScreen {
            paymentAccountTitle.assertIsDisplayed()
            multinetworkSubtitle.assertIsDisplayed()
        }
    }
    step("Assert the balance is a fiat amount with two decimals") {
        var balanceText = ""
        // The screen first paints a dash for the not-yet-loaded balance, so the format is awaited.
        awaitSuccess {
            onTangemPayMainScreen { balanceText = balance.extractText() }
            if (!FIAT_BALANCE_REGEX.matches(balanceText)) {
                throw AssertionError("Balance should be formatted as \$X.XX, but was '$balanceText'")
            }
        }
    }
    step("Assert card and 'Add card' buttons are displayed") {
        onTangemPayMainScreen {
            cardButton.assertIsDisplayed()
            addCardButton.assertIsDisplayed()
        }
    }
    step("Assert 'Add funds' and 'Withdraw' buttons are displayed") {
        onTangemPayMainScreen {
            topUpButton.assertIsDisplayed()
            withdrawButton.assertIsDisplayed()
        }
    }
    step("Assert empty transaction history state is displayed") {
        awaitSuccess {
            onTangemPayMainScreen {
                scrollToHistoryStateBlock()
                emptyHistoryIcon.assertIsDisplayed()
                emptyHistoryText.assertIsDisplayed()
            }
        }
    }
}

/** On the open transaction details sheet, asserts the fields every spend transaction shows. */
fun BaseTestCase.assertTangemPaySpendDetails(
    expectedDate: String,
    expectedMerchant: String,
    expectedCategory: String,
    expectedAmount: String,
) {
    step("Assert 'Purchase' title, '$expectedDate' date and category icon are displayed") {
        onTangemPayTransactionDetailsSheet {
            purchaseTitle.assertIsDisplayed()
            date(expectedDate).assertIsDisplayed()
            transactionIcon.assertIsDisplayed()
        }
    }
    step("Assert '$expectedMerchant', '$expectedCategory' and '$expectedAmount' are displayed") {
        onTangemPayTransactionDetailsSheet {
            merchantName(expectedMerchant).assertIsDisplayed()
            category(expectedCategory).assertIsDisplayed()
            amount.assertTextContainsSafe(expectedAmount, substring = true)
        }
    }
    step("Assert 'Get help' button is displayed") {
        onTangemPayTransactionDetailsSheet { getHelpButton.assertIsDisplayed() }
    }
}

/** On the open transaction details sheet, asserts the Card field failed to load. */
fun BaseTestCase.assertTangemPayTransactionCardFieldError() {
    step("Assert 'Card' field shows the 'Error loading' state") {
        // The error lands with the failing single-transaction request, after the sheet opens.
        awaitSuccess {
            onTangemPayTransactionDetailsSheet {
                cardFieldTitle.assertIsDisplayed()
                cardFieldErrorText.assertIsDisplayed()
            }
        }
    }
}

/** Opens Tangem Pay and taps the card to reach the card management page. */
fun BaseTestCase.openTangemPayCardPage() {
    openTangemPay()
    step("Click on 'Card' button") {
        onTangemPayMainScreen { cardButton.clickWithAssertion() }
    }
    step("Assert card page 'More' button is displayed") {
        awaitSuccess { onTangemPayCardPageScreen { moreButton.assertIsDisplayed() } }
    }
}

/** From the already-open Payment account screen, taps the card to reach the card management page. */
fun BaseTestCase.openTangemPayCardPageFromPaymentAccount() {
    step("Assert payment account balance is displayed") {
        awaitSuccess { onTangemPayMainScreen { balance.assertIsDisplayed() } }
    }
    step("Click on 'Card' button") {
        onTangemPayMainScreen { cardButton.clickWithAssertion() }
    }
    step("Assert card page 'More' button is displayed") {
        awaitSuccess { onTangemPayCardPageScreen { moreButton.assertIsDisplayed() } }
    }
}

/** From the card page, taps the 'Add to wallet' banner and waits for the Google Pay guide. */
fun BaseTestCase.openTangemPayAddToWalletGuide() {
    step("Click on 'Add to wallet' banner") {
        awaitSuccess { onTangemPayCardPageScreen { addToWalletBanner.assertIsDisplayed() } }
        onTangemPayCardPageScreen { addToWalletBanner.performClick() }
    }
    step("Assert Add to wallet guide is displayed") {
        awaitSuccess { onTangemPayAddToWalletGuideScreen { container.assertIsDisplayed() } }
    }
}

/** From the card page, taps the 'Show details' row and waits for the revealed card number. */
fun BaseTestCase.revealCardDetailsFromCardPage() {
    step("Click on 'Show details' row") {
        onTangemPayCardPageScreen { showDetailsButton.clickWithAssertion() }
    }
    step("Assert revealed card number is displayed") {
        awaitSuccess { onTangemPayCardPageScreen { numberValue.assertIsDisplayed() } }
    }
}

/** Opens the card page and taps the card name to reach the rename screen. */
fun BaseTestCase.openTangemPayCardRename() {
    openTangemPayCardPage()
    step("Click on card name to start renaming") {
        awaitSuccess { onTangemPayCardPageScreen { cardNameEditButton.assertIsDisplayed() } }
        onTangemPayCardPageScreen { cardNameEditButton.performClick() }
    }
    step("Assert card rename screen is displayed") {
        awaitSuccess {
            onTangemPayCardRenameScreen {
                nameField.assertIsDisplayed()
                doneButton.assertIsDisplayed()
            }
        }
    }
}

/** Opens the card page and taps the 'PIN code' row to reach the PIN entry screen (requires an unset PIN). */
fun BaseTestCase.openTangemPayChangePin() {
    openTangemPayCardPage()
    step("Click on 'PIN code' row") {
        onTangemPayCardPageScreen { changePinRow.clickWithAssertion() }
    }
    step("Assert PIN entry screen is displayed") {
        awaitSuccess {
            onTangemPayChangePinScreen {
                title.assertIsDisplayed()
                inputField.assertIsDisplayed()
            }
        }
    }
}

/** Opens the card page and taps the 'PIN code' row to reach the current-PIN sheet (requires a PIN already set). */
fun BaseTestCase.openTangemPayViewPin() {
    openTangemPayCardPage()
    step("Click on 'PIN code' row") {
        onTangemPayCardPageScreen { changePinRow.clickWithAssertion() }
    }
    step("Assert current PIN sheet is displayed") {
        awaitSuccess { onTangemPayViewPinSheet { title.assertIsDisplayed() } }
    }
}

/** Opens the card page and taps 'Change' on the daily limit block to reach the limit setup screen. */
fun BaseTestCase.openTangemPayDailyLimitSetup() {
    openTangemPayCardPage()
    step("Click on 'Change' daily limit button") {
        awaitSuccess { onTangemPayCardPageScreen { dailyLimitChangeButton.assertIsDisplayed() } }
        onTangemPayCardPageScreen { dailyLimitChangeButton.performClick() }
    }
    step("Assert daily limit setup screen is displayed") {
        awaitSuccess { onTangemPayDailyLimitScreen { amountField.assertIsDisplayed() } }
        onTangemPayDailyLimitScreen { setLimitsButton.assertIsDisplayed() }
    }
}

fun BaseTestCase.openTangemPayCardActionsMenu() {
    step("Click on 'Actions' button") {
        awaitSuccess { onTangemPayCardPageScreen { actionsButton.assertIsEnabled() } }
        onTangemPayCardPageScreen { actionsButton.performClick() }
    }
    step("Assert 'Actions' menu is displayed") {
        awaitSuccess { onTangemPayCardPageScreen { actionsMenu.assertIsDisplayed() } }
    }
}

fun BaseTestCase.closeTangemPayCardActionsMenu() {
    step("Click on device 'Back' button") {
        device.uiDevice.pressBack()
    }
    step("Assert 'Actions' menu is not displayed") {
        awaitSuccess { onTangemPayCardPageScreen { actionsMenu.assertDoesNotExist() } }
    }
}

fun BaseTestCase.assertTangemPayCardActiveInActionsMenu() {
    openTangemPayCardActionsMenu()
    step("Assert 'Freeze' item is displayed in 'Actions' menu") {
        awaitSuccess { onTangemPayCardPageScreen { freezeMenuItem.assertIsDisplayed() } }
    }
    closeTangemPayCardActionsMenu()
}

fun BaseTestCase.assertTangemPayCardFrozenInActionsMenu() {
    openTangemPayCardActionsMenu()
    step("Assert 'Unfreeze' item is displayed in 'Actions' menu") {
        awaitSuccess { onTangemPayCardPageScreen { unfreezeMenuItem.assertIsDisplayed() } }
    }
    closeTangemPayCardActionsMenu()
}

fun BaseTestCase.freezeCardFromCardPage() {
    openTangemPayCardActionsMenu()
    step("Click on 'Freeze' menu item") {
        awaitSuccess { onTangemPayCardPageScreen { freezeMenuItem.assertIsDisplayed() } }
        onTangemPayCardPageScreen { freezeMenuItem.performClick() }
    }
    step("Assert freeze confirmation sheet is displayed") {
        awaitSuccess { onTangemPayFreezeConfirmation { freezeTitle.assertIsDisplayed() } }
    }
    step("Click on 'Submit' button (confirm freeze)") {
        onTangemPayFreezeConfirmation { submitButton.clickWithAssertion() }
    }
}

fun BaseTestCase.unfreezeCardFromCardPage() {
    openTangemPayCardActionsMenu()
    step("Click on 'Unfreeze' menu item") {
        awaitSuccess { onTangemPayCardPageScreen { unfreezeMenuItem.assertIsDisplayed() } }
        onTangemPayCardPageScreen { unfreezeMenuItem.performClick() }
    }
    step("Assert unfreeze confirmation sheet is displayed") {
        awaitSuccess { onTangemPayFreezeConfirmation { unfreezeTitle.assertIsDisplayed() } }
    }
    step("Click on 'Submit' button (confirm unfreeze)") {
        onTangemPayFreezeConfirmation { submitButton.clickWithAssertion() }
    }
}

fun BaseTestCase.assertTangemPayCardActionsEnabled() {
    step("Assert 'Details' button is enabled") {
        awaitSuccess { onTangemPayCardPageScreen { showDetailsControl.assertIsEnabled() } }
    }
    step("Assert 'PIN code' button is enabled") {
        awaitSuccess { onTangemPayCardPageScreen { changePinControl.assertIsEnabled() } }
    }
    step("Assert daily limit 'Change' button is enabled") {
        awaitSuccess { onTangemPayCardPageScreen { dailyLimitChangeButton.assertIsEnabled() } }
    }
}

fun BaseTestCase.assertTangemPayCardActionsLockedWhileFrozen() {
    step("Assert 'Details' button is disabled") {
        awaitSuccess { onTangemPayCardPageScreen { showDetailsControl.assertIsNotEnabled() } }
    }
    step("Assert 'PIN code' button is disabled") {
        awaitSuccess { onTangemPayCardPageScreen { changePinControl.assertIsNotEnabled() } }
    }
    step("Assert daily limit 'Change' button is enabled") {
        awaitSuccess { onTangemPayCardPageScreen { dailyLimitChangeButton.assertIsEnabled() } }
    }
}

fun BaseTestCase.openReissueSheet() {
    openTangemPayCardActionsMenu()
    step("Click on 'Replace' menu item") {
        awaitSuccess { onTangemPayCardPageScreen { replaceCardMenuItem.assertIsDisplayed() } }
        onTangemPayCardPageScreen { replaceCardMenuItem.performClick() }
    }
    step("Assert reissue bottom sheet is displayed") {
        awaitSuccess { onTangemPayReissueSheet { confirmButton.assertIsDisplayed() } }
    }
}

/** Imports the hot wallet, opens Withdraw, dismisses the stories, and lands on the Withdraw swap screen. */
fun BaseTestCase.openTangemPayWithdrawSwapScreen(expectedBalance: String = "10") {
    openTangemPay()
    step("Assert initial balance contains '$expectedBalance'") {
        onTangemPayMainScreen { balance.assertTextContainsSafe(expectedBalance, substring = true) }
    }
    step("Click on 'Withdraw' action chip") {
        onTangemPayMainScreen { withdrawButton.clickWithAssertion() }
    }
    closeSwapStoriesUntilWithdrawScreen()
}

fun BaseTestCase.openTangemPayWithdrawWithinPortfolio(expectedBalance: String = "10") {
    openTangemPay()
    step("Assert initial balance contains '$expectedBalance'") {
        onTangemPayMainScreen { balance.assertTextContainsSafe(expectedBalance, substring = true) }
    }
    openWithdrawHubFromPaymentAccount()
    step("Click on 'Within your portfolio' card") {
        onTangemPayWithdrawHubScreen { withinPortfolioCard.performClick() }
    }
    closeSwapStoriesUntilWithdrawScreen()
}

// Stories auto-advance; a tap can miss mid-animation — retry the close until the Withdraw screen shows.
private fun BaseTestCase.closeSwapStoriesUntilWithdrawScreen() {
    step("Close 'Swap stories' and land on the 'Withdraw' screen (USDC pre-filled as source)") {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            runCatching { onSwapStoriesScreen { closeButton.performClick() } }
            runCatching { onSwapTokenScreen { withdrawTitle.assertIsDisplayed() } }.isSuccess
        }
    }
}

/** On the withdraw Swap screen, picks [tokenName] as the receive token from the 'Main account' section. */
fun BaseTestCase.chooseWithdrawReceiveToken(tokenName: String) {
    step("Click on 'Choose token' button (to)") {
        onSwapTokenScreen { chooseTokenButton.clickWithAssertion() }
    }
    step("Click on 'Main account'") {
        onSwapSelectTokenScreen { tokenWithName("Main account").clickWithAssertion() }
    }
    step("Click on token '$tokenName'") {
        waitForIdle()
        onSwapSelectTokenScreen { tokenWithName(tokenName).clickWithAssertion() }
    }
}

/** Starts and ends on the Payment account; expects the first-time swap stories to be disabled. */
fun BaseTestCase.checkTangemPayWithdrawableOnlyOnNetwork(
    tokenName: String,
    networkName: String,
    otherNetworkNames: List<String>,
) {
    val polygonNetwork = "Polygon"
    val allFilterLabel = getResourceString(CoreResR.string.common_all)

    step("Assert 'Withdraw' button is enabled") {
        onTangemPayMainScreen { withdrawButtonControl.assertIsEnabled() }
    }
    step("Click on 'Withdraw' action chip") {
        onTangemPayMainScreen { withdrawButton.clickWithAssertion() }
    }
    step("Assert 'Withdraw' screen is displayed") {
        awaitSuccess { onSwapTokenScreen { withdrawTitle.assertIsDisplayed() } }
    }
    openWithdrawSourceTokenSelector()
    step("Assert only '$tokenName' on '$networkName' is displayed") {
        onSwapSelectTokenScreen {
            awaitSuccess { tokenWithNameAndNetwork(tokenName, networkName).assertIsDisplayed() }
            (otherNetworkNames + polygonNetwork).forEach { tokenWithNameAndNetwork(tokenName, it).assertDoesNotExist() }
        }
    }
    selectBalanceFilter(allFilterLabel)
    step("Assert '$tokenName' on '$polygonNetwork' and on '$networkName' are displayed") {
        onSwapSelectTokenScreen {
            awaitSuccess { tokenWithNameAndNetwork(tokenName, polygonNetwork).assertIsDisplayed() }
            tokenWithNameAndNetwork(tokenName, networkName).assertIsDisplayed()
        }
    }
    step("Click on 'Close' button on the token selector") {
        onSwapSelectTokenScreen { closeButton.clickWithAssertion() }
    }
    step("Click on 'Close' button on the 'Withdraw' screen") {
        onSwapTokenScreen { closeButton.clickWithAssertion() }
    }
    step("Assert payment account balance is displayed") {
        awaitSuccess { onTangemPayMainScreen { balance.assertIsDisplayed() } }
    }
}

/** On the withdraw Swap screen, opens the source token selector and expands the 'Payment' account. */
fun BaseTestCase.openWithdrawSourceTokenSelector() {
    step("Click on the source token in the 'From' block") {
        onSwapTokenScreen { swapSelectTokenIcon.clickWithAssertion() }
    }
    step("Assert '$PAY_ACCOUNT_ROW_NAME' account is displayed") {
        awaitSuccess { onSwapSelectTokenScreen { tokenWithName(PAY_ACCOUNT_ROW_NAME).assertIsDisplayed() } }
    }
    var isExpanded = false
    onSwapSelectTokenScreen { isExpanded = isAccountExpanded(PAY_ACCOUNT_ROW_NAME) }
    // The selector opens the account expanded when the 'Pay' group on Main was expanded before.
    if (!isExpanded) {
        step("Click on the '$PAY_ACCOUNT_ROW_NAME' account") {
            onSwapSelectTokenScreen { tokenWithName(PAY_ACCOUNT_ROW_NAME).performClick() }
        }
    }
}

/**
 * On the withdraw Swap screen, picks [tokenName] on [networkName] as the source token out of the
 * 'Payment' account — a multichain account holds the same symbol on several networks, so the network
 * is what makes the pick deterministic.
 */
fun BaseTestCase.chooseWithdrawSourceToken(tokenName: String, networkName: String) {
    openWithdrawSourceTokenSelector()
    step("Click on token '$tokenName' on '$networkName'") {
        awaitSuccess {
            onSwapSelectTokenScreen { tokenWithNameAndNetwork(tokenName, networkName).assertIsDisplayed() }
        }
        onSwapSelectTokenScreen { tokenWithNameAndNetwork(tokenName, networkName).performClick() }
    }
}

fun BaseTestCase.awaitTangemPayWithdrawOrderPolls(
    orderEndpoint: String,
    expectedCount: Int,
    timeoutMillis: Long = WAIT_UNTIL_TIMEOUT,
) {
    awaitAssert(timeoutMillis) {
        val actualCount = getWireMockRequestCount("GET", orderEndpoint)
        if (actualCount < expectedCount) {
            throw AssertionError("Expected at least $expectedCount requests to $orderEndpoint, got $actualCount")
        }
    }
}

fun BaseTestCase.openTangemPayWithdrawReadyToConfirm(receiveToken: String, amount: String) {
    step("Open Tangem Pay withdraw Swap screen") { openTangemPayWithdrawSwapScreen() }
    step("Choose receive token '$receiveToken'") { chooseWithdrawReceiveToken(receiveToken) }
    enterWithdrawAmount(amount)
    step("Assert receive amount is displayed") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) { onSwapTokenScreen { receiveAmount.assertIsDisplayed() } }
    }
}

// The withdraw HoldToConfirm re-disables during the ~10s quote refresh; re-hold each poll until it takes.
fun BaseTestCase.confirmTangemPayWithdrawByHolding(accessCode: String? = null) {
    // Scoped to the swap screen: the token details screen under it stays composed with buttons of its own.
    val swapScreenButton = hasTestTag(BaseButtonTestTags.BUTTON) and
        !hasAnyAncestor(hasTestTag(BaseDialogTestTags.CONTAINER)) and
        hasAnyAncestor(hasTestTag(SwapTokenScreenTestTags.CONTAINER))
    val accessCodeInput = hasTestTag(HotWalletAccessCodeTestTags.ACCESS_CODE_INPUT)
    val inProgressTitle = hasText(getResourceString(CoreResR.string.swap_in_progress)) or
        hasText(getResourceString(CoreResR.string.transfer_in_progress_title))
    val withdrawErrorDialog = hasTestTag(BaseDialogTestTags.CONTAINER) and
        hasAnyDescendant(hasText(getResourceString(CoreResR.string.common_unknown_error)))
    // The tree is briefly gone while the success screen replaces the swap screen.
    fun isConfirmationStarted(): Boolean = runCatching {
        composeTestRule.onAllNodes(accessCodeInput).fetchSemanticsNodes().isNotEmpty() ||
            composeTestRule.onAllNodes(inProgressTitle, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    // Raw Compose on purpose: a Kakao check here waits out Kaspresso's 10 s flaky-safety retry.
    fun isHoldOutcomeShown(): Boolean =
        runCatching { composeTestRule.onNode(withdrawErrorDialog).assertExists() }.isSuccess || isConfirmationStarted()

    composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_VERY_LONG) {
        // Checked before the hold: on the success screen the last button is 'Close'.
        if (isHoldOutcomeShown()) return@waitUntil true
        // HoldToConfirm is always last — withdraw renders an extra BASE_BUTTON for notifications.
        runCatching {
            val buttons = composeTestRule.onAllNodes(swapScreenButton)
            val count = buttons.fetchSemanticsNodes().size
            if (count > 0) buttons[count - 1].performTouchInput { longClick(durationMillis = HOLD_DURATION_MS) }
        }
        // A confirmed hold shows its outcome only after a network round-trip; holding again sooner submits twice.
        runCatching {
            composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_SHORT) { isHoldOutcomeShown() }
        }.isSuccess
    }
    if (accessCode != null && composeTestRule.onAllNodes(accessCodeInput).fetchSemanticsNodes().isNotEmpty()) {
        composeTestRule.onNode(accessCodeInput).performTextInput(accessCode)
        // Kaspresso treats an open keyboard as a system dialog and stalls every later check on it.
        Espresso.closeSoftKeyboard()
        waitForIdle()
    }
}

/** Enters [amount] into the withdraw Swap 'from' field and dismisses the keyboard. */
fun BaseTestCase.enterWithdrawAmount(amount: String) {
    step("Enter withdraw amount '$amount'") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) { onSwapTokenScreen { textInput.assertIsDisplayed() } }
        onSwapTokenScreen {
            textInput.clickWithAssertion()
            textInput.performTextReplacement(amount)
        }
    }
    step("Dismiss keyboard") {
        Espresso.closeSoftKeyboard()
        waitForIdle()
    }
}

// Compose Test gesture — UiAutomator swipe doesn't reach Material3 PullToRefreshBox's NestedScrollConnection.
fun BaseTestCase.pullToRefreshTangemPay() {
    val balance = composeTestRule.onNode(hasTestTag(TangemPayTestTags.PAYMENT_ACCOUNT_BALANCE))
    balance.performTouchInput {
        swipeDown(startY = 0f, endY = visibleSize.height.toFloat() * 6f, durationMillis = 800)
    }
    composeTestRule.mainClock.advanceTimeBy(2_000L)
    waitForIdle()
}

/**
 * From the open payment account screen, taps '+' and walks the 'Order new card' type step to land on
 * the 'Issue an additional card?' bottom sheet.
 */
fun BaseTestCase.openTangemPayIssueCardSheet() {
    step("Click on 'Add card' button") {
        awaitSuccess { onTangemPayMainScreen { addCardButton.assertIsDisplayed() } }
        onTangemPayMainScreen { addCardButton.performClick() }
    }
    step("Assert 'Order new card' screen is displayed with 'Virtual' selected") {
        awaitSuccess { onTangemPayOrderCardTypeScreen { title.assertIsDisplayed() } }
        onTangemPayOrderCardTypeScreen { virtualTab.assertIsDisplayed() }
    }
    step("Click on 'Select' button") {
        // The button stays disabled until the offers request resolves the virtual issue fee.
        awaitSuccess { onTangemPayOrderCardTypeScreen { selectButton.assertIsEnabled() } }
        onTangemPayOrderCardTypeScreen { selectButton.performClick() }
    }
    step("Assert 'Issue an additional card?' sheet is displayed") {
        awaitSuccess { onTangemPayIssueCardSheet { title.assertIsDisplayed() } }
    }
}

/** On the open issue sheet, asserts the header block and the issue fee value. */
fun BaseTestCase.assertTangemPayIssueCardSheetContent(expectedFee: String) {
    step("Assert issue sheet title and description are displayed") {
        onTangemPayIssueCardSheet {
            title.assertIsDisplayed()
            description.assertIsDisplayed()
        }
    }
    step("Assert issue fee equals '$expectedFee'") {
        awaitSuccess { onTangemPayIssueCardSheet { feeValue.assertTextEquals(expectedFee) } }
    }
}

/** On the open issue sheet, asserts the insufficient-funds block with the issue action out of reach. */
fun BaseTestCase.assertTangemPayIssueCardUnableToCoverFee() {
    step("Assert 'Unable to cover fee' notification is displayed") {
        awaitSuccess { onTangemPayIssueCardSheet { insufficientFundsTitle.assertIsDisplayed() } }
        onTangemPayIssueCardSheet { insufficientFundsSubtitle.assertIsDisplayed() }
    }
    step("Assert 'Issue card' button is disabled and 'Add funds' button is displayed") {
        onTangemPayIssueCardSheet {
            issueCardButton.assertIsNotEnabled()
            addFundsButton.assertIsDisplayed()
        }
    }
}

/** Confirms the issue on the open sheet and waits for the payment account 'Issuing' banner. */
fun BaseTestCase.confirmTangemPayCardIssue() {
    step("Click on 'Issue card' button") {
        onTangemPayIssueCardSheet { issueCardButton.clickWithAssertion() }
    }
    step("Assert 'Issuing a new digital card' banner is displayed on the payment account") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { issuingCardBanner.assertIsDisplayed() }
        }
    }
}

/**
 * From the Main screen, issues one additional card end to end and comes back to Main. [cardsStateAfterIssue]
 * is the `tangem_pay_card_issue` state that surfaces the freshly issued card in `customer/me`.
 */
fun BaseTestCase.issueAdditionalCardFromMainScreen(cardsStateAfterIssue: String) {
    val cardIssueScenario = "tangem_pay_card_issue"
    val issueOrderScenario = "tangem_pay_card_issue_order"
    val issueOrderStartedState = "Started"
    val issueOrderCompletedState = "Completed"
    val issueOrdersScenario = "tangem_pay_card_issue_orders"
    val issueOrdersEmptyState = "Empty"

    step("Click on Tangem Pay tile") {
        clickTangemPayTileUntilPaymentAccountOpens()
    }
    step("Assert payment account balance is displayed") {
        awaitSuccess { onTangemPayMainScreen { balance.assertIsDisplayed() } }
    }
    openTangemPayIssueCardSheet()
    confirmTangemPayCardIssue()
    step("Switch WireMock scenario '$cardIssueScenario' to '$cardsStateAfterIssue'") {
        setWireMockScenarioState(cardIssueScenario, cardsStateAfterIssue)
    }
    step("Switch WireMock scenario '$issueOrderScenario' to '$issueOrderCompletedState'") {
        setWireMockScenarioState(issueOrderScenario, issueOrderCompletedState)
    }
    refreshTangemPayUntilIssuingBannerIsGone()
    step("Re-arm the issue scenarios for the next card") {
        setWireMockScenarioState(issueOrderScenario, issueOrderStartedState)
        setWireMockScenarioState(issueOrdersScenario, issueOrdersEmptyState)
    }
    step("Return to the Main screen") {
        Espresso.pressBack()
        awaitSuccess { onTangemPayMainScreen { mainScreenTile.assertIsDisplayed() } }
    }
}

fun BaseTestCase.refreshTangemPayUntilIssuingBannerIsGone() {
    step("Refresh until the issuing banner is gone") {
        // Pull-to-refresh is idempotent, so it is repeated per iteration until the completed order lands.
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            pullToRefreshTangemPay()
            runCatching { onTangemPayMainScreen { issuingCardBanner.assertDoesNotExist() } }.isSuccess
        }
    }
}

/** From the open payment account screen, opens the 'Add funds' bottom sheet. */
fun BaseTestCase.openTangemPayAddFunds() {
    step("Click on 'Add funds' button") {
        awaitSuccess { onTangemPayMainScreen { topUpButton.assertIsDisplayed() } }
        onTangemPayMainScreen { topUpButton.performClick() }
    }
    // Gated on an option rather than the title: the sheet's title repeats the action chip's own label, so a
    // disabled chip that never opened the sheet would satisfy a title assertion.
    step("Assert 'Add funds' sheet is displayed") {
        awaitSuccess { onTangemPayAddFundsSheet { receiveOption.assertIsDisplayed() } }
    }
}

// The sheet snapshots the on-ramp state when it opens, so a sheet opened while the order is pending never updates.
fun BaseTestCase.openTangemPayAddFundsWithBankTransferAvailable() {
    repeat(BANK_TRANSFER_AVAILABILITY_ATTEMPTS) {
        openTangemPayAddFunds()
        var isAvailable = false
        onTangemPayAddFundsSheet { isAvailable = bankTransferAvailableDescription.isDisplayedSafely() }
        if (isAvailable) return
        step("Close 'Add funds' sheet while the bank transfer is still pending") {
            device.uiDevice.pressBack()
            awaitSuccess { onTangemPayAddFundsSheet { receiveOption.assertDoesNotExist() } }
        }
    }
    throw AssertionError("Bank transfer did not become available after $BANK_TRANSFER_AVAILABILITY_ATTEMPTS attempts")
}

fun BaseTestCase.clickTangemPayBankTransferOption() {
    openTangemPayAddFunds()
    step("Assert 'From a bank account' option is displayed") {
        onTangemPayAddFundsSheet { bankTransferOption.assertIsDisplayed() }
    }
    step("Click on 'From a bank account' option") {
        onTangemPayAddFundsSheet { bankTransferOption.performClick() }
    }
}

fun BaseTestCase.openTangemPayBankTransferOnboarding() {
    clickTangemPayBankTransferOption()
    step("Assert bank transfer onboarding screen is displayed") {
        awaitSuccess { onTangemPayBankTransferOnboardingScreen { continueButton.assertIsDisplayed() } }
    }
}

fun BaseTestCase.assertVirtualAccountFee(feeType: String, expectedTitle: String, expectedValue: String) {
    step("Assert '$expectedTitle' fee equals '$expectedValue'") {
        awaitSuccess {
            onTangemPayBankTransferOnboardingScreen {
                feeTitle(feeType).assertTextEquals(expectedTitle)
                feeValue(feeType).assertTextEquals(expectedValue)
            }
        }
    }
}

/**
 * Asserts the [feeType] row is absent. Both rows are rendered as shimmer placeholders while the fees load,
 * so call this only after the onboarding has settled — an asserted fee row or the error banner.
 */
fun BaseTestCase.assertVirtualAccountFeeNotDisplayed(feeType: String, expectedTitle: String) {
    step("Assert '$expectedTitle' fee row is not displayed") {
        onTangemPayBankTransferOnboardingScreen { feeTitle(feeType).assertVisibility(shouldBeDisplayed = false) }
    }
}

/** Opens the payment account of a deactivated customer and asserts the account-closed banner. */
fun BaseTestCase.openDeactivatedTangemPay() {
    openTangemPay()
    step("Assert 'Your account has been closed' banner is displayed") {
        awaitSuccess { onTangemPayMainScreen { accountClosedBannerTitle.assertIsDisplayed() } }
    }
}

/** Confirms the 'Remove account?' dialog raised by either of the two removal entry points. */
fun BaseTestCase.confirmTangemPayAccountRemoval() {
    val alertTitle = getResourceString(CoreResR.string.tangempay_remove_account_alert_title)

    step("Assert '$alertTitle' dialog is displayed") {
        awaitSuccess { onDialog { containerWithText(alertTitle).assertIsDisplayed() } }
    }
    step("Click on 'Remove account' button") {
        onDialog { removeAccountButton.performClick() }
    }
}

/** Asserts the Main screen renders without the Tangem Pay block. */
fun BaseTestCase.assertTangemPayTileNotDisplayed() {
    step("Assert 'Main' screen is displayed") {
        awaitSuccess { onMainScreen { screenContainer.assertIsDisplayed() } }
    }
    step("Assert Tangem Pay block is not displayed") {
        awaitSuccess { onTangemPayMainScreen { mainScreenTile.assertDoesNotExist() } }
    }
}

/** Number of account-removal requests WireMock has served so far; the journal outlives a single test. */
fun BaseTestCase.getTangemPayRemovalRequestCount(): Int =
    getWireMockRequestCount(method = "PATCH", urlPathPattern = PAY_ENABLED_ENDPOINT)

/**
 * Asserts the removal took effect: the request reached the backend (compared against [countBefore], since the
 * WireMock journal outlives a single test) and the Tangem Pay block is gone, both now and after a restart.
 */
fun BaseTestCase.assertTangemPayAccountRemoved(countBefore: Int, packageName: String) {
    step("Assert Tangem Pay block is not displayed on Main") {
        assertTangemPayTileNotDisplayed()
    }
    step("Assert '$PAY_ENABLED_ENDPOINT' request was sent") {
        val countAfter = getTangemPayRemovalRequestCount()
        Assert.assertTrue(
            "Removing the account should call $PAY_ENABLED_ENDPOINT, count stayed $countAfter",
            countAfter > countBefore,
        )
    }
    step("Force-close and re-launch the app") {
        restartApp(packageName)
    }
    step("Assert Tangem Pay block is still not displayed on Main") {
        assertTangemPayTileNotDisplayed()
    }
}

/**
 * On the open 'Add funds' sheet, takes 'From another wallet or exchange' through the network picker into
 * the receive sheet of [network], and returns the deposit address it shows.
 */
fun BaseTestCase.openTangemPayReceiveSheet(network: String): String {
    openTangemPayChooseNetworkSheet()
    step("Click on the '$network' network") {
        awaitSuccess { onTangemPayChooseNetworkSheet { networkItem(network).assertIsDisplayed() } }
        onTangemPayChooseNetworkSheet { networkItem(network).performClick() }
    }
    return readTangemPayDepositAddress()
}

/** From Main, opens the payment account, its 'Add funds' sheet and the multichain 'Choose network' sheet. */
fun BaseTestCase.openTangemPayChooseNetworkSheetFromMain() {
    openTangemPay()
    openTangemPayAddFunds()
    openTangemPayChooseNetworkSheet()
}

/** From the open 'Add funds' sheet, opens the multichain 'Choose network' bottom sheet. */
fun BaseTestCase.openTangemPayChooseNetworkSheet() {
    step("Click on 'From another wallet or exchange' option") {
        onTangemPayAddFundsSheet { receiveOption.clickWithAssertion() }
    }
    step("Assert 'Choose network' sheet is displayed") {
        awaitSuccess { onTangemPayChooseNetworkSheet { title.assertIsDisplayed() } }
    }
}

/**
 * Reads the deposit address off the open Pay receive sheet. The sheet renders before the network status
 * arrives, and an address-less sheet keeps its actions disabled — so the wait is on the address itself,
 * not on the node being on screen.
 */
fun BaseTestCase.readTangemPayDepositAddress(): String {
    var depositAddress = ""
    step("Read the deposit address on the receive sheet") {
        awaitSuccess {
            onTangemPayReceiveSheet { depositAddress = address.extractText() }
            if (depositAddress.isBlank()) throw AssertionError("Deposit address has not arrived yet")
        }
    }
    return depositAddress
}

/**
 * Asserts the receive sheet of a just-activated network opened by itself and carries its deposit address.
 * The order behind the activation is polled every 5s and only its terminal status refreshes the account
 * status, so the sheet is several polls away from the tap.
 */
fun BaseTestCase.assertTangemPayActivatedNetworkReceiveSheet(
    networkName: String,
    tokensLabel: String,
    depositAddress: String,
) {
    step("Assert the receive sheet for '$networkName' is displayed once the network is issued") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_VERY_LONG) {
            onTangemPayReceiveSheet {
                tokensOnNetworkHeading(tokensLabel, networkName).assertIsDisplayed()
            }
        }
        onTangemPayReceiveSheet { address.assertTextEquals(depositAddress) }
    }
}

/** Asserts the QR code on the Tangem Pay receive sheet encodes [expectedAddress]. */
fun BaseTestCase.assertTangemPayQrCodeEncodes(expectedAddress: String) {
    step("Assert the QR code encodes '$expectedAddress'") {
        onTangemPayReceiveSheet {
            Assert.assertEquals(expectedAddress, decodeQrCode(captureQrCodeBitmap()))
        }
    }
}

/** Opens Tangem Pay and taps the card tile at [index] to reach the card management page of that card. */
fun BaseTestCase.openTangemPayCardPageAt(index: Int, expectedLastDigits: String) {
    openTangemPay()
    step("Click on the card tile at position $index") {
        awaitSuccess { onTangemPayMainScreen { cardButtonAt(index).assertIsDisplayed() } }
        onTangemPayMainScreen { cardButtonAt(index).performClick() }
    }
    step("Assert the card page of the card ending with '$expectedLastDigits' is displayed") {
        awaitSuccess {
            onTangemPayCardPageScreen { cardNumberShortWith(expectedLastDigits).assertIsDisplayed() }
        }
    }
}

fun BaseTestCase.openTangemPayCardActionsMenuWithClose() {
    openTangemPayCardActionsMenu()
    step("Assert 'Close' item is displayed in 'Actions' menu") {
        awaitSuccess { onTangemPayCardPageScreen { closeCardMenuItem.assertIsDisplayed() } }
    }
    step("Assert 'Close' item is enabled") {
        onTangemPayCardPageScreen { closeCardMenuItem.assertIsEnabled() }
    }
}

fun BaseTestCase.openTangemPayCloseCardSheet() {
    step("Click on 'Close' menu item") {
        onTangemPayCardPageScreen { closeCardMenuItem.performClick() }
    }
    step("Assert close card bottom sheet is displayed") {
        awaitSuccess { onTangemPayCloseCardSheet { title.assertIsDisplayed() } }
    }
}

fun BaseTestCase.assertTangemPayCloseOnlyCardSheet() {
    val expectedTitle = getResourceString(CoreResR.string.tangempay_close_card_sheet_title_only_card)
    val expectedDescription = getResourceString(CoreResR.string.tangempay_close_card_sheet_description_with_freeze_hint)
    step("Assert the title is '$expectedTitle'") {
        onTangemPayCloseCardSheet { title.assertTextEquals(expectedTitle) }
    }
    step("Assert the description is '$expectedDescription'") {
        onTangemPayCloseCardSheet { description.assertTextEquals(expectedDescription) }
    }
    step("Assert 'Freeze instead' primary button is displayed") {
        onTangemPayCloseCardSheet { freezeInsteadButton.assertIsDisplayed() }
    }
    step("Assert 'Close card' secondary button is displayed") {
        onTangemPayCloseCardSheet { closeCardButton.assertIsDisplayed() }
    }
}

fun BaseTestCase.assertTangemPayCloseCardSheet(cardName: String, lastDigits: String, isFrozen: Boolean) {
    val expectedTitle = getResourceString(CoreResR.string.tangempay_close_card_sheet_title, "$cardName ••$lastDigits")
    val expectedDescription = getResourceString(
        if (isFrozen) {
            CoreResR.string.tangempay_close_card_sheet_description
        } else {
            CoreResR.string.tangempay_close_card_sheet_description_with_freeze_hint
        },
    )
    step("Assert the title is '$expectedTitle'") {
        onTangemPayCloseCardSheet { title.assertTextEquals(expectedTitle) }
    }
    step("Assert the description is '$expectedDescription'") {
        onTangemPayCloseCardSheet { description.assertTextEquals(expectedDescription) }
    }
    step("Assert 'Close card' button is displayed") {
        onTangemPayCloseCardSheet { closeCardButton.assertIsDisplayed() }
    }
    if (isFrozen) {
        step("Assert 'Keep card' button is displayed") {
            onTangemPayCloseCardSheet { keepCardButton.assertIsDisplayed() }
        }
        step("Assert 'Freeze instead' button is not displayed") {
            onTangemPayCloseCardSheet { freezeInsteadButton.assertDoesNotExist() }
        }
    } else {
        step("Assert 'Freeze instead' button is displayed") {
            onTangemPayCloseCardSheet { freezeInsteadButton.assertIsDisplayed() }
        }
    }
}

/** On the open 'Close your card?' sheet, confirms the closure and waits for the card page closing banner. */
fun BaseTestCase.confirmTangemPayCardClose() {
    step("Click on 'Close card' button") {
        onTangemPayCloseCardSheet { closeCardButton.clickWithAssertion() }
    }
    step("Assert the card page shows the closing progress state") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayCardPageScreen { closingInProgressBlock.assertIsDisplayed() }
        }
    }
}

fun BaseTestCase.assertTangemPayCardClosed(
    closedCardName: String,
    closedLastDigits: String,
    remainingLastDigits: String,
) {
    val closedToast = getResourceString(CoreResR.string.tangempay_card_closed_toast_named, closedCardName)
    step("Assert '$closedToast' toast is displayed") {
        assertSnackbarWithText(closedToast, timeoutMs = WAIT_UNTIL_TIMEOUT_VERY_LONG)
    }
    step("Assert the payment account screen is displayed") {
        awaitSuccess { onTangemPayMainScreen { balance.assertIsDisplayed() } }
    }
    step("Assert the card ending with '$closedLastDigits' is not displayed on the payment account") {
        onTangemPayMainScreen {
            cardTileWithDigits(remainingLastDigits).assertIsDisplayed()
            cardTileWithDigits(closedLastDigits).assertVisibility(shouldBeDisplayed = false)
        }
    }
}

fun BaseTestCase.openTangemPayVirtualAccountRequisites() {
    clickTangemPayBankTransferOption()
    assertTangemPayVirtualAccountRequisitesDisplayed()
}

fun BaseTestCase.assertTangemPayVirtualAccountRequisitesDisplayed() {
    step("Assert virtual account banking details are displayed") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onVirtualAccountRequisitesBottomSheet {
                requisiteValue(VirtualAccountRequisitesBottomSheetPageObject.ACCOUNT_NUMBER).assertIsDisplayed()
            }
        }
    }
}

fun BaseTestCase.assertVirtualAccountRequisite(field: String, expectedValue: String) {
    step("Assert '$field' equals '$expectedValue'") {
        onVirtualAccountRequisitesBottomSheet {
            requisiteValue(field).performScrollTo()
            requisiteValue(field).assertTextEquals(expectedValue)
        }
    }
}

fun countPaymentAccountOnrampFeesRequests(): Int =
    findWireMockRequestUrls("GET", FEES_ENDPOINT).count { url ->
        val uri = Uri.parse(url)
        uri.getQueryParameter(FEES_ACCOUNT_TYPE_PARAM) == FEES_PAYMENT_ACCOUNT_TYPE &&
            FEES_ONRAMP_GROUP in uri.getQueryParameters(FEES_GROUPS_PARAM)
    }

fun countNonPaymentAccountFeesRequests(): Int =
    getWireMockRequestCount("GET", FEES_ENDPOINT) -
        getWireMockRequestCountByQueryParam("GET", FEES_ENDPOINT, FEES_ACCOUNT_TYPE_PARAM, FEES_PAYMENT_ACCOUNT_TYPE)

fun BaseTestCase.assertVirtualAccountRequisiteFee(feeType: String, expectedTitle: String, expectedValue: String) {
    step("Assert '$expectedTitle' fee equals '$expectedValue'") {
        awaitSuccess {
            onVirtualAccountRequisitesBottomSheet {
                feeTitle(feeType).performScrollTo()
                feeTitle(feeType).assertTextEquals(expectedTitle)
                feeValue(feeType).assertTextEquals(expectedValue)
            }
        }
    }
}

fun BaseTestCase.copyVirtualAccountRequisite(field: String, expectedValue: String) {
    step("Clear the clipboard") { clearClipboard() }
    step("Click on the 'Copy' button of '$field'") {
        onVirtualAccountRequisitesBottomSheet {
            copyButton(field).performScrollTo()
            copyButton(field).performClick()
        }
    }
    step("Assert '$expectedValue' is copied to the clipboard") {
        assertClipboardTextEquals(expectedValue)
    }
}

/** From the open payment account screen, goes back to Main and opens the payment account again. */
fun BaseTestCase.reopenTangemPayFromMain() {
    step("Return to the Main screen") {
        device.uiDevice.pressBack()
        awaitSuccess { onTangemPayMainScreen { mainScreenTile.assertIsDisplayed() } }
    }
    step("Click on Tangem Pay tile") {
        clickTangemPayTileUntilPaymentAccountOpens()
    }
    step("Assert payment account balance is displayed") {
        awaitSuccess { onTangemPayMainScreen { balance.assertIsDisplayed() } }
    }
}

fun BaseTestCase.openMainScreenWithHotAndCardWallets() {
    importTangemPayHotWallet()
    step("Add a second card wallet") { addNewCardWallet(WalletMockContent) }
}

fun BaseTestCase.clickGetCardOnTangemPayOnboarding() {
    awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
        onTangemPayOnboardingScreen { getCardButton.assertIsDisplayed() }
    }
    onTangemPayOnboardingScreen { getCardButton.performClick() }
}

fun BaseTestCase.assertTangemPayWalletSelectorListsWallets(vararg walletNames: String) {
    walletNames.forEach { walletName ->
        step("Assert '$walletName' wallet is displayed in the wallet selection sheet") {
            awaitSuccess { onPortfolioSelectorSheet { portfolioOption(walletName).assertIsDisplayed() } }
        }
    }
}

fun BaseTestCase.openAndCloseTangemPayKycInProgressSheet() {
    val kycInProgressText = getResourceString(CoreResR.string.tangempay_kyc_in_progress)
    val viewStatusText = getResourceString(CoreResR.string.tangempay_kyc_in_progress_notification_button)
    step("Click on Tangem Pay tile") {
        onTangemPayMainScreen { mainScreenTile.clickWithAssertion() }
    }
    step("Assert KYC in progress sheet is displayed") {
        awaitSuccess {
            onTangemPayKycSheet {
                title(kycInProgressText).assertIsDisplayed()
                primaryButtonWithText(viewStatusText).assertIsDisplayed()
            }
        }
    }
    step("Click on 'Close' button") {
        onTangemPayKycSheet { closeButton.clickWithAssertion() }
    }
    step("Assert KYC in progress sheet is not displayed") {
        awaitSuccess { onTangemPayKycSheet { primaryButtonWithText(viewStatusText).assertDoesNotExist() } }
    }
}

fun BaseTestCase.assertTangemPayTileOfDisplayedWallet(tileSubtitle: String, fiatBalance: String) {
    step("Assert Tangem Pay tile shows '$tileSubtitle' and '$fiatBalance'") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onTangemPayMainScreen { tileWithSubtitleAndBalance(tileSubtitle, fiatBalance).assertIsDisplayed() }
        }
    }
}

fun BaseTestCase.openTangemPayFromTileWithSubtitle(tileSubtitle: String) {
    step("Click on Tangem Pay tile with '$tileSubtitle'") {
        onTangemPayMainScreen { tileWithSubtitle(tileSubtitle).performClick() }
    }
    step("Assert payment account balance is displayed") {
        awaitSuccess { onTangemPayMainScreen { balance.assertIsDisplayed() } }
    }
}

fun BaseTestCase.openTangemPayOfDisplayedWallet() {
    step("Click on Tangem Pay tile") {
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) { onMainScreen { clickOnScreenTangemPayTile() } }
    }
    step("Assert payment account balance is displayed") {
        awaitSuccess { onTangemPayMainScreen { balance.assertIsDisplayed() } }
    }
}

fun BaseTestCase.assertTangemPayPaymentAccountData(
    fiatBalance: String,
    cardDigits: List<String>,
    transaction: String,
    otherWalletTransaction: String,
) {
    step("Assert payment account balance contains '$fiatBalance'") {
        awaitSuccess { onTangemPayMainScreen { balance.assertTextContainsSafe(fiatBalance, substring = true) } }
    }
    cardDigits.forEach { digits ->
        step("Assert card '$digits' is displayed") {
            onTangemPayMainScreen { cardTileWithDigits(digits).assertIsDisplayed() }
        }
    }
    assertTangemPayTransactionRowDisplayed(transaction)
    step("Assert '$otherWalletTransaction' transaction row is not displayed") {
        onTangemPayMainScreen { transactionRowWithText(otherWalletTransaction).assertDoesNotExist() }
    }
}

fun BaseTestCase.returnToMainFromTangemPay() {
    step("Click on 'Back' button") { device.uiDevice.pressBack() }
    step("Assert 'Main' screen is displayed") {
        awaitSuccess { onMainScreenTopBar { moreButton.assertIsDisplayed() } }
    }
}

fun BaseTestCase.awaitTangemPayStatusOfSelectedWallet(
    userWalletsListRepository: UserWalletsListRepository,
    paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
    expectedStatus: KClass<out PaymentAccountStatusValue>,
) {
    awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
        val userWalletId = checkNotNull(userWalletsListRepository.selectedUserWallet.value).walletId
        val status = runBlocking {
            paymentAccountStatusFetcher(userWalletId).getOrElse { throw it }
            withTimeoutOrNull(PAYMENT_STATUS_READ_TIMEOUT_MILLIS) { paymentAccountStatusSupplier(userWalletId).first() }
        }
        check(expectedStatus.isInstance(status?.value)) { "Tangem Pay status is ${status?.value}" }
    }
}

fun BaseTestCase.awaitMainTotalBalanceIncludingTangemPay(moneyAccountBalance: String? = null): String {
    revealAccountTokensOnMain(getResourceString(CoreResR.string.account_main_account_title))
    var totalBalance = ""
    var lastMismatch: Throwable? = null
    val isMatched = runCatching {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            runCatching { totalBalance = readMainTotalBalanceIncludingTangemPay(moneyAccountBalance) }
                .onFailure { lastMismatch = it }
                .isSuccess
        }
    }.isSuccess
    if (!isMatched) throw AssertionError("Main total balance did not match", lastMismatch)
    return totalBalance
}

private fun BaseTestCase.readMainTotalBalanceIncludingTangemPay(moneyAccountBalance: String?): String {
    var total = ""
    var paymentAccountBalance = ""
    var tokenBalances: List<Pair<String, String>> = emptyList()
    onMainScreen { total = totalBalanceText.extractText() }
    onTangemPayMainScreen { paymentAccountBalance = tileBalance.extractText() }
    onMainScreen { tokenBalances = getDisplayedTokenBalances() }
    if (tokenBalances.none { (_, fiatAmount) -> fiatAmount.parseNumericBalance().signum() > 0 }) {
        throw AssertionError("No token with a positive balance among $tokenBalances")
    }
    if (moneyAccountBalance != null) {
        var isMoneyAccountBalanceShown = false
        onMoneyAccountScreen { isMoneyAccountBalanceShown = isMainRowWithTextShown(moneyAccountBalance) }
        if (!isMoneyAccountBalanceShown) {
            throw AssertionError("Money account row with '$moneyAccountBalance' is not shown")
        }
    }
    val expectedTotal = tokenBalances.sumOf { (_, fiatAmount) -> fiatAmount.parseNumericBalance() } +
        paymentAccountBalance.parseNumericBalance() +
        (moneyAccountBalance?.parseNumericBalance() ?: BigDecimal.ZERO)
    if (total.parseNumericBalance().compareTo(expectedTotal) != 0) {
        throw AssertionError(
            "Total '$total' should equal tokens $tokenBalances plus Payment account '$paymentAccountBalance'" +
                " plus Money account '${moneyAccountBalance.orEmpty()}'",
        )
    }
    return total
}

fun countTangemPayBankCredentialsRequests(): Int = getWireMockRequestCount("GET", VA_BANK_CREDENTIALS_ENDPOINT)

fun findTangemPayBankCredentialsRails(): List<String> =
    findWireMockRequestQueryParamValues("GET", VA_BANK_CREDENTIALS_ENDPOINT, RAILS_QUERY_PARAM)

fun assertTangemPayBankCredentialsRequestedWithoutRails(requestsBefore: Int, railsBefore: List<String>) {
    Assert.assertTrue(
        "$VA_BANK_CREDENTIALS_ENDPOINT should be requested",
        countTangemPayBankCredentialsRequests() > requestsBefore,
    )
    Assert.assertEquals(
        "No $VA_BANK_CREDENTIALS_ENDPOINT request should carry '$RAILS_QUERY_PARAM'",
        railsBefore,
        findTangemPayBankCredentialsRails(),
    )
}

private const val BANK_TRANSFER_AVAILABILITY_ATTEMPTS = 3
private const val VA_BANK_CREDENTIALS_ENDPOINT = "/bff-v2/v1/account/bank-credentials/mock-va-product-id"
private const val RAILS_QUERY_PARAM = "rails"