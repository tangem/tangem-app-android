package com.tangem.domain.polymarket

import arrow.core.Either
import com.tangem.domain.core.error.DataError
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketApprovalsBatch
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketClobAsset
import com.tangem.domain.polymarket.model.PolymarketCategory
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketClobMarketInfo
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsBatchingContext
import com.tangem.domain.polymarket.model.PolymarketL1Headers
import com.tangem.domain.polymarket.model.PolymarketSearchBatchFlow
import com.tangem.domain.polymarket.model.PolymarketSearchBatchingContext
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderState
import com.tangem.domain.polymarket.model.PredictionOrderStateError
import com.tangem.domain.polymarket.model.PredictionPriceError
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import java.math.BigDecimal
import java.math.BigInteger

@Suppress("TooManyFunctions")
interface PolymarketRepository {

    /**
     * Fetch the BFF-owned UI categories shown as Discovery feed tabs.
     */
    suspend fun getCategories(userWalletId: UserWalletId): Either<DataError, List<PolymarketCategory>>

    /**
     * Serve the Discovery feed as a paginated batch flow, page size [batchSize].
     *
     * A page that fails — or, for the very first page, comes back empty — is retried once silently before the
     * flow reports the failure, so a single hiccup doesn't surface as an error state (see the Discovery contract).
     */
    fun getEventsBatchFlow(
        userWalletId: UserWalletId,
        context: PolymarketEventsBatchingContext,
        batchSize: Int,
    ): PolymarketEventsBatchFlow

    /**
     * Serve full-text search over discoverable events as a paginated batch flow, page size [batchSize].
     *
     * Unlike the feed, an empty first page is a valid result — "nothing found" is an answer, not a failure —
     * and a failed page is not retried silently: a search-as-you-type user is better served by a fast error
     * (or the next keystroke) than by a hidden retry.
     */
    fun searchEventsBatchFlow(
        userWalletId: UserWalletId,
        context: PolymarketSearchBatchingContext,
        batchSize: Int,
    ): PolymarketSearchBatchFlow

    /**
     * Fetch the details of a single prediction event, carrying all of its markets
     * (unlike the feed, which carries only the top active ones).
     */
    suspend fun getEvent(userWalletId: UserWalletId, eventId: String): Either<PolymarketEventError, PolymarketEvent>

    /** A child event ID returns the main match; NOT_A_MATCH is NotFound without a generic-event fallback. */
    suspend fun getSoccerEvent(
        userWalletId: UserWalletId,
        sport: PolymarketMatchSport,
        eventId: String,
    ): Either<PolymarketEventError, PolymarketSoccerEvent>

    /**
     * Preview a fill-and-kill order against the live book (BFF `POST /orders/quote`). Places nothing.
     *
     * The result is only as good as the book at the moment it was served, so callers re-request it on a
     * timer rather than caching it.
     */
    suspend fun placeOrder(
        identity: PolymarketClobIdentity,
        signedOrder: PredictionSignedOrder,
    ): Either<PredictionPlaceOrderError, PredictionPlaceOrderResult>

    suspend fun getOrderQuote(
        userWalletId: UserWalletId,
        request: PredictionOrderQuoteRequest,
    ): Either<PredictionOrderQuoteError, PredictionOrderQuote>

    /**
     * One placed order as the book sees it (CLOB `GET /data/order/{id}`). Polled while a delayed order sits in
     * its matching window, so a transport failure is reported as such rather than folded into unknown.
     */
    suspend fun getOrder(
        identity: PolymarketClobIdentity,
        orderId: String,
    ): Either<PredictionOrderStateError, PredictionOrderState>

    suspend fun getClobMarketInfo(conditionId: String): Either<PredictionOrderQuoteError, PolymarketClobMarketInfo>

    /**
     * Best price on [side] of the asset's book (CLOB `GET /price`). Serves the empty order form, where
     * there is no amount to quote yet; callers poll it on a timer the way they poll [getOrderQuote].
     */
    suspend fun getPrice(assetId: String, side: PredictionOrderSide): Either<PredictionPriceError, BigDecimal>

    /**
     * Batch book-side prices, deduplicated and split to the CLOB request limit.
     * Every requested asset is present in a successful result; null means a missing quote or an empty book.
     * A rejected batch does not identify which market failed, so HTTP failures never imply all markets closed.
     * A malformed price or a failed request fails the whole snapshot; no partial result is returned.
     */
    suspend fun getPrices(
        assetIds: List<String>,
        side: PredictionOrderSide,
    ): Either<PredictionPriceError, Map<String, BigDecimal?>>

    /**
     * Read the owner's deposit-wallet address and onboarding status (BFF `GET /wallet`).
     * This is the endpoint the onboarding flow polls to observe progress.
     */
    suspend fun getWalletStatus(
        userWalletId: UserWalletId,
        ownerAddress: String,
    ): Either<PolymarketWalletError, PolymarketWalletState>

    /**
     * The same read, keyed by the Tangem wallet id. Serves a wallet whose owner address this device has never
     * derived — deriving it would open a card session, which a background refresh may not ask for.
     */
    suspend fun getWalletStatusByWalletId(walletId: String): Either<PolymarketWalletError, PolymarketWalletState>

    /**
     * Initiate deposit-wallet deployment (BFF `POST /wallet/deploy`). Gasless, unsigned; the client then
     * polls `GET /wallet`.
     *
     * [walletId] is the Tangem wallet id, sent exactly as stored — a correlation key that ties the deposit
     * wallet to the wallet across Tangem's applications, bound to the owner on first deploy. It is **not** an
     * input to any derivation: the BFF derives the deposit wallet from [ownerAddress] alone and cross-checks
     * the [depositWalletAddress] we send against it.
     */
    suspend fun deployWallet(
        ownerAddress: String,
        walletId: String,
        depositWalletAddress: String,
    ): Either<PolymarketWalletError, PolymarketWalletStatus>

    /**
     * Relay the fully-signed 17-approval [batch] (BFF `POST /wallet/approvals`). The deposit wallet must
     * be deployed first (otherwise the BFF responds 409).
     */
    suspend fun submitApprovals(
        userWalletId: UserWalletId,
        batch: PolymarketApprovalsBatch,
    ): Either<PolymarketWalletError, PolymarketWalletStatus>

    suspend fun getBuilderCode(walletId: String): Either<DataError, String>

    /**
     * Check whether Polymarket is geo-blocked for the caller's region (`GET polymarket.com/api/geoblock`).
     */
    suspend fun checkGeoblock(): Either<DataError, PolymarketGeoblock>

    /**
     * Fetch the relayer nonce for [ownerAddress] (`GET relayer-v2.polymarket.com/nonce?address=&type=WALLET`),
     * used as the `nonce` field of the approvals `Batch` signed during onboarding.
     */
    suspend fun getRelayerNonce(ownerAddress: String): Either<DataError, BigInteger>

    /**
     * Deterministically re-derive the CLOB L2 API credentials for the signer
     * (`GET clob.polymarket.com/auth/derive-api-key`). Idempotent; try this before [createApiCredentials].
     */
    suspend fun deriveApiCredentials(
        headers: PolymarketL1Headers,
    ): Either<PolymarketAuthError, PolymarketApiCredentials>

    /**
     * Create a fresh set of CLOB L2 API credentials (`POST clob.polymarket.com/auth/api-key`).
     */
    suspend fun createApiCredentials(
        headers: PolymarketL1Headers,
    ): Either<PolymarketAuthError, PolymarketApiCredentials>

    /**
     * Refresh the CLOB's cached collateral balance and allowance for the owner's deposit wallet
     * (`GET clob.polymarket.com/balance-allowance/update`) for [asset]. Authenticated with the L2 HMAC headers
     * derived from [credentials]; changes no on-chain or backend state.
     */
    suspend fun syncBalanceAllowance(
        ownerAddress: String,
        credentials: PolymarketApiCredentials,
        asset: PolymarketClobAsset,
    ): Either<PolymarketAuthError, Unit>

    /**
     * Read the CLOB's collateral balance and allowance of the owner's deposit wallet
     * (`GET clob.polymarket.com/balance-allowance`). Authenticated with the L2 HMAC headers derived from
     * [credentials]; reports the CLOB's cached view, which [syncBalanceAllowance] refreshes.
     */
    suspend fun getBalanceAllowance(
        ownerAddress: String,
        credentials: PolymarketApiCredentials,
    ): Either<PolymarketAuthError, PolymarketBalanceAllowance>
}