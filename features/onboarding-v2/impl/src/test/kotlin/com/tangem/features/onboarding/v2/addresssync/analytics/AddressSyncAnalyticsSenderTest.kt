package com.tangem.features.onboarding.v2.addresssync.analytics

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.DerivationOutcome
import com.tangem.domain.wallets.usecase.DeriveCurrencyAndOwnerKeysUseCase
import com.tangem.features.onboarding.v2.addresssync.interactor.SyncWalletOnDeviceInteractor.WalletSyncOutcome
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.ExistingWallet.SyncFinished
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AddressSyncAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase = mockk()
    private val currentTimeProvider: CurrentTimeProvider = mockk()

    private val userWalletId = UserWalletId("011")
    private val firstAccountCurrencies = listOf<CryptoCurrency>(mockk(), mockk(), mockk())
    private val secondAccountCurrencies = listOf<CryptoCurrency>(mockk(), mockk())
    private val accountList: AccountList = mockk {
        every { accounts } returns listOf(
            createAccount(firstAccountCurrencies),
            createAccount(secondAccountCurrencies),
            mockk<Account.Payment>(),
        )
    }

    @BeforeEach
    fun setUp() {
        clearMocks(analyticsEventHandler, deriveCurrencyAndOwnerKeysUseCase, currentTimeProvider)
        every { currentTimeProvider.nowMillis() } returnsMany listOf(START_MILLIS, START_MILLIS + DURATION_MILLIS)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a finished sync WHEN onSyncFinished THEN Sync Finished is sent with the attempt params`(
        model: SyncFinishedModel,
    ) = runTest {
        // Arrange
        val sender = createSender()
        stubPendingTokens(first = 3, second = 2)
        sender.onSyncStarted(userWalletId, accountList)
        stubPendingTokens(first = model.firstPendingAfter, second = model.secondPendingAfter)
        model.deviceSync.fold(sender::onDeviceSyncFailed, sender::onDeviceSynced)
        repeat(model.linkTaps) { sender.onLinkCardTapped() }

        // Act
        sender.onSyncFinished(userWalletId, accountList, model.result)

        // Assert
        val event = slot<AnalyticsEvent>()
        verify(exactly = 1) { analyticsEventHandler.send(capture(event)) }
        assertThat(event.captured.id).isEqualTo("[Onboarding / Existing Wallet] Sync Finished")
        assertThat(event.captured.params).isEqualTo(model.expectedParams)
    }

    @Test
    fun `GIVEN a cancelled sync WHEN onSyncFinished THEN nothing is sent`() = runTest {
        // Arrange
        val sender = createSender()
        stubPendingTokens(first = 3, second = 2)
        sender.onSyncStarted(userWalletId, accountList)

        // Act
        sender.onSyncFinished(userWalletId, accountList, AddressSyncResult.Cancelled)

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN a second attempt WHEN onSyncFinished THEN taps and Tangem Pay are counted from that attempt only`() =
        runTest {
            // Arrange
            every { currentTimeProvider.nowMillis() } returnsMany listOf(0L, 1L, START_MILLIS, START_MILLIS + 10)
            val sender = createSender()
            stubPendingTokens(first = 0, second = 0)
            sender.onSyncStarted(userWalletId, accountList)
            sender.onDeviceSynced(outcome(isCardTapped = true, isTangemPaySynced = false))
            sender.onSyncFinished(userWalletId, accountList, AddressSyncResult.Failed())
            clearMocks(analyticsEventHandler, answers = false)
            sender.onSyncStarted(userWalletId, accountList)

            // Act
            sender.onSyncFinished(userWalletId, accountList, AddressSyncResult.Synced)

            // Assert
            val expected = SyncFinished(
                result = SyncFinished.Result.Success,
                tapsCount = 0,
                durationMillis = 10,
                tokensCount = 0,
                failedAccountsCount = 0,
                isTangemPaySynced = null,
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

    @Test
    fun `GIVEN the lookup fails WHEN onSyncFinished THEN counts are zero`() = runTest {
        // Arrange
        val sender = createSender()
        coEvery { deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(userWalletId, any()) } returns
            Either.Left(IllegalStateException())
        sender.onSyncStarted(userWalletId, accountList)

        // Act
        sender.onSyncFinished(userWalletId, null, AddressSyncResult.Synced)

        // Assert
        val expected = SyncFinished(
            result = SyncFinished.Result.Success,
            tapsCount = 0,
            durationMillis = DURATION_MILLIS,
            tokensCount = 0,
            failedAccountsCount = 0,
            isTangemPaySynced = null,
        )
        verify(exactly = 1) { analyticsEventHandler.send(expected) }
    }

    private fun provideTestModels() = listOf(
        SyncFinishedModel(
            name = "all synced in one tap",
            deviceSync = Either.Right(outcome(isCardTapped = true, isTangemPaySynced = true)),
            result = AddressSyncResult.Synced,
            expectedParams = params(result = "Success", taps = 1, tokens = 5, failedAccounts = 0) +
                ("Tangem Pay Synced" to "true"),
        ),
        SyncFinishedModel(
            name = "Tangem Pay not required",
            deviceSync = Either.Right(outcome(isCardTapped = true, isTangemPaySynced = null)),
            linkTaps = 1,
            result = AddressSyncResult.Synced,
            expectedParams = params(result = "Success", taps = 2, tokens = 5, failedAccounts = 0),
        ),
        SyncFinishedModel(
            name = "tokens left without addresses",
            deviceSync = Either.Right(outcome(isCardTapped = true, isTangemPaySynced = null)),
            secondPendingAfter = 1,
            result = AddressSyncResult.Synced,
            expectedParams = params(result = "Partial", taps = 1, tokens = 4, failedAccounts = 1),
        ),
        SyncFinishedModel(
            name = "Tangem Pay not saved",
            deviceSync = Either.Right(outcome(isCardTapped = true, isTangemPaySynced = false)),
            result = AddressSyncResult.Synced,
            expectedParams = params(result = "Partial", taps = 1, tokens = 5, failedAccounts = 0) +
                ("Tangem Pay Synced" to "false"),
        ),
        SyncFinishedModel(
            name = "card error",
            deviceSync = Either.Left(TangemSdkError.WalletNotFound()),
            firstPendingAfter = 3,
            secondPendingAfter = 2,
            result = AddressSyncResult.Failed(errorCode = 50_222),
            expectedParams = params(result = "Failed", taps = 1, tokens = 0, failedAccounts = 2) +
                ("Error Code" to "50222"),
        ),
        SyncFinishedModel(
            name = "failure without a card tap",
            deviceSync = Either.Left(IllegalStateException()),
            firstPendingAfter = 3,
            secondPendingAfter = 2,
            result = AddressSyncResult.Failed(),
            expectedParams = params(result = "Failed", taps = 0, tokens = 0, failedAccounts = 2),
        ),
    )

    private fun params(result: String, taps: Int, tokens: Int, failedAccounts: Int) = mapOf(
        "Result" to result,
        "Taps Count" to "$taps",
        "Duration" to "$DURATION_MILLIS",
        "Tokens Count" to "$tokens",
        "Failed Accounts Count" to "$failedAccounts",
    )

    private fun stubPendingTokens(first: Int, second: Int) {
        coEvery {
            deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(userWalletId, firstAccountCurrencies)
        } returns Either.Right(firstAccountCurrencies.take(first))
        coEvery {
            deriveCurrencyAndOwnerKeysUseCase.findCurrenciesWithMissingKeys(userWalletId, secondAccountCurrencies)
        } returns Either.Right(secondAccountCurrencies.take(second))
    }

    private fun createSender() = AddressSyncAnalyticsSender(
        analyticsEventHandler = analyticsEventHandler,
        deriveCurrencyAndOwnerKeysUseCase = deriveCurrencyAndOwnerKeysUseCase,
        currentTimeProvider = currentTimeProvider,
    )

    private fun createAccount(currencies: List<CryptoCurrency>): Account.Personal = mockk {
        every { cryptoCurrencies } returns currencies
    }

    private fun outcome(isCardTapped: Boolean, isTangemPaySynced: Boolean?) = WalletSyncOutcome(
        derivation = DerivationOutcome.DERIVED,
        registration = null,
        isCardTapped = isCardTapped,
        isTangemPaySynced = isTangemPaySynced,
    )

    internal data class SyncFinishedModel(
        val name: String,
        val deviceSync: Either<Throwable, WalletSyncOutcome>,
        val result: AddressSyncResult,
        val expectedParams: Map<String, String>,
        val firstPendingAfter: Int = 0,
        val secondPendingAfter: Int = 0,
        val linkTaps: Int = 0,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val START_MILLIS = 1_000L
        const val DURATION_MILLIS = 15_300L
    }
}