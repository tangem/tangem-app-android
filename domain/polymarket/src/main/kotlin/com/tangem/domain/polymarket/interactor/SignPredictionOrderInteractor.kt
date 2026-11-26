package com.tangem.domain.polymarket.interactor

import arrow.core.Either
import arrow.core.raise.either
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
import com.tangem.domain.polymarket.signing.PredictionOrderPayload
import com.tangem.domain.polymarket.usecase.BuildPredictionOrderDraftUseCase
import com.tangem.domain.polymarket.usecase.PredictionOrderQuoteVerifier
import com.tangem.domain.polymarket.usecase.ValidatePredictionOrderUseCase
import java.security.SecureRandom

class SignPredictionOrderInteractor(
    private val buildDraft: BuildPredictionOrderDraftUseCase,
    private val validateOrder: ValidatePredictionOrderUseCase,
    private val signer: PolymarketTypedDataSigner,
) {

    suspend operator fun invoke(
        request: PredictionSignRequest,
    ): Either<PredictionOrderFailure, PredictionSignedOrder> = either {
        val addresses = request.addresses

        PredictionOrderQuoteVerifier.verify(quote = request.quote, request = request.quoteRequest)
            .mapLeft(PredictionOrderFailure::Invalid)
            .bind()

        val draft = buildDraft(
            quote = request.quote,
            assetId = request.assetId,
            isNegRisk = request.isNegRisk,
            side = request.side,
        )
            .mapLeft(PredictionOrderFailure::Draft)
            .bind()

        val payload = PredictionOrderPayload(
            draft = draft,
            depositWalletAddress = addresses.depositWalletAddress,
            salt = newSalt(),
            timestampMillis = System.currentTimeMillis(),
        )
        val signedOrder = when (val route = request.route) {
            PredictionOrderSigningRoute.Owner -> signer.signOrder(
                userWalletId = addresses.userWalletId,
                payload = payload,
            )
            is PredictionOrderSigningRoute.Session -> signer.signOrderWithSessionKey(
                userWalletId = addresses.userWalletId,
                sessionKeyAddress = route.identity.address,
                payload = payload,
            )
        }
            .mapLeft(PredictionOrderFailure::Signing)
            .bind()

        validateOrder(
            signedOrder = signedOrder,
            draft = draft,
            depositWalletAddress = addresses.depositWalletAddress,
            marketTokenId = request.assetId,
            marketVersion = request.quote.version,
            isNegRisk = request.isNegRisk,
            nowMillis = System.currentTimeMillis(),
            route = request.route,
        )
            .mapLeft(PredictionOrderFailure::Invalid)
            .bind()

        signedOrder
    }

    private fun newSalt(): Long = random.nextLong() and SALT_MASK

    private companion object {
        const val SALT_BITS = 52
        const val SALT_MASK = (1L shl SALT_BITS) - 1

        val random = SecureRandom()
    }
}

/**
 * @property closesAtMillis the moment, by the backend's clock, from which the order may be neither signed nor sent.
 *  Set for a crypto Up/Down window: its market goes on accepting orders after the window has ended
 */
data class PredictionSignRequest(
    val addresses: PolymarketAddresses,
    val quote: PredictionOrderQuote,
    val quoteRequest: PredictionOrderQuoteRequest,
    val assetId: String,
    val side: PredictionOrderSide,
    val isNegRisk: Boolean,
    val route: PredictionOrderSigningRoute = PredictionOrderSigningRoute.Owner,
    val closesAtMillis: Long? = null,
)