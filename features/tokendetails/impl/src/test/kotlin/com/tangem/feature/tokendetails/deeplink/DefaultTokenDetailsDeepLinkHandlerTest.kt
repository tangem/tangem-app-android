package com.tangem.feature.tokendetails.deeplink

import android.net.Uri
import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.account.fetcher.SingleAccountListFetcher
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.status.utils.CryptoCurrencyBalanceFetcher
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.tokens.model.details.NavigationAction
import com.tangem.domain.tokens.wallet.WalletBalanceFetcher
import com.tangem.domain.wallets.usecase.ResolveAndSelectUserWalletUseCase
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TRANSACTION_ID_KEY
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler.Companion.TYPE_KEY
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.deeplink.WalletDeepLinkActionTrigger
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.logging.TangemLogger
import io.mockk.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultTokenDetailsDeepLinkHandlerTest {

    private val router: Router = mockk()
    private val resolveAndSelectUserWalletUseCase: ResolveAndSelectUserWalletUseCase = mockk()
    private val cryptoCurrencyBalanceFetcher: CryptoCurrencyBalanceFetcher = mockk()
    private val tokenDetailsDeepLinkActionTrigger: TokenDetailsDeepLinkActionTrigger = mockk()
    private val walletDeepLinkActionTrigger: WalletDeepLinkActionTrigger = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk()
    private val walletBalanceFetcher: WalletBalanceFetcher = mockk()
    private val jointAccountCompromisedAlert: JointAccountCompromisedAlert = mockk {
        coEvery { showIfCompromised(userWalletId = any(), accountId = any()) } returns false
    }
    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    private val singleAccountListFetcher: SingleAccountListFetcher = mockk()
    private val appTxHistoryFetcher: AppTxHistoryFetcher = mockk()
    private var stack: List<Route> = emptyList()

    @BeforeEach
    fun setUp() {
        MockKAnnotations.init(this)
        mockkObject(TangemLogger)
        every { analyticsEventHandler.send(any()) } just Runs
        every { walletDeepLinkActionTrigger.selectWallet(any()) } just Runs
        stack = listOf(WalletFeatureEntry)
        every { router.navigate(any(), any()) } answers {
            stack = firstArg<(List<Route>) -> List<Route>>().invoke(stack)
            secondArg<(Boolean) -> Unit>().invoke(true)
        }
        every { router.popTo(route = any(), onComplete = any()) } just Runs
        coEvery { singleAccountListFetcher.invoke(any()) } returns Either.Right(Unit)
        clearMocks(appTxHistoryFetcher, tokenDetailsDeepLinkActionTrigger)
        every { appTxHistoryFetcher.invoke(any()) } just Runs
    }

    @Test
    fun `GIVEN wallet not resolved WHEN handle deeplink THEN nothing happens`() = runTest {
        val queryParams = mapOf("user_wallet_id" to "011")
        coEvery { resolveAndSelectUserWalletUseCase(UserWalletId("011")) } returns null

        createHandler(scope = this, queryParams)
        advanceUntilIdle()

        verify(exactly = 0) { router.popTo(route = any(), onComplete = any()) }
        verify(exactly = 0) { router.navigate(any(), any()) }
    }

    @Test
    fun `GIVEN non-hex wallet id WHEN handle deeplink THEN pop to Wallet without resolving wallet`() = runTest {
        // Arrange
        val queryParams = mapOf("user_wallet_id" to "not-a-hex-id")

        // Act
        createHandler(scope = this, queryParams)
        advanceUntilIdle()

        // Assert
        verify { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
        coVerify(exactly = 0) { resolveAndSelectUserWalletUseCase(any()) }
    }

    @Test
    fun `GIVEN no crypto by wallet WHEN handle deeplink THEN get error`() = runTest {
        val queryParams = mapOf(
            "user_wallet_id" to "011",
            "network_id" to "123",
            "token_id" to "321",
        )
        val userWalletId = UserWalletId("011")
        mockSingleCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns null
        val expectedErrorText = """
                        Could not get crypto currency for
                        |- network_id: 123
                        |- token_id: 321
                    """.trimIndent()
        every { TangemLogger.e(messageString = expectedErrorText) } just Runs
        createHandler(scope = this, queryParams)
        advanceUntilIdle()
        verify { TangemLogger.e(messageString = expectedErrorText) }
    }

    @Test
    fun `GIVEN multicurrency wallet WHEN handle deeplink THEN push new route`() = runTest {
        val queryParams = mapOf(
            "user_wallet_id" to "011",
            "network_id" to "123",
            "token_id" to "321",
            "derivation_path" to "777"
        )
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockk<CryptoCurrency> {
            every { network } returns mockk {
                every { rawId } returns "123"
                every { derivationPath } returns Network.DerivationPath.Card(value = "777")
            }
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                    rawId = "321",
                    derivationPath = "777"
                ),
                suffix = CryptoCurrency.ID.Suffix.RawID("321")
            )
        }
        val expectedRoute = TokenDetailsFeatureEntry(
            userWalletId = userWalletId,
            currency = expectedCryptoCurrency,
        )
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )

        createHandler(scope = this, queryParams)
        advanceUntilIdle()
        assertThat(stack.last()).isEqualTo(expectedRoute)
    }

    @Test
    fun `GIVEN single currency wallet WHEN handle deeplink THEN push new route`() = runTest {
        val queryParams = mapOf(
            "user_wallet_id" to "011",
            "network_id" to "123",
            "token_id" to "321",
            "derivation_path" to "777"
        )
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockk<CryptoCurrency> {
            every { network } returns mockk {
                every { rawId } returns "123"
                every { derivationPath } returns Network.DerivationPath.Card(value = "777")
            }
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                    rawId = "321",
                    derivationPath = "777"
                ),
                suffix = CryptoCurrency.ID.Suffix.RawID("321")
            )
        }
        mockSingleCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        every { walletDeepLinkActionTrigger.selectWallet(userWalletId) } just Runs

        createHandler(scope = this, queryParams)
        advanceUntilIdle()
        verify {
            walletDeepLinkActionTrigger.selectWallet(userWalletId)
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["swap_status_update", "onramp_status_update", "vault_withdrawal_returned"])
    fun `GIVEN type WHEN handle deeplink THEN token details deeplink triggered`(type: String) = runTest {
        val queryParams = mapOf(
            "user_wallet_id" to "011",
            "network_id" to "123",
            "token_id" to "321",
            "derivation_path" to "777",
            "transaction_id" to "000",
            "type" to type,
        )
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockk<CryptoCurrency> {
            every { network } returns mockk {
                every { rawId } returns "123"
                every { derivationPath } returns Network.DerivationPath.Card(value = "777")
            }
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                    rawId = "321",
                    derivationPath = "777"
                ),
                suffix = CryptoCurrency.ID.Suffix.RawID("321")
            )
        }
        mockSingleCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        every { walletDeepLinkActionTrigger.selectWallet(userWalletId) } just Runs
        coEvery { tokenDetailsDeepLinkActionTrigger.trigger("000") } just Runs

        createHandler(scope = this, queryParams)
        advanceUntilIdle()
        coVerify {
            tokenDetailsDeepLinkActionTrigger.trigger("000")
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["joint_tx", "joint_tx_sent"])
    fun `GIVEN joint operation push WHEN handle deeplink THEN pushed route opens the operation`(type: String) =
        runTest {
            // Arrange
            val queryParams = defaultQueryParams() + (TRANSACTION_ID_KEY to "000") + (TYPE_KEY to type)
            val userWalletId = UserWalletId("011")
            val expectedCryptoCurrency = mockCryptoCurrency()
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(expectedCryptoCurrency),
            )
            val expectedRoute = TokenDetailsFeatureEntry(
                userWalletId = userWalletId,
                currency = expectedCryptoCurrency,
                navigationAction = NavigationAction.JointOperation(operationId = "000"),
            )

            // Act
            createHandler(scope = this, queryParams)
            advanceUntilIdle()

            // Assert
            assertThat(stack.last()).isEqualTo(expectedRoute)
            coVerify(exactly = 0) { tokenDetailsDeepLinkActionTrigger.trigger(any()) }
        }

    @Test
    fun `GIVEN completed vault withdrawal push WHEN handle deeplink THEN its result opens over token details`() =
        runTest {
            // Arrange
            val queryParams = defaultQueryParams() +
                (TRANSACTION_ID_KEY to "tx-1") +
                (TYPE_KEY to "vault_withdrawal_completed")
            val userWalletId = UserWalletId("011")
            val expectedCryptoCurrency = mockCryptoCurrency()
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(expectedCryptoCurrency),
            )
            val expectedResult = EarnFeatureEntry(
                userWalletId = userWalletId,
                cryptoCurrency = expectedCryptoCurrency,
                source = EarnFeatureEntry.Source.Deeplink,
                start = EarnFeatureEntry.Start.FinishedTx(transactionId = "tx-1"),
            )

            // Act
            createHandler(scope = this, queryParams)
            advanceUntilIdle()

            // Assert
            assertThat(stack).containsExactly(
                WalletFeatureEntry,
                TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = expectedCryptoCurrency),
                expectedResult,
            ).inOrder()
            verify(exactly = 1) { walletDeepLinkActionTrigger.selectWallet(userWalletId) }
        }

    @Test
    fun `GIVEN completed vault withdrawal push without its id WHEN handle deeplink THEN only token details open`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("011")
            val expectedCryptoCurrency = mockCryptoCurrency()
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(expectedCryptoCurrency),
            )

            // Act
            createHandler(scope = this, defaultQueryParams() + (TYPE_KEY to "vault_withdrawal_completed"))
            advanceUntilIdle()

            // Assert
            assertThat(stack).containsExactly(
                WalletFeatureEntry,
                TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = expectedCryptoCurrency),
            ).inOrder()
        }

    @Test
    fun `GIVEN token details on top WHEN handle deeplink THEN the details are replaced instead of pushed`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockCryptoCurrency()
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        val openDetails = TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = expectedCryptoCurrency)
        stack = listOf(WalletFeatureEntry, openDetails)
        val expectedRoute = TokenDetailsFeatureEntry(
            userWalletId = userWalletId,
            currency = expectedCryptoCurrency,
            navigationAction = NavigationAction.JointOperation(operationId = "000"),
        )

        // Act
        createHandler(scope = this, defaultQueryParams() + ("type" to "joint_tx") + ("transaction_id" to "000"))
        advanceUntilIdle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, expectedRoute).inOrder()
    }

    @Test
    fun `GIVEN the same details deeper in the stack WHEN handle deeplink THEN the stack pops back to them`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockCryptoCurrency()
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        val expectedRoute = TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = expectedCryptoCurrency)
        val otherDetails: TokenDetailsFeatureEntry = mockk()
        stack = listOf(WalletFeatureEntry, expectedRoute, otherDetails)

        // Act
        createHandler(scope = this, defaultQueryParams())
        advanceUntilIdle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, expectedRoute).inOrder()
    }

    @ParameterizedTest
    @ValueSource(strings = ["joint_tx", "joint_tx_sent"])
    fun `GIVEN joint operation push without its id WHEN handle deeplink THEN pushed route carries no navigation action`(
        type: String,
    ) = runTest {
        // Arrange
        val extraParams = mapOf(TYPE_KEY to type)
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockCryptoCurrency()
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        val expectedRoute = TokenDetailsFeatureEntry(
            userWalletId = userWalletId,
            currency = expectedCryptoCurrency,
            navigationAction = null,
        )

        // Act
        createHandler(scope = this, defaultQueryParams() + extraParams)
        advanceUntilIdle()

        // Assert
        assertThat(stack.last()).isEqualTo(expectedRoute)
    }

    @Test
    fun `GIVEN transaction id of a non joint push WHEN handle deeplink THEN pushed route carries no navigation action`() =
        runTest {
            // Arrange
            val queryParams = defaultQueryParams() + (TYPE_KEY to "income_transaction") + (TRANSACTION_ID_KEY to "000")
            val userWalletId = UserWalletId("011")
            val expectedCryptoCurrency = mockCryptoCurrency()
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(expectedCryptoCurrency),
            )

            // Act
            createHandler(scope = this, queryParams)
            advanceUntilIdle()

            // Assert
            assertThat((stack.last() as TokenDetailsFeatureEntry).navigationAction).isNull()
        }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "income_transaction",
            "promo",
            "unknown",
            "joint_tx_sent",
            "support_message",
            "vault_withdrawal_completed",
        ],
    )
    fun `GIVEN type WHEN handle deeplink THEN token details deeplink not triggered`(type: String) = runTest {
        val queryParams = mapOf(
            "user_wallet_id" to "011",
            "network_id" to "123",
            "token_id" to "321",
            "derivation_path" to "777",
            "transaction_id" to "000",
            "type" to type,
        )
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockk<CryptoCurrency> {
            every { network } returns mockk {
                every { rawId } returns "123"
                every { derivationPath } returns Network.DerivationPath.Card(value = "777")
            }
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                    rawId = "321",
                    derivationPath = "777"
                ),
                suffix = CryptoCurrency.ID.Suffix.RawID("321")
            )
        }
        mockSingleCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        every { walletDeepLinkActionTrigger.selectWallet(userWalletId) } just Runs
        coEvery { tokenDetailsDeepLinkActionTrigger.trigger("000") } just Runs

        createHandler(scope = this, queryParams)
        advanceUntilIdle()
        coVerify(exactly = 0) {
            tokenDetailsDeepLinkActionTrigger.trigger("000")
        }
    }

    @Test
    fun `GIVEN multicurrency wallet AND isFromOnNewIntent WHEN handle deeplink THEN fetch currency`() = runTest {
        val queryParams = mapOf(
            "user_wallet_id" to "011",
            "network_id" to "123",
            "token_id" to "321",
            "derivation_path" to "777"
        )
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockk<CryptoCurrency> {
            every { network } returns mockk {
                every { rawId } returns "123"
                every { derivationPath } returns Network.DerivationPath.Card(value = "777")
            }
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                    rawId = "321",
                    derivationPath = "777"
                ),
                suffix = CryptoCurrency.ID.Suffix.RawID("321")
            )
        }
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        every {
            cryptoCurrencyBalanceFetcher.invoke(userWalletId = userWalletId, currency = expectedCryptoCurrency)
        } just Runs

        createHandler(scope = this, queryParams, isFromOnNewIntent = true)
        advanceUntilIdle()
        verify { cryptoCurrencyBalanceFetcher.invoke(userWalletId = userWalletId, currency = expectedCryptoCurrency) }
    }

    @Test
    fun `GIVEN single currency wallet AND isFromOnNewIntent WHEN handle deeplink THEN fetch currency`() = runTest {
        val queryParams = mapOf(
            "user_wallet_id" to "011",
            "network_id" to "123",
            "token_id" to "321",
            "derivation_path" to "777"
        )
        val userWalletId = UserWalletId("011")
        val expectedCryptoCurrency = mockk<CryptoCurrency> {
            every { network } returns mockk {
                every { rawId } returns "123"
                every { derivationPath } returns Network.DerivationPath.Card(value = "777")
            }
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                    rawId = "321",
                    derivationPath = "777"
                ),
                suffix = CryptoCurrency.ID.Suffix.RawID("321")
            )
        }
        mockSingleCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(expectedCryptoCurrency),
        )
        coEvery {
            walletBalanceFetcher.invoke(
                WalletBalanceFetcher.Params(
                    userWalletId = userWalletId,
                )
            )
        } returns mockk()
        every { walletDeepLinkActionTrigger.selectWallet(userWalletId) } just Runs

        createHandler(scope = this, queryParams, isFromOnNewIntent = true)
        advanceUntilIdle()
        coEvery {
            walletBalanceFetcher.invoke(
                WalletBalanceFetcher.Params(
                    userWalletId = userWalletId,
                )
            )
        }
    }

    @Test
    fun `GIVEN multicurrency wallet AND isFromOnNewIntent WHEN handle deeplink THEN refresh wallet accounts`() =
        runTest {
            val userWalletId = UserWalletId("011")
            val cryptoCurrency = mockCryptoCurrency()
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(cryptoCurrency),
            )
            every {
                cryptoCurrencyBalanceFetcher.invoke(userWalletId = userWalletId, currency = cryptoCurrency)
            } just Runs

            createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = true)
            advanceUntilIdle()

            coVerify { singleAccountListFetcher.invoke(SingleAccountListFetcher.Params(userWalletId)) }
        }

    @Test
    fun `GIVEN multicurrency wallet AND NOT isFromOnNewIntent WHEN handle deeplink THEN do not refresh accounts`() =
        runTest {
            val userWalletId = UserWalletId("011")
            val cryptoCurrency = mockCryptoCurrency()
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(cryptoCurrency),
            )

            createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = false)
            advanceUntilIdle()

            coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
        }

    @Test
    fun `GIVEN single currency wallet AND isFromOnNewIntent WHEN handle deeplink THEN do not refresh accounts`() =
        runTest {
            val userWalletId = UserWalletId("011")
            val cryptoCurrency = mockCryptoCurrency()
            mockSingleCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(cryptoCurrency),
            )
            every { walletDeepLinkActionTrigger.selectWallet(userWalletId) } just Runs
            coEvery {
                walletBalanceFetcher.invoke(WalletBalanceFetcher.Params(userWalletId = userWalletId))
            } returns mockk()

            createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = true)
            advanceUntilIdle()

            coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
        }

    @Test
    fun `GIVEN crypto not found WHEN handle deeplink THEN redirect to main`() = runTest {
        val userWalletId = UserWalletId("011")
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns null
        every { singleAccountListSupplier.invoke(userWalletId) } returns MutableStateFlow(
            AccountList.empty(userWalletId = userWalletId, cryptoCurrencies = emptyList()),
        )

        createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = true)
        advanceUntilIdle()

        verify { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
    }

    @Test
    fun `GIVEN refresh failed AND token in cache WHEN handle deeplink THEN push new route`() = runTest {
        val userWalletId = UserWalletId("011")
        val cryptoCurrency = mockCryptoCurrency()
        mockMultiCurrencyWallet(userWalletId)
        coEvery {
            singleAccountListFetcher.invoke(SingleAccountListFetcher.Params(userWalletId))
        } returns Either.Left(IllegalStateException("service unavailable"))
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(cryptoCurrency),
        )
        every {
            cryptoCurrencyBalanceFetcher.invoke(userWalletId = userWalletId, currency = cryptoCurrency)
        } just Runs
        val expectedRoute = TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = cryptoCurrency)

        createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = true)
        advanceUntilIdle()

        assertThat(stack.last()).isEqualTo(expectedRoute)
    }

    @Test
    fun `GIVEN token appears only after refresh WHEN handle deeplink THEN push new route`() = runTest {
        val userWalletId = UserWalletId("011")
        val cryptoCurrency = mockCryptoCurrency()
        mockMultiCurrencyWallet(userWalletId)

        val staleList = AccountList.empty(userWalletId = userWalletId, cryptoCurrencies = emptyList())
        val freshList = AccountList.empty(userWalletId = userWalletId, cryptoCurrencies = listOf(cryptoCurrency))
        val accountListFlow = MutableStateFlow(staleList)

        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns staleList
        every { singleAccountListSupplier.invoke(userWalletId) } returns accountListFlow
        coEvery { singleAccountListFetcher.invoke(SingleAccountListFetcher.Params(userWalletId)) } answers {
            accountListFlow.value = freshList
            Either.Right(Unit)
        }
        every {
            cryptoCurrencyBalanceFetcher.invoke(userWalletId = userWalletId, currency = cryptoCurrency)
        } just Runs
        val expectedRoute = TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = cryptoCurrency)

        createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = true)
        advanceUntilIdle()

        assertThat(stack.last()).isEqualTo(expectedRoute)
        verify(exactly = 0) { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
    }

    @Test
    fun `GIVEN cold start AND token missing WHEN handle deeplink THEN redirect to main without awaiting`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = emptyList(),
        )

        // Act
        createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = false)
        advanceUntilIdle()

        // Assert
        verify { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
        coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
        verify(exactly = 0) { singleAccountListSupplier.invoke(any<UserWalletId>()) }
    }

    @Test
    fun `GIVEN refresh failed AND token missing WHEN handle deeplink THEN redirect to main without awaiting`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("011")
            mockMultiCurrencyWallet(userWalletId)
            coEvery {
                singleAccountListFetcher.invoke(SingleAccountListFetcher.Params(userWalletId))
            } returns Either.Left(IllegalStateException("service unavailable"))
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = emptyList(),
            )

            // Act
            createHandler(scope = this, defaultQueryParams(), isFromOnNewIntent = true)
            advanceUntilIdle()

            // Assert
            verify { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
            verify(exactly = 0) { singleAccountListSupplier.invoke(any<UserWalletId>()) }
        }

    @Test
    fun `GIVEN malformed deeplink AND refresh succeeded WHEN handle deeplink THEN redirect to main without awaiting`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("011")
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = emptyList(),
            )
            val queryParams = mapOf(
                "user_wallet_id" to "011",
                "network_id" to "123",
                "derivation_path" to "777",
                // "token_id" is missing
            )

            // Act
            createHandler(scope = this, queryParams, isFromOnNewIntent = true)
            advanceUntilIdle()

            // Assert
            verify { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
            verify(exactly = 0) { singleAccountListSupplier.invoke(any<UserWalletId>()) }
            coVerify(exactly = 0) { singleAccountListFetcher.invoke(any()) }
        }

    @Test
    fun `GIVEN account_id matches joint account WHEN handle deeplink THEN push new route`() = runTest {
        val userWalletId = UserWalletId("011")
        val cryptoCurrency = mockCryptoCurrency(derivation = Network.DerivationPath.Joint(value = "888888"))
        val jointAccount = MockAccounts.createJointAccount(
            cryptoCurrencies = listOf(cryptoCurrency),
            userWalletId = userWalletId,
        )
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(userWalletId)
            .plus(jointAccount).getOrNull()!!
        every {
            cryptoCurrencyBalanceFetcher.invoke(userWalletId = userWalletId, currency = cryptoCurrency)
        } just Runs
        val expectedRoute = TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = cryptoCurrency)

        createHandler(
            scope = this,
            defaultQueryParams() - "derivation_path" + ("account_id" to jointAccount.accountId.value),
            isFromOnNewIntent = true,
        )
        advanceUntilIdle()

        assertThat(stack.last()).isEqualTo(expectedRoute)
    }

    @Test
    fun `GIVEN account_id of a compromised joint account WHEN handle deeplink THEN alert and redirect to main`() =
        runTest {
            // Arrange
            val userWalletId = UserWalletId("011")
            val cryptoCurrency = mockCryptoCurrency(derivation = Network.DerivationPath.Joint(value = "888888"))
            val jointAccount = MockAccounts.createJointAccount(
                cryptoCurrencies = listOf(cryptoCurrency),
                userWalletId = userWalletId,
            )
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(userWalletId)
                .plus(jointAccount).getOrNull()!!
            coEvery {
                jointAccountCompromisedAlert.showIfCompromised(userWalletId, jointAccount.accountId.value)
            } returns true

            // Act
            createHandler(
                scope = this,
                defaultQueryParams() - "derivation_path" + ("account_id" to jointAccount.accountId.value),
            )
            advanceUntilIdle()

            // Assert
            verify { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
            verify(exactly = 0) { router.navigate(any(), any()) }
        }

    @Test
    fun `GIVEN account_id has no matching account WHEN handle deeplink THEN redirect to main`() = runTest {
        val userWalletId = UserWalletId("011")
        mockMultiCurrencyWallet(userWalletId)
        val accountList = AccountList.empty(userWalletId = userWalletId, cryptoCurrencies = listOf(mockCryptoCurrency()))
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns accountList
        every { singleAccountListSupplier.invoke(userWalletId) } returns MutableStateFlow(accountList)

        createHandler(
            scope = this,
            defaultQueryParams() + ("account_id" to "unknown_account"),
            isFromOnNewIntent = true,
        )
        advanceUntilIdle()

        verify { router.popTo(route = WalletFeatureEntry, onComplete = any()) }
    }

    @Test
    fun `GIVEN same token in two accounts WHEN handle deeplink THEN push the one the derivation path names`() =
        runTest {
            // Arrange — the main account's copy comes first in the list and must not win over the named derivation.
            val userWalletId = UserWalletId("011")
            val mainAccountCurrency = mockCryptoCurrency(
                derivation = Network.DerivationPath.Card(value = "m/44'/60'/0'/0/0"),
            )
            val namedAccountCurrency = mockCryptoCurrency(
                derivation = Network.DerivationPath.Card(value = "m/44'/60'/0'/0/7"),
            )
            mockMultiCurrencyWallet(userWalletId)
            coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
                userWalletId = userWalletId,
                cryptoCurrencies = listOf(mainAccountCurrency, namedAccountCurrency),
            )

            val expectedRoute = TokenDetailsFeatureEntry(
                userWalletId = userWalletId,
                currency = namedAccountCurrency,
            )

            // Act
            createHandler(
                scope = this,
                defaultQueryParams() + ("derivation_path" to "m/44'/60'/0'/0/7"),
            )
            advanceUntilIdle()

            // Assert
            assertThat(stack.last()).isEqualTo(expectedRoute)
        }

    @Test
    fun `GIVEN deeplink without derivation path WHEN handle deeplink THEN push the card derived currency`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        val cryptoCurrency = mockCryptoCurrency()
        mockMultiCurrencyWallet(userWalletId)
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(cryptoCurrency),
        )

        val expectedRoute = TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = cryptoCurrency)

        // Act
        createHandler(scope = this, defaultQueryParams() - "derivation_path")
        advanceUntilIdle()

        // Assert
        assertThat(stack.last()).isEqualTo(expectedRoute)
    }

    @ParameterizedTest
    @ValueSource(strings = ["vault_withdrawal_completed", "vault_withdrawal_returned"])
    fun `GIVEN vault withdrawal push WHEN handle deeplink THEN its operation is re-read before details open`(
        type: String,
    ) = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        val currency = mockCryptoCurrency()
        mockMultiCurrencyWallet(userWalletId)
        stubPortfolio(userWalletId, currency)
        coEvery { tokenDetailsDeepLinkActionTrigger.trigger(any()) } just Runs
        val expectedTrigger = TxHistoryFetchTrigger.EarnVaultTransactionPush(
            walletId = userWalletId,
            currency = currency,
            transactionId = "tx-1",
        )

        // Act
        createHandler(scope = this, defaultQueryParams() + (TRANSACTION_ID_KEY to "tx-1") + (TYPE_KEY to type))
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { appTxHistoryFetcher.invoke(expectedTrigger) }
        verifyOrder {
            appTxHistoryFetcher.invoke(expectedTrigger)
            router.navigate(any(), any())
        }
    }

    @Test
    fun `GIVEN swap push WHEN handle deeplink THEN no vault re-read`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        mockMultiCurrencyWallet(userWalletId)
        stubPortfolio(userWalletId)
        coEvery { tokenDetailsDeepLinkActionTrigger.trigger(any()) } just Runs

        // Act
        createHandler(
            scope = this,
            defaultQueryParams() + (TRANSACTION_ID_KEY to "tx-1") + (TYPE_KEY to "swap_status_update"),
        )
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN vault push without wallet id WHEN handle deeplink THEN no vault re-read`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        mockMultiCurrencyWallet(userWalletId, requestedId = null)
        stubPortfolio(userWalletId)
        coEvery { tokenDetailsDeepLinkActionTrigger.trigger(any()) } just Runs

        // Act
        createHandler(
            scope = this,
            defaultQueryParams() - "user_wallet_id" + (TRANSACTION_ID_KEY to "tx-1") +
                (TYPE_KEY to "vault_withdrawal_returned"),
        )
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN vault push for single currency wallet WHEN handle deeplink THEN no vault re-read`() = runTest {
        // Arrange
        val userWalletId = UserWalletId("011")
        mockSingleCurrencyWallet(userWalletId)
        stubPortfolio(userWalletId)
        coEvery { tokenDetailsDeepLinkActionTrigger.trigger(any()) } just Runs

        // Act
        createHandler(
            scope = this,
            defaultQueryParams() + (TRANSACTION_ID_KEY to "tx-1") + (TYPE_KEY to "vault_withdrawal_returned"),
        )
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
    }

    private fun defaultQueryParams() = mapOf(
        "user_wallet_id" to "011",
        "network_id" to "123",
        "token_id" to "321",
        "derivation_path" to "777",
    )

    private fun mockCryptoCurrency(
        derivation: Network.DerivationPath = Network.DerivationPath.Card(value = "777"),
    ) = mockk<CryptoCurrency> {
        every { network } returns mockk {
            every { rawId } returns "123"
            every { derivationPath } returns derivation
        }
        every { id } returns CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkIdWithDerivationPath(
                rawId = "321",
                derivationPath = requireNotNull(derivation.value),
            ),
            suffix = CryptoCurrency.ID.Suffix.RawID("321"),
        )
    }

    private fun mockMultiCurrencyWallet(userWalletId: UserWalletId, requestedId: UserWalletId? = userWalletId) {
        val wallet: UserWallet = mockk {
            every { isMultiCurrency } returns true
            every { walletId } returns userWalletId
        }
        coEvery { resolveAndSelectUserWalletUseCase(requestedId) } returns wallet
    }

    private fun stubPortfolio(userWalletId: UserWalletId, currency: CryptoCurrency = mockCryptoCurrency()) {
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns AccountList.empty(
            userWalletId = userWalletId,
            cryptoCurrencies = listOf(currency),
        )
    }

    private fun mockSingleCurrencyWallet(userWalletId: UserWalletId) {
        val wallet: UserWallet = mockk {
            every { isMultiCurrency } returns false
            every { walletId } returns userWalletId
        }
        coEvery { resolveAndSelectUserWalletUseCase(userWalletId) } returns wallet
    }

    private fun createHandler(
        scope: CoroutineScope,
        queryParams: Map<String, String>,
        isFromOnNewIntent: Boolean = false,
    ) {
        DefaultTokenDetailsDeepLinkHandler(
            resolveAndSelectUserWalletUseCase = resolveAndSelectUserWalletUseCase,
            cryptoCurrencyBalanceFetcher = cryptoCurrencyBalanceFetcher,
            tokenDetailsDeepLinkActionTrigger = tokenDetailsDeepLinkActionTrigger,
            walletDeepLinkActionTrigger = walletDeepLinkActionTrigger,
            analyticsEventHandler = analyticsEventHandler,
            walletBalanceFetcher = walletBalanceFetcher,
            singleAccountListSupplier = singleAccountListSupplier,
            singleAccountListFetcher = singleAccountListFetcher,
            jointAccountCompromisedAlert = jointAccountCompromisedAlert,
            appTxHistoryFetcher = appTxHistoryFetcher,
        ).handle(
            request = DeepLinkRequest(
                uri = mockk<Uri>(),
                queryParams = queryParams,
                scope = scope,
                isFromOnNewIntent = isFromOnNewIntent,
                router = router,
            ),
        )
    }
}