package com.tangem.domain.polymarket.flow

import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PredictionBalancePollingConfig
import com.tangem.domain.polymarket.usecase.ReconcilePredictionDepositsUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import kotlin.time.Duration.Companion.seconds

class DefaultPredictionFundingWindow(
    private val predictionAccountStatusSupplier: PredictionAccountStatusSupplier,
    private val reconcileDeposits: ReconcilePredictionDepositsUseCase,
    private val config: PredictionBalancePollingConfig,
    private val appScope: AppCoroutineScope,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
) : PredictionFundingWindow {

    private val states = MutableStateFlow<Map<UserWalletId, State>>(emptyMap())

    override fun open(userWalletId: UserWalletId) {
        open(userWalletId = userWalletId, isDeposit = false)
    }

    override fun openForDeposit(userWalletId: UserWalletId) {
        open(userWalletId = userWalletId, isDeposit = true)
    }

    private fun open(userWalletId: UserWalletId, isDeposit: Boolean) {
        val sentAt = currentTimeMillis()
        val updated = states.updateAndGet { current ->
            val sent = State.Sent(
                sentAt = sentAt,
                balanceAtOpen = null,
                isDeposit = isDeposit || current[userWalletId]?.isDeposit == true,
            )
            current + (userWalletId to sent)
        }
        val sent = updated.getValue(userWalletId) as State.Sent
        appScope.launch { snapshotBalance(userWalletId = userWalletId, sent = sent) }
    }

    override fun isOpen(userWalletId: UserWalletId): Flow<Boolean> {
        return states.map { it[userWalletId] is State.Counting }.distinctUntilChanged()
    }

    override fun isAwaitingFunds(userWalletId: UserWalletId): Flow<Boolean> {
        return states.map { (it[userWalletId] as? State.Counting)?.isDeposit == true }.distinctUntilChanged()
    }

    override suspend fun watch(userWalletId: UserWalletId) {
        states.map { it[userWalletId] }
            .distinctUntilChanged()
            .collectLatest { state ->
                when (state) {
                    null -> Unit
                    is State.Sent -> startCountdown(userWalletId = userWalletId, sent = state)
                    is State.Counting -> closeWhenSettled(userWalletId = userWalletId, counting = state)
                }
            }
    }

    private suspend fun snapshotBalance(userWalletId: UserWalletId, sent: State.Sent) {
        val balance = withTimeoutOrNull(BALANCE_SNAPSHOT_TIMEOUT) {
            activeBalances(userWalletId = userWalletId).first()
        } ?: return

        states.update {
            if (it[userWalletId] == sent) it + (userWalletId to sent.copy(balanceAtOpen = balance)) else it
        }
    }

    private fun startCountdown(userWalletId: UserWalletId, sent: State.Sent) {
        val now = currentTimeMillis()
        val deadline = minOf(
            now + config.fundingWindow.inWholeMilliseconds,
            sent.sentAt + config.fundingWindowMaxAge.inWholeMilliseconds,
        )
        val counting = State.Counting(
            deadline = deadline,
            balanceAtOpen = sent.balanceAtOpen,
            isDeposit = sent.isDeposit,
        )
        val previous = states.getAndUpdate { current ->
            when {
                current[userWalletId] != sent -> current
                deadline <= now -> current - userWalletId
                else -> current + (userWalletId to counting)
            }
        }
        if (previous[userWalletId] == sent && deadline <= now) onClosed(userWalletId = userWalletId, state = sent)
    }

    private suspend fun closeWhenSettled(userWalletId: UserWalletId, counting: State.Counting) {
        val remainingMillis = (counting.deadline - currentTimeMillis())
            .coerceIn(0, config.fundingWindow.inWholeMilliseconds)

        withTimeoutOrNull(remainingMillis) {
            awaitBalanceChange(userWalletId = userWalletId, balanceAtOpen = counting.balanceAtOpen)
        }

        val previous = states.getAndUpdate { if (it[userWalletId] == counting) it - userWalletId else it }
        if (previous[userWalletId] == counting) onClosed(userWalletId = userWalletId, state = counting)
    }

    private fun onClosed(userWalletId: UserWalletId, state: State) {
        if (state.isDeposit) appScope.launch { reconcileDeposits(userWalletId = userWalletId) }
    }

    private suspend fun awaitBalanceChange(userWalletId: UserWalletId, balanceAtOpen: BigDecimal?) {
        val balances = activeBalances(userWalletId = userWalletId)
        val baseline = balanceAtOpen ?: balances.first()

        balances.first { it.compareTo(baseline) != 0 }
    }

    private fun activeBalances(userWalletId: UserWalletId): Flow<BigDecimal> {
        return predictionAccountStatusSupplier(userWalletId = userWalletId)
            .filterIsInstance<PredictionAccountStatusValue.Active>()
            .map { it.balance }
    }

    private sealed interface State {
        val balanceAtOpen: BigDecimal?
        val isDeposit: Boolean

        data class Sent(
            val sentAt: Long,
            override val balanceAtOpen: BigDecimal?,
            override val isDeposit: Boolean,
        ) : State

        data class Counting(
            val deadline: Long,
            override val balanceAtOpen: BigDecimal?,
            override val isDeposit: Boolean,
        ) : State
    }

    private companion object {
        val BALANCE_SNAPSHOT_TIMEOUT = 2.seconds
    }
}