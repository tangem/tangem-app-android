package com.tangem.domain.polymarket.model

import java.math.BigDecimal
import java.math.BigInteger

sealed interface PredictionOrderValidationError : PolymarketError {

    data class NonPositiveLeg(val makerAmount: BigInteger, val takerAmount: BigInteger) :
        PredictionOrderValidationError

    data class LegsNotFromQuote(
        val signedMakerAmount: BigInteger,
        val signedTakerAmount: BigInteger,
    ) : PredictionOrderValidationError

    data class PriceOutOfRange(val worstCasePrice: BigDecimal) : PredictionOrderValidationError

    data class PriceWorseThanTolerated(val implied: BigDecimal, val tolerated: BigDecimal) :
        PredictionOrderValidationError

    data class TimestampNotInMillis(val timestampMillis: Long) : PredictionOrderValidationError

    data class TimestampInFuture(val timestampMillis: Long, val nowMillis: Long) : PredictionOrderValidationError

    data class WrongSignatureType(val signatureType: Int) : PredictionOrderValidationError

    data class MakerIsNotDepositWallet(val maker: String, val expected: String) : PredictionOrderValidationError

    data class MarketMismatch(val expectedTokenId: String, val expectedDomain: PolymarketExchangeDomain?) :
        PredictionOrderValidationError

    data class SignerIsNotMaker(val signer: String, val maker: String) : PredictionOrderValidationError

    data class SideMismatch(val signed: PredictionOrderSide, val quoted: PredictionOrderSide) :
        PredictionOrderValidationError

    data class MissingBuilderCode(val builder: String) : PredictionOrderValidationError

    data class BuilderCodeMismatch(val signed: String, val quoted: String) : PredictionOrderValidationError

    data class SignatureNotWrapped(val length: Int) : PredictionOrderValidationError

    data class QuoteSideMismatch(val quoted: PredictionOrderSide, val requested: PredictionOrderSide) :
        PredictionOrderValidationError

    data class EmptyLeg(val notional: BigDecimal, val shares: BigDecimal) : PredictionOrderValidationError

    data class GivesMoreThanRequested(val given: BigDecimal, val requested: BigDecimal) :
        PredictionOrderValidationError

    data class PriceAboveOne(val notional: BigDecimal, val shares: BigDecimal) : PredictionOrderValidationError

    data class PriceBeyondSlippage(
        val price: BigDecimal,
        val averagePrice: BigDecimal,
        val slippagePercent: BigDecimal,
    ) : PredictionOrderValidationError

    /**
     * @property expected the session key that should have signed, `null` on the owner route
     * @property found the session key the envelope names, `null` if there is none
     */
    data class SessionKeyMismatch(val expected: String?, val found: String?) : PredictionOrderValidationError
}