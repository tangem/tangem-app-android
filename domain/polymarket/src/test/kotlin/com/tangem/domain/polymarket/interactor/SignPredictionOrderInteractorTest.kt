package com.tangem.domain.polymarket.interactor

import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketExchangeDomain
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionOrderDraft
import com.tangem.domain.polymarket.model.PredictionOrderDraftError
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderFees
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderValidationError
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
import com.tangem.domain.polymarket.signing.PredictionOrderPayload
import com.tangem.domain.polymarket.usecase.BuildPredictionOrderDraftUseCase
import com.tangem.domain.polymarket.usecase.ValidatePredictionOrderUseCase
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SignPredictionOrderInteractorTest {

    private val buildDraft: BuildPredictionOrderDraftUseCase = mockk()
    private val validateOrder: ValidatePredictionOrderUseCase = mockk()
    private val signer: PolymarketTypedDataSigner = mockk()

    private val interactor = SignPredictionOrderInteractor(
        buildDraft = buildDraft,
        validateOrder = validateOrder,
        signer = signer,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(buildDraft, validateOrder, signer)

        every { buildDraft(any(), any(), any(), any()) } returns DRAFT.right()
        coEvery { signer.signOrder(any(), any()) } returns SIGNED_ORDER.right()
        every { validateOrder(any(), any(), any(), any(), any(), any(), any(), any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN repeated signing WHEN salt generated THEN it always fits a JSON number`() = runTest {
        // Arrange
        val payload = slot<PredictionOrderPayload>()
        coEvery { signer.signOrder(any(), capture(payload)) } returns SIGNED_ORDER.right()
        val salts = mutableSetOf<Long>()

        // Act
        repeat(times = SALT_DRAWS) {
            interactor(request = createRequest())
            salts += payload.captured.salt
        }

        // Assert
        assertThat(salts.all { it in 0..MAX_JS_SAFE_INTEGER }).isTrue()
        assertThat(salts.size).isGreaterThan(1)
    }

    @Test
    fun `GIVEN a quote WHEN signed THEN the order is built from it and signed for the deposit wallet`() = runTest {
        // Arrange
        val payload = slot<PredictionOrderPayload>()
        coEvery { signer.signOrder(any(), capture(payload)) } returns SIGNED_ORDER.right()

        // Act
        val actual = interactor(request = createRequest())

        // Assert
        assertThat(actual).isEqualTo(SIGNED_ORDER.right())
        assertThat(payload.captured.draft).isEqualTo(DRAFT)
        assertThat(payload.captured.depositWalletAddress).isEqualTo(DEPOSIT_WALLET)
        assertThat(payload.captured.timestampMillis).isGreaterThan(MILLIS_THRESHOLD)
    }

    @Test
    fun `GIVEN a quote request WHEN signed THEN the order names the asset and side that request was quoted for`() =
        runTest {
            // Arrange
            val quotedAssetId = "42"
            val request = createRequest().copy(quoteRequest = QUOTE_REQUEST.copy(assetId = quotedAssetId))

            // Act
            interactor(request = request)

            // Assert
            verify(exactly = 1) {
                buildDraft(quote = QUOTE, assetId = quotedAssetId, isNegRisk = false, side = PredictionOrderSide.BUY)
            }
            verify(exactly = 1) {
                validateOrder(any(), any(), any(), quotedAssetId, any(), any(), any(), any())
            }
        }

    @Test
    fun `GIVEN the session route WHEN signed THEN the session key signs and the checks expect its envelope`() =
        runTest {
            // Arrange
            val route = PredictionOrderSigningRoute.Session(
                identity = PolymarketClobIdentity.Session(
                    address = SESSION_KEY,
                    credentials = PolymarketApiCredentials(apiKey = "session", secret = "s", passphrase = "p"),
                ),
            )
            coEvery { signer.signOrderWithSessionKey(any(), any(), any()) } returns SIGNED_ORDER.right()

            // Act
            val actual = interactor(request = createRequest(route = route))

            // Assert
            assertThat(actual).isEqualTo(SIGNED_ORDER.right())
            coVerify(exactly = 1) { signer.signOrderWithSessionKey(UserWalletId("011"), SESSION_KEY, any()) }
            coVerify(exactly = 0) { signer.signOrder(any(), any()) }
            verify(exactly = 1) {
                validateOrder(any(), any(), any(), any(), any(), any(), any(), route)
            }
        }

    @Test
    fun `GIVEN a quote that spends more than entered WHEN signed THEN nothing is drafted or asked of the card`() =
        runTest {
            // Arrange
            val request = createRequest().copy(quoteRequest = QUOTE_REQUEST.copy(amount = BigDecimal("71.99")))

            // Act
            val actual = interactor(request = request)

            // Assert
            assertThat(actual).isEqualTo(
                PredictionOrderFailure.Invalid(
                    error = PredictionOrderValidationError.GivesMoreThanRequested(
                        given = BigDecimal("72.00"),
                        requested = BigDecimal("71.99"),
                    ),
                ).left(),
            )
            verify(exactly = 0) { buildDraft(any(), any(), any(), any()) }
            coVerify(exactly = 0) { signer.signOrder(any(), any()) }
            coVerify(exactly = 0) { signer.signOrderWithSessionKey(any(), any(), any()) }
            verifyNothingValidated()
        }

    @Test
    fun `GIVEN a quote priced beyond the entered slippage WHEN signed THEN nothing is asked of the card`() = runTest {
        // Arrange
        val request = createRequest().copy(quoteRequest = QUOTE_REQUEST.copy(slippagePercent = BigDecimal.ZERO))

        // Act
        val actual = interactor(request = request)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(PredictionOrderFailure.Invalid::class.java)
        coVerify(exactly = 0) { signer.signOrder(any(), any()) }
    }

    @Test
    fun `GIVEN the quote cannot become an order WHEN signed THEN nothing is asked of the card`() = runTest {
        // Arrange
        val error = PredictionOrderDraftError.NotPlaceable(status = PredictionQuoteStatus.MARKET_CLOSED)
        every { buildDraft(any(), any(), any(), any()) } returns error.left()

        // Act
        val actual = interactor(request = createRequest())

        // Assert
        assertThat(actual).isEqualTo(PredictionOrderFailure.Draft(error = error).left())
        coVerify(exactly = 0) { signer.signOrder(any(), any()) }
        verifyNothingValidated()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a placeable quote for an exchange outside the table WHEN signed THEN nothing is asked of the card`(
        model: ForeignDomainModel,
    ) = runTest {
        // Arrange
        val realInteractor = SignPredictionOrderInteractor(
            buildDraft = BuildPredictionOrderDraftUseCase(),
            validateOrder = validateOrder,
            signer = signer,
        )
        val quote = createPlaceableQuote(
            version = model.version,
            exchange = model.exchange,
            signingDomainVersion = model.signingDomainVersion,
        )

        // Act
        val actual = realInteractor(request = createRequest().copy(quote = quote))

        // Assert
        assertThat(actual.leftOrNull()).isEqualTo(PredictionOrderFailure.Draft(error = model.expected))
        coVerify(exactly = 0) { signer.signOrder(any(), any()) }
    }

    private fun provideTestModels(): List<ForeignDomainModel> = listOf(
        ForeignDomainModel(
            version = PolymarketMarketVersion.UNKNOWN,
            exchange = "0xe3333700cA9d93003F00f0F71f8515005F6c00Aa",
            signingDomainVersion = "3",
            expected = PredictionOrderDraftError.UnknownMarketVersion,
        ),
        ForeignDomainModel(
            version = PolymarketMarketVersion.V1,
            exchange = FOREIGN_EXCHANGE,
            signingDomainVersion = "2",
            expected = PredictionOrderDraftError.ExchangeMismatch(
                expected = PolymarketExchangeDomain.CTF,
                quotedExchange = FOREIGN_EXCHANGE,
                quotedDomainVersion = "2",
            ),
        ),
    )

    @Test
    fun `GIVEN signing fails WHEN signed THEN there is nothing to check`() = runTest {
        // Arrange
        coEvery { signer.signOrder(any(), any()) } returns PolymarketSigningError.UserCancelled.left()

        // Act
        val actual = interactor(request = createRequest())

        // Assert
        assertThat(actual).isEqualTo(
            PredictionOrderFailure.Signing(error = PolymarketSigningError.UserCancelled).left(),
        )
        verifyNothingValidated()
    }

    @Test
    fun `GIVEN the order fails its checks WHEN signed THEN the failure is returned and not the order`() = runTest {
        // Arrange
        val error = PredictionOrderValidationError.SignatureNotWrapped(length = 130)
        every { validateOrder(any(), any(), any(), any(), any(), any(), any(), any()) } returns error.left()

        // Act
        val actual = interactor(request = createRequest())

        // Assert
        assertThat(actual).isEqualTo(PredictionOrderFailure.Invalid(error = error).left())
    }

    @Test
    fun `GIVEN a signed order WHEN checked THEN the checks see that very order and its own market`() = runTest {
        // Arrange
        val signedOrder = slot<PredictionSignedOrder>()
        val draft = slot<PredictionOrderDraft>()
        val tokenId = slot<String>()
        val marketVersion = slot<PolymarketMarketVersion>()
        val isNegRisk = slot<Boolean>()
        every {
            validateOrder(
                capture(signedOrder),
                capture(draft),
                any(),
                capture(tokenId),
                capture(marketVersion),
                capture(isNegRisk),
                any(),
                any(),
            )
        } returns Unit.right()

        // Act
        interactor(request = createRequest())

        // Assert
        assertThat(signedOrder.captured).isEqualTo(SIGNED_ORDER)
        assertThat(draft.captured).isEqualTo(DRAFT)
        assertThat(tokenId.captured).isEqualTo(ASSET_ID)
        assertThat(marketVersion.captured).isEqualTo(PolymarketMarketVersion.V1)
        assertThat(isNegRisk.captured).isFalse()
    }

    private fun createRequest(route: PredictionOrderSigningRoute = PredictionOrderSigningRoute.Owner) =
        PredictionSignRequest(
            addresses = ADDRESSES,
            quote = QUOTE,
            quoteRequest = QUOTE_REQUEST,
            isNegRisk = false,
            route = route,
        )

    private fun createPlaceableQuote(
        version: PolymarketMarketVersion,
        exchange: String?,
        signingDomainVersion: String?,
    ) = PredictionOrderQuote(
        status = PredictionQuoteStatus.FULL,
        side = PredictionOrderSide.BUY,
        shares = BigDecimal("97.95918"),
        notional = BigDecimal("72.00"),
        expectedExecutionAmount = BigDecimal("100.00000"),
        averagePrice = BigDecimal("0.720"),
        worstCasePrice = BigDecimal("0.735"),
        fees = PredictionOrderFees(market = BigDecimal.ZERO, builder = BigDecimal.ZERO, total = BigDecimal.ZERO),
        total = BigDecimal("72.00"),
        builderCode = "0x" + "00".repeat(n = 32),
        minOrderSize = BigDecimal.ONE,
        minOrderAmount = BigDecimal.ONE,
        tickSize = BigDecimal("0.001"),
        isLive = false,
        version = version,
        exchange = exchange,
        signingDomainVersion = signingDomainVersion,
    )

    internal data class ForeignDomainModel(
        val version: PolymarketMarketVersion,
        val exchange: String?,
        val signingDomainVersion: String?,
        val expected: PredictionOrderDraftError,
    )

    private fun verifyNothingValidated() {
        verify(exactly = 0) { validateOrder(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    private companion object {
        const val SALT_DRAWS = 64
        const val MAX_JS_SAFE_INTEGER = 9_007_199_254_740_991L

        const val ASSET_ID = "1116017998421700000000000000000000000000000000000000000000000000047"
        const val DEPOSIT_WALLET = "0x5A057dc6394196fBa51D84457DA3FB8FA241Fc20"
        const val MILLIS_THRESHOLD = 1_000_000_000_000L
        const val SESSION_KEY = "0x5e55000000000000000000000000000000000001"
        const val FOREIGN_EXCHANGE = "0x000000000000000000000000000000000000dEaD"

        val ADDRESSES: PolymarketAddresses = mockk(relaxed = true) {
            every { depositWalletAddress } returns DEPOSIT_WALLET
            every { ownerAddress } returns "0x4130efa9e628a991520be60f2e948a4f9be52fbc"
            every { userWalletId } returns UserWalletId("011")
        }

        val SIGNED_ORDER: PredictionSignedOrder = mockk(relaxed = true)

        val DRAFT = PredictionOrderDraft(
            tokenId = ASSET_ID,
            domain = PolymarketExchangeDomain.CTF,
            side = PredictionOrderSide.BUY,
            makerAmount = BigInteger("72000000"),
            takerAmount = BigInteger("97959184"),
            takerAmountQuantum = BigInteger.ONE,
            worstCasePrice = BigDecimal("0.735"),
            builderCode = "0x" + "00".repeat(n = 32),
        )

        val QUOTE = PredictionOrderQuote(
            status = PredictionQuoteStatus.FULL,
            side = PredictionOrderSide.BUY,
            shares = BigDecimal("97.95918"),
            notional = BigDecimal("72.00"),
            expectedExecutionAmount = BigDecimal("97.95918"),
            averagePrice = BigDecimal("0.720"),
            worstCasePrice = BigDecimal("0.735"),
            fees = PredictionOrderFees(market = BigDecimal.ZERO, builder = BigDecimal.ZERO, total = BigDecimal.ZERO),
            total = BigDecimal("72.00"),
            builderCode = "0x" + "00".repeat(n = 32),
            minOrderSize = BigDecimal.ONE,
            minOrderAmount = BigDecimal.ONE,
            tickSize = BigDecimal("0.001"),
            isLive = false,
            version = PolymarketMarketVersion.V1,
            exchange = null,
            signingDomainVersion = "2",
        )

        val QUOTE_REQUEST = PredictionOrderQuoteRequest(
            marketId = "market",
            assetId = ASSET_ID,
            side = PredictionOrderSide.BUY,
            amount = BigDecimal("72"),
            slippagePercent = BigDecimal("3"),
        )
    }
}