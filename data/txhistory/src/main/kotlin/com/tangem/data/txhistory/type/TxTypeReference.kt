package com.tangem.data.txhistory.type

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.txhistory.repository.NetworkReserveProvider
import com.tangem.domain.yield.supply.YIELD_SUPPLY_ADDRESSES
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal

/**
 * What the rules need to know of an account that no transaction says.
 *
 * @property yieldModule the account's own yield module, lower case; `null` when it has none or it is not known
 * @property yieldPayoutSources the protocol addresses a yield withdrawal is paid out from, lower case: the module pays
 * a native coin itself, a token comes from the pool (the aToken, the vault) the module supplied it to. They count only
 * for an account that has a module, or in a call of the module: anybody can use the pools without it
 * @property gaslessFeeCollectors the addresses that collect the fee of a gasless call, lower case
 * @property refundReceivers the relayer a Safe refunds, lower case: it is paid in whatever call the Safe made. Empty
 * for an account that is no Safe
 * @property reserve what the XRP Ledger holds back on an account to keep it alive, in whole XRP; `null` when it is not
 * known and for every other network
 */
internal class Reference(
    val yieldModule: String?,
    val gaslessFeeCollectors: Set<String>,
    val refundReceivers: Set<String>,
    val reserve: BigDecimal? = null,
    val yieldPayoutSources: Set<String> = emptySet(),
) {

    /** Everywhere the fee of the account's transactions may go */
    val feeCollectors: Set<String> = gaslessFeeCollectors + refundReceivers

    companion object {

        /** For a network whose rules read nothing of it */
        val NONE = Reference(yieldModule = null, gaslessFeeCollectors = emptySet(), refundReceivers = emptySet())
    }
}

/**
 * Reads the [Reference] of the account of [context], and only what the rules of its network read:
 * - an Ethereum network: the account's own yield module and the addresses that collect the fee of a gasless call; the
 *   Safe of a joint account adds the relayer it refunds;
 * - Tron: the addresses that collect the fee of a gasless call, its own among them;
 * - the XRP Ledger: the reserve the network holds back on an account;
 * - any other network (the UTXO chains, Solana): nothing, and nothing is asked for.
 */
internal class ReferenceLoader(
    private val context: TxTypeContext,
    private val gaslessTransactionRepository: GaslessTransactionRepository,
    private val jointRefundReceiverProvider: JointRefundReceiverProvider,
    private val yieldModuleAddressProvider: YieldModuleAddressProvider,
    private val networkReserveProvider: NetworkReserveProvider,
) {

    private val blockchain = context.coin.network.toBlockchain()

    private val isEvm = blockchain.isEvm()

    private val isTron = blockchain == Blockchain.Tron || blockchain == Blockchain.TronTestnet

    private val isXrp = blockchain == Blockchain.XRP

    /** `false` for a network whose rules read nothing of the [Reference]: there is nothing to load for it */
    val isNeeded: Boolean = isEvm || isTron || isXrp

    suspend fun load(): Reference = when {
        isEvm -> Reference(
            yieldModule = loadYieldModule(),
            gaslessFeeCollectors = loadGaslessFeeCollectors(),
            refundReceivers = if (context.coin.isJoint) loadRefundReceivers() else emptySet(),
            yieldPayoutSources = YIELD_SUPPLY_ADDRESSES,
        )
        isTron -> Reference(
            yieldModule = null,
            gaslessFeeCollectors = loadGaslessFeeCollectors(),
            refundReceivers = emptySet(),
        )
        isXrp -> Reference(
            yieldModule = null,
            gaslessFeeCollectors = emptySet(),
            refundReceivers = emptySet(),
            reserve = loadReserve(),
        )
        else -> Reference.NONE
    }

    private suspend fun loadGaslessFeeCollectors(): Set<String> =
        gaslessTransactionRepository.getGaslessFeeAddresses().mapTo(hashSetOf(), String::lowercase)

    /** The reserve is the node's setting: its absence, a node that did not answer, does not hold the rules back */
    private suspend fun loadReserve(): BigDecimal? = runSuspendCatching {
        networkReserveProvider.reserveOf(context.userWalletId, context.coin.network)
    }
        .onFailure { TangemLogger.e("The reserve of the network is unavailable for the transaction types", it) }
        .getOrNull()

    /** The backend names the relayer; one that did not answer does not hold the other rules back */
    private suspend fun loadRefundReceivers(): Set<String> = runSuspendCatching {
        setOf(jointRefundReceiverProvider.refundReceiver().lowercase())
    }
        .onFailure { TangemLogger.e("The refund receiver is unavailable for the transaction types", it) }
        .getOrDefault(emptySet())

    /**
     * The module is the account's own, one per wallet and network, found through the wallet manager of the network.
     * Its absence, a module not deployed yet or a node that did not answer, does not hold the other rules back.
     */
    private suspend fun loadYieldModule(): String? = runSuspendCatching {
        yieldModuleAddressProvider.getOrFetch(context.userWalletId, context.coin.network)
    }
        .onFailure { TangemLogger.e("The yield module address is unavailable for the transaction types", it) }
        .getOrNull()
        ?.lowercase()
}