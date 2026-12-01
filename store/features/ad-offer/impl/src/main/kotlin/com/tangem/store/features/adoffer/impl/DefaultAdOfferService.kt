package com.tangem.store.features.adoffer.impl

import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.store.features.adoffer.api.AdOfferFeatureToggles
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

internal sealed interface AdOfferState {
    data object Idle : AdOfferState
    data object Resolving : AdOfferState
    data class Loading(val key: AdOfferKey) : AdOfferState
    data class Ready(val offer: AdOffer) : AdOfferState
    data class Shown(val key: AdOfferKey) : AdOfferState
}

@Singleton
internal class DefaultAdOfferService @Inject constructor(
    private val featureToggles: AdOfferFeatureToggles,
    private val keyStore: AdOfferKeyStore,
    private val loader: AdOfferLoader,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val appCoroutineScope: AppCoroutineScope,
) : AdOfferService {

    val state: StateFlow<AdOfferState>
        field = MutableStateFlow<AdOfferState>(AdOfferState.Idle)

    // Keys come from AppsFlyer and link threads; one consumer keeps the disk writes in arrival order and is
    // the only one touching the fields below
    private val events = Channel<Event>(Channel.UNLIMITED)
    private val isStarted = AtomicBoolean(false)

    private var hasWallets = false
    private var hasShownOffer = false
    private val takenKeys = mutableSetOf<AdOfferKey>()
    private var loadJob: Job? = null

    override fun start() {
        if (!featureToggles.isAdLinkOfferEnabled || !isStarted.compareAndSet(false, true)) return

        state.value = AdOfferState.Resolving
        appCoroutineScope.launch { processEvents() }
    }

    fun receive(key: AdOfferKey) {
        events.trySend(Event.KeyReceived(key))
    }

    fun claim(key: AdOfferKey): Boolean {
        val previous = state.getAndUpdate { current ->
            if (current is AdOfferState.Ready && current.offer.key == key) AdOfferState.Shown(key) else current
        }
        val isClaimed = previous is AdOfferState.Ready && previous.offer.key == key
        if (isClaimed) events.trySend(Event.OfferShown(key))
        return isClaimed
    }

    private suspend fun processEvents() = coroutineScope {
        val walletPresence = userWalletsListRepository.userWallets
            .filterNotNull()
            .map { wallets -> wallets.isNotEmpty() }
            .distinctUntilChanged()

        hasWallets = walletPresence.first()
        val queuedKey = takeLatestQueuedKey()
        when {
            hasWallets -> dropKeyForWalletOwner()
            queuedKey != null -> onKeyReceived(queuedKey)
            else -> loadStoredKey()
        }

        merge(walletPresence.map(Event::WalletPresenceChanged), events.receiveAsFlow()).collect { event ->
            when (event) {
                is Event.WalletPresenceChanged -> onWalletPresenceChanged(event.hasWallets)
                is Event.KeyReceived -> onKeyReceived(event.key)
                is Event.OfferLoaded -> onOfferLoaded(event.key, event.result)
                is Event.OfferShown -> onOfferShown(event.key)
            }
        }
    }

    // Only keys can be queued before the first wallets check; the latest one replaces the stored key
    private fun takeLatestQueuedKey(): AdOfferKey? {
        var key: AdOfferKey? = null
        while (true) {
            val event = events.tryReceive().getOrNull() ?: return key
            if (event is Event.KeyReceived) key = event.key
        }
    }

    private suspend fun onWalletPresenceChanged(arePresent: Boolean) {
        if (arePresent == hasWallets) return

        hasWallets = arePresent
        if (arePresent) {
            TangemLogger.i("Dropping the ad offer: the user added a wallet")
            dropKeyForWalletOwner()
        }
    }

    private suspend fun dropKeyForWalletOwner() {
        loadJob?.cancel()
        state.value = AdOfferState.Idle
        keyStore.clear()
    }

    private suspend fun CoroutineScope.loadStoredKey() {
        val storedKey = keyStore.get()
        if (storedKey == null) {
            state.value = AdOfferState.Idle
        } else {
            takenKeys += storedKey
            loadUnlessShown(storedKey)
        }
    }

    private suspend fun CoroutineScope.onKeyReceived(key: AdOfferKey) {
        when {
            hasWallets -> TangemLogger.i("Ignoring ad offer key ${key.value}: the user has a wallet")
            takenKeys.add(key) -> {
                TangemLogger.i("Ad offer key received: ${key.value}")
                keyStore.save(key)
                loadUnlessShown(key)
            }
        }
    }

    // Shown covers a claim whose event is still queued; hasShownOffer outlives the reset by a wallet
    private fun CoroutineScope.loadUnlessShown(key: AdOfferKey) {
        val previous = state.getAndUpdate { current ->
            if (hasShownOffer || current is AdOfferState.Shown) current else AdOfferState.Loading(key)
        }
        if (hasShownOffer || previous is AdOfferState.Shown) {
            TangemLogger.i("Ad offer key ${key.value} is kept for the next launch: an offer was already shown")
            return
        }

        loadJob?.cancel()
        loadJob = launch { events.send(Event.OfferLoaded(key, loader.load(key))) }
    }

    private suspend fun onOfferLoaded(key: AdOfferKey, result: AdOfferLoadResult) {
        val loading = AdOfferState.Loading(key)
        when (result) {
            is AdOfferLoadResult.Loaded -> if (state.compareAndSet(loading, AdOfferState.Ready(result.offer))) {
                TangemLogger.i("Ad offer ${key.value} is ready")
            }
            AdOfferLoadResult.RetryNextLaunch -> state.compareAndSet(loading, AdOfferState.Idle)
            AdOfferLoadResult.Unavailable -> {
                state.compareAndSet(loading, AdOfferState.Idle)
                keyStore.remove(key)
            }
        }
    }

    private suspend fun onOfferShown(key: AdOfferKey) {
        TangemLogger.i("Ad offer ${key.value} is shown")
        hasShownOffer = true
        keyStore.remove(key)
    }

    private sealed interface Event {
        data class WalletPresenceChanged(val hasWallets: Boolean) : Event
        data class KeyReceived(val key: AdOfferKey) : Event
        data class OfferLoaded(val key: AdOfferKey, val result: AdOfferLoadResult) : Event
        data class OfferShown(val key: AdOfferKey) : Event
    }
}