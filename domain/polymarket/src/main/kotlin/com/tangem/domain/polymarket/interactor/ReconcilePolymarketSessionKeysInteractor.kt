package com.tangem.domain.polymarket.interactor

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.right
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketSessionKeyRepository
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketSessionSigner
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.model.newestFor
import com.tangem.domain.polymarket.sessionkey.PolymarketDeviceIdProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessment
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessor
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyReconciliation
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeySnapshot
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradability
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.allowsTrading
import com.tangem.domain.polymarket.sessionkey.lists
import com.tangem.domain.polymarket.sessionkey.tradability
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import java.time.Clock

@Suppress("LongParameterList")
class ReconcilePolymarketSessionKeysInteractor(
    private val polymarketRepository: PolymarketRepository,
    private val sessionKeyRepository: PolymarketSessionKeyRepository,
    private val sessionKeyStore: PolymarketSessionKeyStore,
    private val deviceIdProvider: PolymarketDeviceIdProvider,
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase,
    private val clock: Clock,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
    ): Either<PolymarketWalletError, PolymarketSessionKeyOverview> = either {
        val wallet = polymarketRepository.getWalletStatusByWalletId(walletId = userWalletId.stringValue).bind()
        val localKeyAddress = guarded { sessionKeyStore.heldAddress(userWalletId) }
        val signersRead = readSigners(userWalletId)
        val signers = signersRead.signers
        val deviceId = guarded { deviceIdProvider.deviceId() }
        val assessment = PolymarketSessionKeyAssessor.assess(
            PolymarketSessionKeySnapshot(
                sessionKeys = wallet.sessionKeys,
                localKeyAddress = localKeyAddress,
                deviceId = deviceId,
                signers = signers,
                now = clock.instant(),
            ),
        )
        guarded {
            tradingStore.setReconciliation(userWalletId, assessment.reconciliation)
            syncOwnKeyReadiness(
                userWalletId = userWalletId,
                wallet = wallet,
                localKeyAddress = localKeyAddress,
                signers = signers,
                reconciliation = assessment.reconciliation,
            )
        }

        PolymarketSessionKeyOverview(
            wallet = wallet,
            localKeyAddress = localKeyAddress,
            deviceId = deviceId,
            assessment = assessment,
            isTradable = isTradable(userWalletId = userWalletId, wallet = wallet, localKeyAddress = localKeyAddress),
            isSignersReadFailed = signersRead.isFailed,
        )
    }

    private suspend fun isTradable(
        userWalletId: UserWalletId,
        wallet: PolymarketWalletState,
        localKeyAddress: String?,
    ): Boolean {
        localKeyAddress ?: return false
        val tradability = runSuspendCatching {
            tradingStore.tradability(
                userWalletId = userWalletId,
                sessionKeyAddress = localKeyAddress,
                clock = clock,
                readWallet = { wallet.right() },
            )
        }.getOrElse { error ->
            TangemLogger.e("Polymarket session key tradability could not be read", error)
            return false
        }
        return tradability is PolymarketSessionKeyTradability.Tradable
    }

    private suspend fun syncOwnKeyReadiness(
        userWalletId: UserWalletId,
        wallet: PolymarketWalletState,
        localKeyAddress: String?,
        signers: List<PolymarketSessionSigner>?,
        reconciliation: PolymarketSessionKeyReconciliation,
    ) {
        localKeyAddress ?: return
        val own = wallet.sessionKeys.newestFor(localKeyAddress)
        if (own == null || wallet.status != PolymarketWalletStatus.READY_TO_TRADE) {
            tradingStore.forgetReadyOnExchange(userWalletId, localKeyAddress)
            return
        }
        if (signers == null) {
            TangemLogger.i("Polymarket session signers are unread, dropping the readiness of ${own.address}")
            tradingStore.forgetReadyOnExchange(userWalletId, own.address)
            return
        }
        if (reconciliation.listsOnOtherTerms(own.address)) {
            TangemLogger.i("Polymarket lists the session key ${own.address} on other terms, dropping its readiness")
            tradingStore.forgetReadyOnExchange(userWalletId, own.address)
            return
        }
        if (!own.allowsTrading()) {
            tradingStore.forgetReadyOnExchange(userWalletId, own.address)
            return
        }
        val validUntil = own.validUntil ?: return
        if (signers.none { it.lists(own, now = clock.instant()) }) return
        if (tradingStore.isRefused(userWalletId, own.address)) return
        if (!tradingStore.isReadyOnExchange(userWalletId, own.address, validUntil)) {
            TangemLogger.i("Polymarket lists the session key ${own.address}, marking it ready")
            tradingStore.restoreReadyOnExchange(userWalletId, own.address, validUntil)
        }
    }

    private fun PolymarketSessionKeyReconciliation.listsOnOtherTerms(address: String): Boolean {
        val checked = this as? PolymarketSessionKeyReconciliation.Checked ?: return false
        return address.lowercase() in checked.listedSigners && address in checked.missingOnExchange
    }

    private suspend fun readSigners(userWalletId: UserWalletId): SignersRead {
        val owner = runSuspendCatching { ownerIdentity(userWalletId) }.getOrElse { error ->
            TangemLogger.e("Polymarket session signers could not be read, the owner identity failed", error)
            return SignersRead(signers = null, isFailed = true)
        } ?: return SignersRead(signers = null, isFailed = false)
        return sessionKeyRepository
            .getSessionSigners(owner)
            .fold(
                ifLeft = { error ->
                    TangemLogger.e("Polymarket session signers could not be read: $error")
                    SignersRead(signers = null, isFailed = true)
                },
                ifRight = { signers -> SignersRead(signers = signers, isFailed = false) },
            )
    }

    private data class SignersRead(val signers: List<PolymarketSessionSigner>?, val isFailed: Boolean)

    private suspend fun ownerIdentity(userWalletId: UserWalletId): PolymarketClobIdentity.Owner? {
        val addresses = deriveAddresses.stored(userWalletId) ?: return null
        val credentials = getApiCredentials(userWalletId) ?: return null
        return PolymarketClobIdentity.Owner(address = addresses.ownerAddress, credentials = credentials)
    }

    private suspend inline fun <T> Raise<PolymarketWalletError>.guarded(crossinline block: suspend () -> T): T =
        runSuspendCatching { block() }.getOrElse { error ->
            TangemLogger.e("Polymarket session keys could not be reconciled", error)
            raise(PolymarketWalletError.Unexpected(httpCode = null, detail = error.message))
        }
}

/**
 * @property localKeyAddress the key this device holds for the wallet, `null` if there is none
 */
data class PolymarketSessionKeyOverview(
    val wallet: PolymarketWalletState,
    val localKeyAddress: String?,
    val deviceId: String,
    val assessment: PolymarketSessionKeyAssessment,
    val isTradable: Boolean,
    val isSignersReadFailed: Boolean,
)