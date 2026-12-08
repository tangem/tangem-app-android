package com.tangem.features.commonfeatures.impl.portfolioselector.fetcher

import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.producer.SingleAccountStatusListProducer
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultPortfolioFetcherTest {

    private val multiCurrency = MockUserWalletFactory.create().copy(walletId = WALLET_A, isMultiCurrency = true)
    private val singleCurrency = MockUserWalletFactory.create().copy(walletId = WALLET_B, isMultiCurrency = false)
    private val otherMultiCurrency = MockUserWalletFactory.create().copy(walletId = WALLET_C, isMultiCurrency = true)

    private val getWalletsUseCase: GetWalletsUseCase = mockk {
        every { this@mockk() } returns flowOf(listOf(multiCurrency, singleCurrency, otherMultiCurrency))
    }
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk {
        every { invokeOrDefault() } returns flowOf(AppCurrency.Default)
    }
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk {
        every { isBalanceHidden() } returns flowOf(false)
    }
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk {
        every { this@mockk(any<SingleAccountStatusListProducer.Params>()) } returns
            flowOf(mockk<AccountStatusList>(relaxed = true))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a mode WHEN data collected THEN only its wallets are listed`(model: ModeModel) = runTest {
        // Arrange
        val fetcher = createFetcher(mode = model.mode, scope = backgroundScope)

        // Act
        val actual = fetcher.data.first().balances.keys

        // Assert
        assertThat(actual).containsExactlyElementsIn(model.expectedWalletIds)
    }

    @Test
    fun `GIVEN no wallets listed WHEN the mode is updated THEN the new mode's wallets are listed`() = runTest {
        // Arrange
        val fetcher = createFetcher(
            mode = PortfolioFetcher.Mode.Wallets(walletIds = emptySet()),
            scope = backgroundScope,
        )
        val before = fetcher.data.first().balances.keys

        // Act
        fetcher.updateMode(PortfolioFetcher.Mode.Wallets(walletIds = setOf(WALLET_A, WALLET_C)))
        val after = fetcher.data.first().balances.keys

        // Assert
        assertThat(before).isEmpty()
        assertThat(after).containsExactly(WALLET_A, WALLET_C)
    }

    private fun createFetcher(mode: PortfolioFetcher.Mode, scope: CoroutineScope) = DefaultPortfolioFetcher(
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
        singleAccountStatusListSupplier = singleAccountStatusListSupplier,
        getWallets = getWalletsUseCase,
        dispatchers = TestingCoroutineDispatcherProvider(),
        mode = mode,
        scope = scope,
    )

    private fun provideTestModels() = listOf(
        ModeModel(
            mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = false),
            expectedWalletIds = setOf(WALLET_A, WALLET_B, WALLET_C),
        ),
        ModeModel(
            mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true),
            expectedWalletIds = setOf(WALLET_A, WALLET_C),
        ),
        ModeModel(mode = PortfolioFetcher.Mode.Wallet(WALLET_B), expectedWalletIds = setOf(WALLET_B)),
        ModeModel(
            mode = PortfolioFetcher.Mode.Wallets(walletIds = setOf(WALLET_A, WALLET_B)),
            expectedWalletIds = setOf(WALLET_A, WALLET_B),
        ),
        ModeModel(
            mode = PortfolioFetcher.Mode.Wallets(walletIds = setOf(WALLET_C, UserWalletId("ff"))),
            expectedWalletIds = setOf(WALLET_C),
        ),
        ModeModel(mode = PortfolioFetcher.Mode.Wallets(walletIds = emptySet()), expectedWalletIds = emptySet()),
    )

    data class ModeModel(val mode: PortfolioFetcher.Mode, val expectedWalletIds: Set<UserWalletId>)

    private companion object {
        val WALLET_A = UserWalletId("aa")
        val WALLET_B = UserWalletId("bb")
        val WALLET_C = UserWalletId("cc")
    }
}