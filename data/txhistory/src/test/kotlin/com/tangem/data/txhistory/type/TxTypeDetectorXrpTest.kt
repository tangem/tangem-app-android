package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.solana.SolanaModelFixtures
import com.tangem.data.txhistory.xrp.XrpModelFixtures
import com.tangem.data.txhistory.xrp.XrpModelFixtures.OTHER
import com.tangem.data.txhistory.xrp.XrpModelFixtures.WALLET
import com.tangem.data.txhistory.xrp.XrpModelFixtures.transaction
import com.tangem.data.txhistory.xrp.XrpModelFixtures.xrpAmount
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.txhistory.models.XrpLedgerNode.Kind
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.repository.NetworkReserveProvider
import com.tangem.domain.txhistory.repository.TokenInfoRepository
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class TxTypeDetectorXrpTest {

    private val factory = MockCryptoCurrencyFactory()
    private val xrp = factory.createCoin(Blockchain.XRP)

    private val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
    private val yieldModuleAddressProvider: YieldModuleAddressProvider = mockk()
    private val tokenInfoRepository: TokenInfoRepository = mockk(relaxUnitFun = true)

    init {
        every { tokenInfoRepository.observeCachedTokensForNetwork(any(), any()) } returns
            MutableStateFlow<Set<CryptoCurrency.Token>>(emptySet())
    }

    private fun TestScope.detector(
        reserveProvider: NetworkReserveProvider,
        coin: CryptoCurrency.Coin = xrp,
        address: String = WALLET,
    ) = TxTypeDetector(
        context = TxTypeContext(address = address, coin = coin, userWalletId = USER_WALLET_ID, scope = backgroundScope),
        gaslessTransactionRepository = gaslessTransactionRepository,
        jointRefundReceiverProvider = refundReceiverProvider(OTHER),
        yieldModuleAddressProvider = yieldModuleAddressProvider,
        tokenInfoRepository = tokenInfoRepository,
        excludedBlockchains = ExcludedBlockchains(),
        networkReserveProvider = reserveProvider,
    )

    @Test
    fun `GIVEN reserve of 1 XRP WHEN detect the payment that created the account THEN activation carries it`() =
        runTest {
            // Arrange
            val detector = detector(networkReserveProvider(BigDecimal.ONE))
            runCurrent()

            // Act
            val actual = detector.detect(activation()).typeAndFee

            // Assert
            assertThat(actual).isEqualTo(
                accountActivationType(
                    received = coinAmount(xrp, XrpModelFixtures.xrp("30.687088")),
                    sender = OTHER,
                    reserve = coinAmount(xrp, BigDecimal.ONE),
                ) to TxFeeType.None,
            )
        }

    @Test
    fun `GIVEN reserve the network does not name WHEN detect the payment that created the account THEN no reserve`() =
        runTest {
            // Arrange
            val detector = detector(networkReserveProvider(reserve = null))
            runCurrent()

            // Act
            val actual = detector.detect(activation()).type

            // Assert
            assertThat(actual).isEqualTo(
                accountActivationType(
                    received = coinAmount(xrp, XrpModelFixtures.xrp("30.687088")),
                    sender = OTHER,
                    reserve = null,
                ),
            )
        }

    @Test
    fun `GIVEN reserve provider that fails WHEN detect THEN activation has no reserve and the rest still works`() =
        runTest {
            // Arrange
            val reserveProvider: NetworkReserveProvider = mockk()
            coEvery { reserveProvider.reserveOf(any(), any()) } throws IllegalStateException("no node")
            val detector = detector(reserveProvider)
            runCurrent()

            // Act
            val activation = detector.detect(activation()).type
            val transfer = detector.detect(XrpModelFixtures.xrpReceived()).type

            // Assert
            assertThat(activation).isEqualTo(
                accountActivationType(
                    received = coinAmount(xrp, XrpModelFixtures.xrp("30.687088")),
                    sender = OTHER,
                    reserve = null,
                ),
            )
            assertThat(transfer).isEqualTo(
                transferType(coinAmount(xrp, XrpModelFixtures.xrp("1")), isOutgoing = false, counterparty = OTHER),
            )
        }

    @Test
    fun `GIVEN reserve not read yet WHEN detect THEN it waits for the reserve and the activation carries it`() =
        runTest {
            // Arrange
            val answer = CompletableDeferred<BigDecimal?>()
            val reserveProvider: NetworkReserveProvider = mockk()
            coEvery { reserveProvider.reserveOf(any(), any()) } coAnswers { answer.await() }
            val detector = detector(reserveProvider)
            runCurrent()

            // Act
            val detection = async { detector.detect(activation()).typeAndFee }
            runCurrent()
            val isDetectedBeforeReserve = detection.isCompleted
            answer.complete(BigDecimal.ONE)
            runCurrent()

            // Assert
            assertThat(isDetectedBeforeReserve).isFalse()
            assertThat(detection.await()).isEqualTo(
                accountActivationType(
                    received = coinAmount(xrp, XrpModelFixtures.xrp("30.687088")),
                    sender = OTHER,
                    reserve = coinAmount(xrp, BigDecimal.ONE),
                ) to TxFeeType.None,
            )
        }

    @Test
    fun `GIVEN detector of an XRP account WHEN it detects many transactions THEN the reserve is asked once`() =
        runTest {
            // Arrange
            val reserveProvider = networkReserveProvider(BigDecimal.ONE)
            val detector = detector(reserveProvider)
            runCurrent()

            // Act
            detector.detect(activation()).typeAndFee
            detector.detect(XrpModelFixtures.xrpSent()).typeAndFee
            detector.detect(XrpModelFixtures.xrpReceived()).typeAndFee

            // Assert
            coVerify(exactly = 1) { reserveProvider.reserveOf(USER_WALLET_ID, xrp.network) }
        }

    @Test
    fun `GIVEN account of another network WHEN it detects a transaction THEN the reserve is never asked`() = runTest {
        // Arrange
        val solana = factory.createCoin(Blockchain.Solana)
        val reserveProvider = networkReserveProvider(BigDecimal.ONE)
        val detector = detector(reserveProvider, coin = solana, address = SolanaModelFixtures.WALLET)
        runCurrent()

        // Act
        val actual = detector.detect(SolanaModelFixtures.solSent()).type

        // Assert
        assertThat(actual).isEqualTo(
            transferType(
                amount = coinAmount(solana, SolanaModelFixtures.sol("0.5")),
                isOutgoing = true,
                counterparty = SolanaModelFixtures.OTHER,
            ),
        )
        coVerify(exactly = 0) { reserveProvider.reserveOf(any(), any()) }
    }

    private fun activation(): XrpTransaction = transaction(
        amount = xrpAmount("30.687088"),
        nodes = listOf(XrpModelFixtures.account(Kind.Created, WALLET, "0", "30.687088")),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
    }
}