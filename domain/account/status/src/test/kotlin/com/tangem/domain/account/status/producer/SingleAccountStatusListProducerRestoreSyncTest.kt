package com.tangem.domain.account.status.producer

import arrow.core.getOrElse
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.NetworkStatus
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.networks.multi.MultiNetworkStatusSupplier
import com.tangem.domain.networks.repository.NetworksRepository
import com.tangem.domain.polymarket.flow.PredictionAccountStatusSupplier
import com.tangem.domain.quotes.multi.MultiQuoteStatusSupplier
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.wallets.hot.RestoredWalletSyncStatus
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.getEmittedValues
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SingleAccountStatusListProducerRestoreSyncTest {

    private val userWallet = MockUserWalletFactory.create()
    private val walletId = userWallet.walletId
    private val ethereum = MockCryptoCurrencyFactory().ethereum

    private val syncingState = MutableStateFlow(false)
    private val restoredWalletSyncStatus: RestoredWalletSyncStatus = mockk {
        every { isSyncing(walletId) } returns syncingState
    }

    private val accountList: AccountList = (
        AccountList.empty(userWalletId = walletId, cryptoCurrencies = listOf(ethereum)) + Account.Payment(walletId)
        )
        .getOrElse { error("Unable to add the payment account: $it") }
        .plus(Account.Collectibles(walletId))
        .getOrElse { error("Unable to add the collectibles account: $it") }

    @BeforeEach
    fun setUp() {
        syncingState.value = false
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN restore sync state WHEN produced THEN pending statuses are loading only while syncing`(
        model: RestoreSyncModel,
    ) = runTest {
        // Arrange
        syncingState.value = model.isSyncing
        val producer = createProducer()

        // Act
        val actual = getEmittedValues(producer.produce()).last().toSnapshot()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN restore sync in progress WHEN sync finishes THEN real statuses are produced`() = runTest {
        // Arrange
        syncingState.value = true
        val emitted = getEmittedValues(createProducer().produce())
        val whileSyncing = emitted.last().toSnapshot()

        // Act
        syncingState.value = false
        runCurrent()

        // Assert
        assertThat(whileSyncing).isEqualTo(SYNCING_SNAPSHOT)
        assertThat(emitted.last().toSnapshot()).isEqualTo(SETTLED_SNAPSHOT)
    }

    private fun provideTestModels() = listOf(
        RestoreSyncModel(isSyncing = true, expected = SYNCING_SNAPSHOT),
        RestoreSyncModel(isSyncing = false, expected = SETTLED_SNAPSHOT),
    )

    private fun AccountStatusList.toSnapshot() = RestoreSyncSnapshot(
        currencyValues = flattenCurrencies().map(CryptoCurrencyStatus::value),
        paymentValue = accountStatuses.filterIsInstance<AccountStatus.Payment>().single().value,
        collectiblesValue = accountStatuses.filterIsInstance<AccountStatus.Collectibles>().single().value,
        totalFiatBalance = totalFiatBalance,
    )

    private fun createProducer(): DefaultSingleAccountStatusListProducer {
        return DefaultSingleAccountStatusListProducer(
            params = SingleAccountStatusListProducer.Params(walletId),
            flowProducerTools = mockk(),
            userWalletsListRepository = mockk<UserWalletsListRepository> {
                every { userWallets } returns MutableStateFlow(listOf(userWallet))
            },
            singleAccountListSupplier = mockk<SingleAccountListSupplier> {
                every { this@mockk.invoke(walletId) } returns flowOf(accountList)
            },
            singleJointAccountListSupplier = mockk<SingleJointAccountListSupplier> {
                every { this@mockk.invoke(userWalletId = walletId) } returns flowOf(emptyList())
            },
            jointAccountCompositionVerifier = mockk(),
            paymentAccountStatusSupplier = mockk<PaymentAccountStatusSupplier> {
                every { this@mockk.invoke(userWalletId = walletId) } returns flowOf(
                    AccountStatus.Payment(Account.Payment(walletId), PaymentAccountStatusValue.Error.NotSynced),
                )
            },
            moneyAccountStatusSupplier = mockk<MoneyAccountStatusSupplier> {
                every { this@mockk.invoke(userWalletId = walletId, currency = any()) } answers {
                    flowOf(AccountStatus.Money(Account.Money(walletId, secondArg()), MoneyAccountStatusValue.Empty))
                }
            },
            predictionAccountStatusSupplier = mockk<PredictionAccountStatusSupplier> {
                every { this@mockk.invoke(userWalletId = walletId) } returns
                    flowOf(PredictionAccountStatusValue.Error.Unavailable)
            },
            collectiblesAccountStatusSupplier = mockk<CollectiblesAccountStatusSupplier> {
                every { this@mockk.invoke(userWalletId = walletId) } returns
                    flowOf(CollectiblesAccountStatusValue.MissedDerivation)
            },
            collectiblesFeatureToggles = mockk<CollectiblesFeatureToggles> {
                every { isCollectiblesEnabled } returns true
            },
            networksRepository = mockk<NetworksRepository> {
                coEvery { hasCachedStatuses(walletId) } returns true
            },
            dispatchers = TestingCoroutineDispatcherProvider(),
            networkStatusSupplier = mockk<MultiNetworkStatusSupplier> {
                every { this@mockk.invoke(any()) } returns
                    flowOf(setOf(NetworkStatus(network = ethereum.network, value = NetworkStatus.MissedDerivation)))
            },
            quoteStatusSupplier = mockk<MultiQuoteStatusSupplier> {
                every { this@mockk.invoke(Unit) } returns flowOf(emptyMap())
            },
            balanceContributionProviders = emptySet(),
            restoredWalletSyncStatus = restoredWalletSyncStatus,
        )
    }

    data class RestoreSyncModel(val isSyncing: Boolean, val expected: RestoreSyncSnapshot)

    data class RestoreSyncSnapshot(
        val currencyValues: List<CryptoCurrencyStatus.Value>,
        val paymentValue: PaymentAccountStatusValue,
        val collectiblesValue: CollectiblesAccountStatusValue,
        val totalFiatBalance: TotalFiatBalance,
    )

    private companion object {
        val SYNCING_SNAPSHOT = RestoreSyncSnapshot(
            currencyValues = listOf(CryptoCurrencyStatus.Loading),
            paymentValue = PaymentAccountStatusValue.Loading,
            collectiblesValue = CollectiblesAccountStatusValue.Loading,
            totalFiatBalance = TotalFiatBalance.Loading,
        )

        val SETTLED_SNAPSHOT = RestoreSyncSnapshot(
            currencyValues = listOf(CryptoCurrencyStatus.MissedDerivation(priceChange = null, fiatRate = null)),
            paymentValue = PaymentAccountStatusValue.Error.NotSynced,
            collectiblesValue = CollectiblesAccountStatusValue.MissedDerivation,
            totalFiatBalance = TotalFiatBalance.Failed,
        )
    }
}