package com.tangem.features.earn.vault.impl.unwrap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.common.ui.amountScreen.utils.getFiatString
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.BigDecimalFormatConstants
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.earn.vault.EarnVaultUnwrapDismissStore
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.yield.supply.YieldSupplyWrappedNativeFactory
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.api.EarnUnwrapNoticeComponent
import com.tangem.features.earn.vault.impl.product.vaultOfferId
import com.tangem.features.earn.vault.impl.session.VaultFees
import com.tangem.features.earn.vault.impl.session.VaultUnwrap
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.features.earn.vault.impl.unwrap.ui.state.VaultUnwrapNoticeUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class VaultUnwrapNoticeModelTest {

    private val vaultSupplier: VaultSupplier = mockk()
    private val vaultFetcher: VaultFetcher = mockk()
    private val fees: VaultFees = mockk()
    private val dismissStore: EarnVaultUnwrapDismissStore = mockk(relaxed = true)
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()
    private val wrappedNativeFactory: YieldSupplyWrappedNativeFactory = mockk()
    private val toggles: EarnFeatureToggles = mockk()
    private val router: Router = mockk(relaxed = true)

    private val userWallet = MockUserWalletFactory.create()
    private val coin: CryptoCurrency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)
    private val owed = BigDecimal("0.005")
    private val owedState = marketState(owed = owed)
    private val snapshots = MutableStateFlow(snapshotOf(owedState))
    private val dismissed = MutableStateFlow<BigDecimal?>(null)

    @BeforeEach
    fun setUp() {
        clearMocks(
            vaultSupplier,
            vaultFetcher,
            fees,
            dismissStore,
            getUserWalletUseCase,
            getSelectedAppCurrencyUseCase,
            getBalanceHidingSettingsUseCase,
            wrappedNativeFactory,
            toggles,
            router,
        )
        snapshots.value = snapshotOf(owedState)
        dismissed.value = null
        every { toggles.isGauntletVaultEnabled } returns true
        every { vaultSupplier(userWallet.walletId) } returns snapshots
        coEvery { vaultFetcher(any()) } returns Either.Right(Unit)
        coEvery { fees.cheapestUnwrapFee(userWallet, coin, any()) } returns BigDecimal("0.001")
        every { dismissStore.dismissedOwed(any(), any()) } returns dismissed
        every { getUserWalletUseCase(userWallet.walletId) } returns Either.Right(userWallet)
        every { getSelectedAppCurrencyUseCase.invokeOrDefault() } returns flowOf(AppCurrency.Default)
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(false)
        every { wrappedNativeFactory.create(any()) } returns null
    }

    @Test
    fun `GIVEN toggle off WHEN model created THEN hidden and vaults not read`() = runTest {
        // Arrange
        every { toggles.isGauntletVaultEnabled } returns false

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value).isEqualTo(VaultUnwrapNoticeUM.Hidden)
        verify(exactly = 0) { vaultSupplier(any<UserWalletId>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN wrapped coin owed above the cheapest fee WHEN model created THEN notice shown`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(VaultUnwrapNoticeUM.Shown::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN wrapped coin owed below the cheapest fee WHEN model created THEN hidden`() = runTest {
        // Arrange
        coEvery { fees.cheapestUnwrapFee(userWallet, coin, any()) } returns BigDecimal("0.01")

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value).isEqualTo(VaultUnwrapNoticeUM.Hidden)
        model.onDestroy()
    }

    @Test
    fun `GIVEN token page WHEN model created THEN hidden`() = runTest {
        // Act
        val model = createModel(currency = MockCryptoCurrencyFactory().createToken(Blockchain.Ethereum))

        // Assert
        assertThat(model.uiState.value).isEqualTo(VaultUnwrapNoticeUM.Hidden)
        model.onDestroy()
    }

    @Test
    fun `GIVEN notice shown WHEN close clicked THEN owed amount dismissed`() = runTest {
        // Arrange
        val model = createModel()
        val shown = model.uiState.value as VaultUnwrapNoticeUM.Shown

        // Act
        shown.onCloseClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { dismissStore.dismiss(userWallet.walletId, DISMISS_KEY, owed) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN dismissed at the owed amount WHEN model created THEN hidden`() = runTest {
        // Arrange
        dismissed.value = owed

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value).isEqualTo(VaultUnwrapNoticeUM.Hidden)
        model.onDestroy()
    }

    @Test
    fun `GIVEN dismissal and nothing owed any more WHEN model created THEN dismissal forgotten`() = runTest {
        // Arrange
        snapshots.value = snapshotOf(marketState(owed = BigDecimal.ZERO))
        dismissed.value = owed

        // Act
        val model = createModel()

        // Assert
        coVerify(exactly = 1) { dismissStore.forget(userWallet.walletId, DISMISS_KEY) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN part unwrapped elsewhere after dismissal WHEN model created THEN the lower amount is remembered`() =
        runTest {
            // Arrange
            snapshots.value = snapshotOf(marketState(owed = BigDecimal("0.002")))
            dismissed.value = owed

            // Act
            val model = createModel()

            // Assert
            coVerify(exactly = 1) { dismissStore.dismiss(userWallet.walletId, DISMISS_KEY, BigDecimal("0.002")) }
            assertThat(model.uiState.value).isEqualTo(VaultUnwrapNoticeUM.Hidden)
            model.onDestroy()
        }

    @Test
    fun `GIVEN more owed than dismissed WHEN model created THEN shown and dismissal forgotten`() = runTest {
        // Arrange
        dismissed.value = BigDecimal("0.003")

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(VaultUnwrapNoticeUM.Shown::class.java)
        coVerify(exactly = 1) { dismissStore.forget(userWallet.walletId, DISMISS_KEY) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN pending transaction settles WHEN snapshot updates THEN positions refreshed once`() = runTest {
        // Arrange
        snapshots.value = snapshotOf(owedState.copy(hasPendingTx = true))
        val model = createModel()

        // Act
        snapshots.value = snapshotOf(owedState)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { vaultFetcher(VaultFetcher.Params(userWallet.walletId, coin)) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN notice shown WHEN quote and APY change THEN fee not requested again and fiat updated`() = runTest {
        // Arrange
        val model = createModel()
        val before = model.uiState.value as VaultUnwrapNoticeUM.Shown
        val market = owedState.market.copy(currentApy = BigDecimal("0.09"))

        // Act
        snapshots.value = snapshotOf(owedState.copy(fiatRate = BigDecimal("3000"), market = market))
        advanceUntilIdle()

        // Assert
        val after = model.uiState.value as VaultUnwrapNoticeUM.Shown
        assertThat(after.description).isNotEqualTo(before.description)
        coVerify(exactly = 1) { fees.cheapestUnwrapFee(userWallet, coin, any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN notice shown WHEN unwrap clicked THEN Earn opens the unwrap flow of the market`() = runTest {
        // Arrange
        val model = createModel()
        val shown = model.uiState.value as VaultUnwrapNoticeUM.Shown

        // Act
        shown.onUnwrapClick()

        // Assert
        verify(exactly = 1) {
            router.push(
                EarnFeatureEntry(
                    userWalletId = userWallet.walletId,
                    cryptoCurrency = coin,
                    source = EarnFeatureEntry.Source.TokenPage,
                    start = EarnFeatureEntry.Start.Flow(
                        productId = vaultOfferId(owedState.market.id.vaultId),
                        actionId = VaultUnwrap.id,
                    ),
                ),
                any(),
            )
        }
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ShownTexts {

        private val amount = owed.format { crypto("WETH", coin.decimals, ignoreSymbolPosition = true) }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet type WHEN notice shown THEN WETH title and description for the signing flow`(
            model: WalletTextModel,
        ) = runTest {
            // Arrange
            every { getUserWalletUseCase(userWallet.walletId) } returns Either.Right(model.wallet)
            coEvery { fees.cheapestUnwrapFee(model.wallet, coin, any()) } returns BigDecimal("0.001")

            // Act
            val notice = createModel()

            // Assert
            val shown = notice.uiState.value as VaultUnwrapNoticeUM.Shown
            assertThat(shown.title)
                .isEqualTo(resourceReference(R.string.earn_vault_unwrap_notice_title, wrappedList("WETH")))
            assertThat(shown.description).isEqualTo(
                resourceReference(
                    model.descriptionId,
                    wrappedList(amount, getFiatString(owed, owedState.fiatRate, AppCurrency.Default), "ETH"),
                ),
            )
            notice.onDestroy()
        }

        @Test
        fun `GIVEN no fiat rate WHEN notice shown THEN description has empty fiat sign`() = runTest {
            // Arrange
            snapshots.value = snapshotOf(owedState.copy(fiatRate = null))

            // Act
            val notice = createModel()

            // Assert
            val shown = notice.uiState.value as VaultUnwrapNoticeUM.Shown
            assertThat(shown.description).isEqualTo(
                resourceReference(
                    R.string.earn_vault_unwrap_notice_text_card_tap,
                    wrappedList(amount, BigDecimalFormatConstants.EMPTY_BALANCE_SIGN, "ETH"),
                ),
            )
            notice.onDestroy()
        }

        private fun provideTestModels() = listOf(
            WalletTextModel(wallet = userWallet, descriptionId = R.string.earn_vault_unwrap_notice_text_card_tap),
            WalletTextModel(
                wallet = mockk<UserWallet.Hot>(relaxed = true),
                descriptionId = R.string.earn_vault_unwrap_notice_text_one_step,
            ),
        )
    }

    data class WalletTextModel(val wallet: UserWallet, val descriptionId: Int)

    private fun TestScope.createModel(currency: CryptoCurrency = coin): VaultUnwrapNoticeModel {
        val model = VaultUnwrapNoticeModel(
            dispatchers = createTestingCoroutineDispatcherProvider(),
            paramsContainer = MutableParamsContainer(EarnUnwrapNoticeComponent.Params(userWallet.walletId, currency)),
            vaultSupplier = vaultSupplier,
            vaultFetcher = vaultFetcher,
            fees = fees,
            dismissStore = dismissStore,
            getUserWalletUseCase = getUserWalletUseCase,
            getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
            wrappedNativeFactory = wrappedNativeFactory,
            toggles = toggles,
            router = router,
        )
        advanceUntilIdle()
        return model
    }

    private fun marketState(owed: BigDecimal): VaultMarketState = VaultTestFactory.createMarketState(
        currency = coin,
        market = VaultBatchTestFactory.createMarket(),
        position = VaultPositionState.Loaded(VaultTestFactory.createPosition(wrappedOwed = owed)),
    )

    private fun snapshotOf(state: VaultMarketState) = VaultSnapshot(
        markets = mapOf(VaultMarketKey(currencyId = state.currency.id, vaultId = state.market.id.vaultId) to state),
        source = StatusSource.ACTUAL,
    )

    private companion object {
        const val DISMISS_KEY = "ethereum:0xaddress:${VaultBatchTestFactory.WETH}"
    }
}