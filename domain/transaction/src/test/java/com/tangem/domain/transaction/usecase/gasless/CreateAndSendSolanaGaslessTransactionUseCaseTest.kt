package com.tangem.domain.transaction.usecase.gasless

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.solana.gasless.SolanaGaslessSignedTransaction
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.TransactionSigner
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchain.extensions.Result
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.transaction.SolanaGaslessTransactionRepository
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.error.SolanaGaslessError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.TransactionSignerProvider
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class CreateAndSendSolanaGaslessTransactionUseCaseTest {

    private val repository: SolanaGaslessTransactionRepository = mockk()
    private val singleNetworkStatusFetcher: SingleNetworkStatusFetcher = mockk()
    private val hotSigner: TransactionSigner = mockk()
    private val signerProvider: TransactionSignerProvider = mockk { every { this@mockk(any()) } returns hotSigner }
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk()
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val useCase = CreateAndSendSolanaGaslessTransactionUseCase(
        solanaGaslessTransactionRepository = repository,
        singleNetworkStatusFetcher = singleNetworkStatusFetcher,
        signerProvider = signerProvider,
        walletDeviceLinkRepository = walletDeviceLinkRepository,
        ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
        getUserWalletUseCase = getUserWalletUseCase,
    )

    private val walletId = UserWalletId("011")
    private val userWallet: UserWallet.Hot = mockk {
        every { walletId } returns this@CreateAndSendSolanaGaslessTransactionUseCaseTest.walletId
    }
    private val sol = MockCryptoCurrencyFactory().createCoin(Blockchain.Solana)
    private val network = sol.network
    private val fee = TransactionFeeExtended(
        transactionFee = TransactionFee.Single(
            normal = Fee.Common(amount = Amount(blockchain = Blockchain.Solana, value = 0.toBigDecimal())),
        ),
        feeTokenId = sol.id,
        gaslessProtocolData = GaslessProtocolData.Solana(
            feePayer = "FeePayer",
            network = network,
            isRentSponsored = false,
        ),
    )
    private val txData = TransactionData.Compiled(TransactionData.Compiled.Data.Bytes(ByteArray(10)))
    private val signedBytes = ByteArray(20) { 1 }

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            repository,
            singleNetworkStatusFetcher,
            walletDeviceLinkRepository,
            ensureWalletLinkedUseCase,
            getUserWalletUseCase,
        )
        coEvery { singleNetworkStatusFetcher(any()) } returns Unit.right()
        every { getUserWalletUseCase(walletId) } returns userWallet.right()
        coEvery { walletDeviceLinkRepository.forgetLink(userWallet) } returns Unit.right()
    }

    @Test
    fun `GIVEN wallet not linked and user links it WHEN invoke THEN resubmits the same bytes`() = runTest {
        // Arrange
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(walletId, signedBytes, 9) } returnsMany listOf(
            SolanaGaslessError.WalletNotLinked.left(),
            "sig".right(),
        )
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns
            EnsureWalletLinkedUseCase.Result.Linked

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo("sig".right())
        coVerifyOrder {
            walletDeviceLinkRepository.forgetLink(userWallet)
            ensureWalletLinkedUseCase.requestIfNeeded(userWallet)
        }
        coVerify(exactly = 2) { repository.submit(walletId, signedBytes, 9) }
        coVerify(exactly = 1) { repository.sign(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN blockhash expired while linking WHEN invoke THEN signs again and submits the fresh bytes`() = runTest {
        // Arrange
        val freshBytes = ByteArray(20) { 2 }
        coEvery { repository.sign(walletId, network, txData, "FeePayer", hotSigner, false) } returnsMany listOf(
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9)),
            Result.Success(SolanaGaslessSignedTransaction(freshBytes, lastValidBlockHeight = 12)),
        )
        coEvery { repository.submit(walletId, signedBytes, 9) } returnsMany listOf(
            SolanaGaslessError.WalletNotLinked.left(),
            SolanaGaslessError.BlockhashExpired.left(),
        )
        coEvery { repository.submit(walletId, freshBytes, 12) } returns "sig".right()
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns
            EnsureWalletLinkedUseCase.Result.Linked

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo("sig".right())
        coVerify(exactly = 2) { repository.sign(walletId, network, txData, "FeePayer", hotSigner, false) }
        coVerify(exactly = 1) { repository.submit(walletId, freshBytes, 12) }
    }

    @Test
    fun `GIVEN blockhash expired while linking and signing again fails WHEN invoke THEN signing error`() = runTest {
        // Arrange
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returnsMany listOf(
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9)),
            Result.Failure(BlockchainSdkError.Solana.GaslessMessageTooLarge),
        )
        coEvery { repository.submit(any(), any(), any()) } returnsMany listOf(
            SolanaGaslessError.WalletNotLinked.left(),
            SolanaGaslessError.BlockhashExpired.left(),
        )
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns
            EnsureWalletLinkedUseCase.Result.Linked

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(SendTransactionError.BlockchainSdkError::class.java)
        coVerify(exactly = 2) { repository.submit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN blockhash expired without relinking WHEN invoke THEN not signed again`() = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.BlockhashExpired)

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.BlockhashExpired).left())
        coVerify(exactly = 1) { repository.sign(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 1) { repository.submit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN link sheet closed WHEN invoke THEN returns UserCancelled without resubmit`() =
        runTest {
            // Arrange
            givenSignedAndRejected(error = SolanaGaslessError.WalletNotLinked)
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns
                EnsureWalletLinkedUseCase.Result.Dismissed

            // Act
            val actual = useCase(userWallet, txData, fee)

            // Assert
            assertThat(actual).isEqualTo(SendTransactionError.UserCancelledError.left())
            coVerify(exactly = 1) { repository.submit(any(), any(), any()) }
        }

    @ParameterizedTest
    @EnumSource(
        value = EnsureWalletLinkedUseCase.Result::class,
        names = ["Linked", "Dismissed"],
        mode = EnumSource.Mode.EXCLUDE,
    )
    fun `GIVEN wallet not linked and not linked again WHEN invoke THEN returns WalletNotLinked without resubmit`(
        linkResult: EnsureWalletLinkedUseCase.Result,
    ) = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.WalletNotLinked)
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns linkResult

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.WalletNotLinked).left())
        coVerify(exactly = 1) { repository.submit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN link marker not dropped WHEN invoke THEN user not asked and nothing resubmitted`() =
        runTest {
            // Arrange
            givenSignedAndRejected(error = SolanaGaslessError.WalletNotLinked)
            coEvery { walletDeviceLinkRepository.forgetLink(userWallet) } returns
                WalletLinkError.Failed(stage = WalletLinkError.Failed.Stage.Forget, reason = "io").left()

            // Act
            val actual = useCase(userWallet, txData, fee)

            // Assert
            assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.WalletNotLinked).left())
            coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
            coVerify(exactly = 1) { repository.submit(any(), any(), any()) }
        }

    @Test
    fun `GIVEN linked again but still refused WHEN invoke THEN returns WalletNotLinked after one resubmit`() = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.WalletNotLinked)
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns
            EnsureWalletLinkedUseCase.Result.Linked

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.WalletNotLinked).left())
        coVerify(exactly = 2) { repository.submit(any(), any(), any()) }
        coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    @Test
    fun `GIVEN wallet changed since the send started WHEN relinking THEN current wallet is linked`() = runTest {
        // Arrange
        val currentWallet: UserWallet.Hot = mockk {
            every { walletId } returns this@CreateAndSendSolanaGaslessTransactionUseCaseTest.walletId
        }
        every { getUserWalletUseCase(walletId) } returns currentWallet.right()
        coEvery { walletDeviceLinkRepository.forgetLink(currentWallet) } returns Unit.right()
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(currentWallet) } returns
            EnsureWalletLinkedUseCase.Result.Linked
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(any(), any(), any()) } returnsMany listOf(
            SolanaGaslessError.WalletNotLinked.left(),
            "sig".right(),
        )

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo("sig".right())
        coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(currentWallet) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) }
    }

    @Test
    fun `GIVEN wallet no longer exists WHEN wallet not linked THEN user not asked and nothing resubmitted`() = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.WalletNotLinked)
        every { getUserWalletUseCase(walletId) } returns GetUserWalletError.UserWalletNotFound.left()

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.WalletNotLinked).left())
        coVerify(exactly = 0) { walletDeviceLinkRepository.forgetLink(any()) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
        coVerify(exactly = 1) { repository.submit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN resubmit after linking may have been sent WHEN invoke THEN refreshes network status`() = runTest {
        // Arrange
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(any(), any(), any()) } returnsMany listOf(
            SolanaGaslessError.WalletNotLinked.left(),
            SolanaGaslessError.MaybeSent(signature = "sig").left(),
        )
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns
            EnsureWalletLinkedUseCase.Result.Linked

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.MaybeSent("sig")).left())
        coVerify(exactly = 1) {
            singleNetworkStatusFetcher(SingleNetworkStatusFetcher.Params(userWalletId = walletId, network = network))
        }
    }

    @Test
    fun `GIVEN service unauthorized WHEN invoke THEN user not asked to link the wallet`() = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.Unauthorized)

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.Unauthorized).left())
        coVerify(exactly = 0) { walletDeviceLinkRepository.forgetLink(any()) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    @Test
    fun `GIVEN signing and submit succeed WHEN invoke THEN returns backend signature`() = runTest {
        // Arrange
        coEvery {
            repository.sign(walletId, network, txData, "FeePayer", hotSigner, false)
        } returns Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(walletId, signedBytes, 9) } returns "sig".right()

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo("sig".right())
    }

    @Test
    fun `GIVEN sponsorship with rent WHEN invoke THEN signs with sponsorsRent`() = runTest {
        // Arrange
        val rentSponsoredFee = fee.copy(
            gaslessProtocolData = GaslessProtocolData.Solana(
                feePayer = "FeePayer",
                network = network,
                isRentSponsored = true,
            ),
        )
        coEvery {
            repository.sign(walletId, network, txData, "FeePayer", hotSigner, true)
        } returns Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(walletId, signedBytes, 9) } returns "sig".right()

        // Act
        val actual = useCase(userWallet, txData, rentSponsoredFee)

        // Assert
        assertThat(actual).isEqualTo("sig".right())
        coVerify(exactly = 1) {
            repository.sign(walletId, network, txData, "FeePayer", hotSigner, true)
        }
    }

    @Test
    fun `GIVEN backend rejects WHEN invoke THEN Service error`() = runTest {
        // Arrange
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(any(), any(), any()) } returns SolanaGaslessError.BlockhashExpired.left()

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.BlockhashExpired).left())
    }

    @Test
    fun `GIVEN signing fails WHEN invoke THEN signing error and nothing submitted`() = runTest {
        // Arrange
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns
            Result.Failure(BlockchainSdkError.Solana.GaslessMessageTooLarge)

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(SendTransactionError.BlockchainSdkError::class.java)
        coVerify(exactly = 0) { repository.submit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN no Solana wallet manager WHEN invoke THEN UnknownError`() = runTest {
        // Arrange
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns null

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.UnknownError().left())
    }

    @Test
    fun `GIVEN submit succeeds WHEN invoke THEN refreshes network status`() = runTest {
        // Arrange
        givenSignedAndSubmitted(signature = "sig")

        // Act
        useCase(userWallet, txData, fee)

        // Assert
        coVerify(exactly = 1) {
            singleNetworkStatusFetcher(SingleNetworkStatusFetcher.Params(userWalletId = walletId, network = network))
        }
    }

    @Test
    fun `GIVEN network status refresh fails WHEN invoke THEN still returns signature`() = runTest {
        // Arrange
        givenSignedAndSubmitted(signature = "sig")
        coEvery { singleNetworkStatusFetcher(any()) } returns Either.Left(IllegalStateException("refresh failed"))

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo("sig".right())
    }

    @Test
    fun `GIVEN submit fails as not sent WHEN invoke THEN network status not refreshed`() = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.BlockhashExpired)

        // Act
        useCase(userWallet, txData, fee)

        // Assert
        coVerify(exactly = 0) { singleNetworkStatusFetcher(any()) }
    }

    @Test
    fun `GIVEN submit may have been sent WHEN invoke THEN refreshes network status and returns MaybeSent`() = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.MaybeSent(signature = "sig"))

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.MaybeSent("sig")).left())
        coVerify(exactly = 1) {
            singleNetworkStatusFetcher(SingleNetworkStatusFetcher.Params(userWalletId = walletId, network = network))
        }
    }

    @Test
    fun `GIVEN may have been sent and refresh fails WHEN invoke THEN still returns MaybeSent`() = runTest {
        // Arrange
        givenSignedAndRejected(error = SolanaGaslessError.MaybeSent(signature = null))
        coEvery { singleNetworkStatusFetcher(any()) } returns Either.Left(IllegalStateException("refresh failed"))

        // Act
        val actual = useCase(userWallet, txData, fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.SolanaGasless(SolanaGaslessError.MaybeSent(null)).left())
    }

    @Test
    fun `GIVEN fee without a Solana fee payer WHEN invoke THEN DataError and nothing signed`() = runTest {
        // Arrange
        val evmFee = fee.copy(gaslessProtocolData = GaslessProtocolData.Evm)

        // Act
        val actual = useCase(userWallet, txData, evmFee)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(SendTransactionError.DataError::class.java)
        coVerify(
            exactly = 0,
        ) { repository.sign(any(), any(), any(), any(), any(), any()) }
    }

    private fun givenSignedAndRejected(error: SolanaGaslessError) {
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(any(), any(), any()) } returns error.left()
    }

    private fun givenSignedAndSubmitted(signature: String) {
        coEvery { repository.sign(any(), any(), any(), any(), any(), any()) } returns
            Result.Success(SolanaGaslessSignedTransaction(signedBytes, lastValidBlockHeight = 9))
        coEvery { repository.submit(any(), any(), any()) } returns signature.right()
    }
}