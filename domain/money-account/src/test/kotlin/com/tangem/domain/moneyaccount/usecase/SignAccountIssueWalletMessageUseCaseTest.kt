package com.tangem.domain.moneyaccount.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_EUR_DERIVATION_PATH
import com.tangem.domain.moneyaccount.model.AccountIssueWalletSignResult
import com.tangem.domain.tangempay.WithdrawalSignatureResult
import com.tangem.domain.tangempay.datasource.TangemPayAuthDataSource
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.order.LocallyCompletedOrderStepsStore
import com.tangem.domain.tangempay.repository.CustomerOrderRepository
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class SignAccountIssueWalletMessageUseCaseTest {

    private val repository: CustomerOrderRepository = mockk()
    private val authDataSource: TangemPayAuthDataSource = mockk()
    private val userWallet: UserWallet = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val wallets = MutableStateFlow<List<UserWallet>?>(null)
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase = mockk()
    private val locallyCompletedOrderStepsStore: LocallyCompletedOrderStepsStore = mockk(relaxUnitFun = true)

    private val useCase = SignAccountIssueWalletMessageUseCase(
        repository = repository,
        authDataSource = authDataSource,
        userWalletsListRepository = userWalletsListRepository,
        pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
        appCoroutineScope = TestAppCoroutineScope(),
        locallyCompletedOrderStepsStore = locallyCompletedOrderStepsStore,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            repository,
            authDataSource,
            userWallet,
            userWalletsListRepository,
            pollTangemPayAccountStatusesUseCase,
            locallyCompletedOrderStepsStore,
        )
        every { pollTangemPayAccountStatusesUseCase(any()) } returns emptyFlow()
        every { userWallet.walletId } returns USER_WALLET_ID
        wallets.value = listOf(userWallet)
        every { userWalletsListRepository.userWallets } returns wallets
        coEvery { repository.getAccountIssueWalletMessage(USER_WALLET_ID, ORDER_ID) } returns MESSAGE.right()
    }

    @Test
    fun `GIVEN wallet signs the message WHEN invoke THEN signed with EUR money account key and Signed returned`() =
        runTest {
            // Arrange
            coEvery {
                authDataSource.signPersonalMessage(userWallet, MESSAGE, MONEY_ACCOUNT_EUR_DERIVATION_PATH)
            } returns
                WithdrawalSignatureResult.Success(signature = SIGNATURE).right()
            coEvery {
                repository.submitAccountIssueWalletSignature(USER_WALLET_ID, ORDER_ID, MESSAGE, SIGNATURE, KEY)
            } returns Unit.right()

            // Act
            val actual = sign()

            // Assert
            assertThat(actual).isEqualTo(AccountIssueWalletSignResult.Signed.right())
            coVerify(exactly = 1) {
                repository.submitAccountIssueWalletSignature(USER_WALLET_ID, ORDER_ID, MESSAGE, SIGNATURE, KEY)
            }
        }

    @Test
    fun `GIVEN signature submitted WHEN invoke THEN signature step marked completed and status polling started`() =
        runTest {
            // Arrange
            coEvery {
                authDataSource.signPersonalMessage(userWallet, MESSAGE, MONEY_ACCOUNT_EUR_DERIVATION_PATH)
            } returns WithdrawalSignatureResult.Success(signature = SIGNATURE).right()
            coEvery {
                repository.submitAccountIssueWalletSignature(USER_WALLET_ID, ORDER_ID, MESSAGE, SIGNATURE, KEY)
            } returns Unit.right()

            // Act
            sign()

            // Assert
            coVerify(exactly = 1) {
                locallyCompletedOrderStepsStore.markCompleted(
                    orderId = ORDER_ID,
                    step = MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE,
                )
            }
            verify(exactly = 1) { pollTangemPayAccountStatusesUseCase(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN user cancels signing WHEN invoke THEN Cancelled returned and nothing submitted or marked`() = runTest {
        // Arrange
        coEvery { authDataSource.signPersonalMessage(userWallet, MESSAGE, MONEY_ACCOUNT_EUR_DERIVATION_PATH) } returns
            WithdrawalSignatureResult.Cancelled.right()

        // Act
        val actual = sign()

        // Assert
        assertThat(actual).isEqualTo(AccountIssueWalletSignResult.Cancelled.right())
        coVerify(exactly = 0) { repository.submitAccountIssueWalletSignature(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { locallyCompletedOrderStepsStore.markCompleted(any(), any()) }
        verify(exactly = 0) { pollTangemPayAccountStatusesUseCase(any()) }
    }

    @Test
    fun `GIVEN signing fails WHEN invoke THEN UnknownWithoutCode returned and nothing submitted`() = runTest {
        // Arrange
        coEvery { authDataSource.signPersonalMessage(userWallet, MESSAGE, MONEY_ACCOUNT_EUR_DERIVATION_PATH) } returns
            IllegalStateException("nfc").left()

        // Act
        val actual = sign()

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
        coVerify(exactly = 0) { repository.submitAccountIssueWalletSignature(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN message request fails WHEN invoke THEN its error returned and nothing signed`() = runTest {
        // Arrange
        coEvery { repository.getAccountIssueWalletMessage(USER_WALLET_ID, ORDER_ID) } returns
            TangemPayApiError.OrderNotFound.left()

        // Act
        val actual = sign()

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.OrderNotFound.left())
        coVerify(exactly = 0) { authDataSource.signPersonalMessage(any(), any(), any()) }
    }

    @Test
    fun `GIVEN signature submission fails WHEN invoke THEN its error returned and step not marked`() = runTest {
        // Arrange
        coEvery { authDataSource.signPersonalMessage(userWallet, MESSAGE, MONEY_ACCOUNT_EUR_DERIVATION_PATH) } returns
            WithdrawalSignatureResult.Success(signature = SIGNATURE).right()
        coEvery {
            repository.submitAccountIssueWalletSignature(USER_WALLET_ID, ORDER_ID, MESSAGE, SIGNATURE, KEY)
        } returns TangemPayApiError.ServerUnavailable.left()

        // Act
        val actual = sign()

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.ServerUnavailable.left())
        coVerify(exactly = 0) { locallyCompletedOrderStepsStore.markCompleted(any(), any()) }
        verify(exactly = 0) { pollTangemPayAccountStatusesUseCase(any()) }
    }

    @Test
    fun `GIVEN the wallet is not in the list WHEN invoke THEN UnknownWithoutCode returned and nothing requested`() =
        runTest {
            // Arrange
            wallets.value = emptyList()

            // Act
            val actual = sign()

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
            coVerify(exactly = 0) { repository.getAccountIssueWalletMessage(any(), any()) }
            coVerify(exactly = 0) { authDataSource.signPersonalMessage(any(), any(), any()) }
        }

    private suspend fun sign() = useCase(userWalletId = USER_WALLET_ID, orderId = ORDER_ID, idempotencyKey = KEY)

    private companion object {
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
        const val ORDER_ID = "order-1"
        const val MESSAGE = "MoonPay wallet ownership message"
        const val SIGNATURE = "0xsig"
        const val KEY = "idempotency-key"
    }
}