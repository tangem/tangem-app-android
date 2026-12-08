package com.tangem.tap.common.pushes

import arrow.core.Either
import com.tangem.domain.account.fetcher.SingleAccountListFetcher
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@OptIn(ExperimentalCoroutinesApi::class)
class TokenDetailsPushHandlerTest {

    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase = mockk()
    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    private val singleAccountListFetcher: SingleAccountListFetcher = mockk()
    private val appTxHistoryFetcher: AppTxHistoryFetcher = mockk(relaxUnitFun = true)

    private val handler = TokenDetailsPushHandler(
        appCoroutineScope = mockk<AppCoroutineScope>(),
        getUserWalletUseCase = getUserWalletUseCase,
        getSelectedWalletSyncUseCase = getSelectedWalletSyncUseCase,
        singleAccountListSupplier = singleAccountListSupplier,
        singleAccountListFetcher = singleAccountListFetcher,
        foregroundActivityProvider = mockk(),
        appTxHistoryFetcher = appTxHistoryFetcher,
    )

    private val userWalletId = UserWalletId("011")

    @BeforeEach
    fun setUp() {
        clearMocks(appTxHistoryFetcher)
        mockkObject(TangemLogger)
        coEvery { singleAccountListFetcher.invoke(any()) } returns Either.Right(Unit)
    }

    @Test
    fun `GIVEN token absent in portfolio WHEN handle push THEN refresh accounts`() = runTest {
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(multiCurrencyWallet())
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns accountList(currencies = emptyList())

        handler.refreshPortfolioIfTokenMissing(defaultData())

        coVerify { singleAccountListFetcher.invoke(SingleAccountListFetcher.Params(userWalletId)) }
    }

    @Test
    fun `GIVEN token present in portfolio WHEN handle push THEN do not refresh`() = runTest {
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(multiCurrencyWallet())
        coEvery {
            singleAccountListSupplier.getSyncOrNull(userWalletId)
        } returns accountList(currencies = listOf(mockCryptoCurrency()))

        handler.refreshPortfolioIfTokenMissing(defaultData())

        coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN no wallet id in payload WHEN handle push THEN refresh selected wallet`() = runTest {
        every { getSelectedWalletSyncUseCase.invoke() } returns Either.Right(multiCurrencyWallet())
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns accountList(currencies = emptyList())

        handler.refreshPortfolioIfTokenMissing(defaultData() - "user_wallet_id")

        coVerify { singleAccountListFetcher.invoke(SingleAccountListFetcher.Params(userWalletId)) }
    }

    @Test
    fun `GIVEN no wallet id and no selected wallet WHEN handle push THEN do not refresh`() = runTest {
        every { getSelectedWalletSyncUseCase.invoke() } returns Either.Left(GetUserWalletError.UserWalletNotFound)

        handler.refreshPortfolioIfTokenMissing(defaultData() - "user_wallet_id")

        coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN locked wallet WHEN handle push THEN do not refresh`() = runTest {
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(
            value = mockk { every { isLocked } returns true },
        )

        handler.refreshPortfolioIfTokenMissing(defaultData())

        coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN single currency wallet WHEN handle push THEN do not refresh`() = runTest {
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(
            value = mockk {
                every { isLocked } returns false
                every { isMultiCurrency } returns false
            },
        )

        handler.refreshPortfolioIfTokenMissing(defaultData())

        coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN wallet not found WHEN handle push THEN do not refresh`() = runTest {
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Left(
            value = GetUserWalletError.UserWalletNotFound,
        )

        handler.refreshPortfolioIfTokenMissing(defaultData())

        coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["vault_withdrawal_completed", "vault_withdrawal_returned"])
    fun `GIVEN vault withdrawal push with transaction id WHEN handle push THEN its operation is re-read`(type: String) =
        runTest {
            // Arrange
            val currency = mockCryptoCurrency()
            every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(multiCurrencyWallet())
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns accountList(listOf(currency))

            // Act
            handler.refreshVaultWithdrawal(vaultData(type = type))

            // Assert
            verify(exactly = 1) {
                appTxHistoryFetcher.invoke(
                    TxHistoryFetchTrigger.EarnVaultTransactionPush(
                        walletId = userWalletId,
                        currency = currency,
                        transactionId = TRANSACTION_ID,
                    ),
                )
            }
        }

    @Test
    fun `GIVEN swap push with transaction id WHEN handle push THEN no vault re-read`() = runTest {
        // Arrange
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(multiCurrencyWallet())
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns
            accountList(listOf(mockCryptoCurrency()))

        // Act
        handler.refreshVaultWithdrawal(vaultData(type = "swap_status_update"))

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN vault push without transaction id WHEN handle push THEN no vault re-read`() = runTest {
        // Arrange
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(multiCurrencyWallet())
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns
            accountList(listOf(mockCryptoCurrency()))

        // Act
        handler.refreshVaultWithdrawal(vaultData(type = "vault_withdrawal_returned") - "transaction_id")

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN vault push for currency not in portfolio WHEN handle push THEN no vault re-read`() = runTest {
        // Arrange
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(multiCurrencyWallet())
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns accountList(emptyList())

        // Act
        handler.refreshVaultWithdrawal(vaultData(type = "vault_withdrawal_returned"))

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN vault push for locked wallet WHEN handle push THEN no vault re-read`() = runTest {
        // Arrange
        every { getUserWalletUseCase.invoke(userWalletId) } returns Either.Right(multiCurrencyWallet(isLocked = true))

        // Act
        handler.refreshVaultWithdrawal(vaultData(type = "vault_withdrawal_returned"))

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN vault push without wallet id WHEN handle push THEN no vault re-read`() = runTest {
        // Arrange
        every { getSelectedWalletSyncUseCase.invoke() } returns Either.Right(multiCurrencyWallet())
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns
            accountList(listOf(mockCryptoCurrency()))

        // Act
        handler.refreshVaultWithdrawal(vaultData(type = "vault_withdrawal_returned") - "user_wallet_id")

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    private fun vaultData(type: String) = defaultData() + mapOf(
        "type" to type,
        "transaction_id" to TRANSACTION_ID,
    )

    private fun defaultData() = mapOf(
        "user_wallet_id" to "011",
        "network_id" to "123",
        "token_id" to "321",
        "derivation_path" to "777",
    )

    private fun multiCurrencyWallet(isLocked: Boolean = false): UserWallet = mockk {
        every { this@mockk.isLocked } returns isLocked
        every { isMultiCurrency } returns true
        every { walletId } returns userWalletId
    }

    private fun accountList(currencies: List<CryptoCurrency>): AccountList = AccountList.empty(
        userWalletId = userWalletId,
        cryptoCurrencies = currencies,
    )

    private fun mockCryptoCurrency() = mockk<CryptoCurrency> {
        every { network } returns mockk {
            every { rawId } returns "123"
            every { derivationPath } returns Network.DerivationPath.Card(value = "777")
        }
        every { id } returns CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(rawId = "321", derivationPath = "777"),
            suffix = CryptoCurrency.ID.Suffix.RawID("321"),
        )
    }

    private companion object {
        const val TRANSACTION_ID = "9b2e4c1a-5d3f-4a7b-8c6e-1f2d3a4b5c6d"
    }
}