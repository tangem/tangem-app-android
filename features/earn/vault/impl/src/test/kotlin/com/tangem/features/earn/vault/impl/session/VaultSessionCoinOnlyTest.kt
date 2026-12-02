package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.session.EarnSessionError
import com.tangem.features.earn.product.api.session.EarnSigningStep
import com.tangem.features.earn.product.api.session.EarnTxRef
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.product.api.session.EarnVerification
import com.tangem.features.earn.product.api.session.VerifiedPlan
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class VaultSessionCoinOnlyTest : VaultSessionTestBase() {

    private val token = MockCryptoCurrencyFactory().createToken(Blockchain.Ethereum, decimals = 6)
    private val tokenParams = params.copy(currency = token)
    private val tokenState = state.copy(currency = token)

    @BeforeEach
    fun givenTokenMarket() {
        every { vaultSupplier(userWallet.walletId) } returns flowOf(
            snapshotOf(tokenState).let { snapshot ->
                snapshot.copy(markets = snapshot.markets.mapKeys { (key, _) -> key.copy(currencyId = token.id) })
            },
        )
    }

    @Test
    fun `GIVEN token market WHEN loadFee THEN left`() = runTest {
        // Act
        val actual = createSession(tokenParams).loadFee(deposit, exactAmount)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(GetFeeError.UnknownError))
        coVerify(exactly = 0) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN token market WHEN loadFeeExtended THEN left`() = runTest {
        // Act
        val actual = createSession(tokenParams).loadFeeExtended(deposit, exactAmount, feeCurrency = null)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(GetFeeError.UnknownError))
    }

    @Test
    fun `GIVEN token market WHEN maxAmount THEN failed`() = runTest {
        // Act
        val actual = createSession(tokenParams).maxAmount(deposit)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Failed()))
    }

    @Test
    fun `GIVEN token market WHEN prepare THEN failed before backend`() = runTest {
        // Act
        val actual = createSession(tokenParams).prepare(deposit, exactAmount, feeSelection)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(EarnSessionError.Failed()))
        coVerify(exactly = 0) { transactions.prepareDeposit(any(), any(), any()) }
    }

    @Test
    fun `GIVEN token session and coin plan WHEN verify THEN rejected`() = runTest {
        // Arrange
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(state))
        val plan = createSession().prepare(deposit, exactAmount, feeSelection).getOrNull()!!
        givenTokenMarket()

        // Act
        val actual = createSession(tokenParams).verify(plan)

        // Assert
        assertThat(actual).isEqualTo(EarnVerification.Rejected(EarnSessionError.Failed()))
    }

    @Test
    fun `GIVEN token session WHEN execute THEN failed without sending`() = runTest {
        // Arrange
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(state))
        val coinSession = createSession()
        val plan = coinSession.prepare(deposit, exactAmount, feeSelection).getOrNull()!!
        val verified: VerifiedPlan = (coinSession.verify(plan) as EarnVerification.Verified).plan

        // Act
        val actual = createSession(tokenParams).execute(verified).toList()

        // Assert
        assertThat(actual.single()).isInstanceOf(EarnSigningStep.Failed::class.java)
        assertThat((actual.single() as EarnSigningStep.Failed).error)
            .isInstanceOf(SendTransactionError.UnknownError::class.java)
        coVerify(exactly = 0) { sender.send(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN token market WHEN track THEN unconfirmed`() = runTest {
        // Arrange
        val ref = EarnTxRef(
            version = 1,
            productId = tokenParams.productId,
            id = "0xhash",
            userWalletId = userWallet.walletId,
            currencyId = token.id,
            createdAt = now,
            analytics = EarnTxAnalytics(),
        )

        // Act
        val actual = createSession(tokenParams).track(ref).toList()

        // Assert
        assertThat(actual).containsExactly(EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed))
    }
}