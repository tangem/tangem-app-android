package com.tangem.data.txhistory.type

import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyEnterCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyExitCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyInitTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyReactivateTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyWithdrawNativeCallData
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.type.TxType
import java.math.BigDecimal

/**
 * What the calls of the account's own yield module did, and which legs are what the module paid out. The account's
 * [reference] says which module it is and which pools it supplies to.
 */
internal class YieldRules(
    private val reference: Reference,
    private val coin: CryptoCurrency.Coin,
) {

    /** The pools count as payout sources only for an account that has a module, or in a call of the module */
    fun isYieldAccount(method: Method): Boolean =
        reference.yieldModule != null || method.known?.isYieldModuleCall == true

    /**
     * The calls of the account's yield module. What a deposit or a top-up supplied is what the account gave, what a
     * withdrawal brought is what the module paid out ([withdrawn]); the module is where the call went, except for a
     * top-up, see [supplyOf]. A call that only withdraws moves nothing else to the account, so whatever came in is its
     * payout even from a pool the [Reference] does not know.
     */
    fun typeOf(
        method: KnownMethod,
        callData: String?,
        callTo: String?,
        legs: List<Leg>,
        withdrawn: List<Leg>,
    ): TxType.Yield? = when (method) {
        KnownMethod.YIELD_ENTER,
        KnownMethod.YIELD_ENTER_NATIVE,
        KnownMethod.YIELD_TOP_UP,
        -> supplyOf(method = method, callData = callData, callTo = callTo, legs = legs)
        KnownMethod.YIELD_EXIT,
        KnownMethod.YIELD_WITHDRAW_NATIVE,
        KnownMethod.YIELD_EXIT_NATIVE,
        -> payoutCallOf(
            method = method,
            callData = callData,
            callTo = callTo,
            paidOut = withdrawn + legs.filter { !it.isOutgoing && !it.isFee() },
        )
        else -> moduleSetupOf(method, callData, callTo)
    }

    /**
     * A top-up is not called on the module: a relayer calls a contract of the service, and that one makes the module
     * take the funds. So where the call went says nothing of whose module it is, only the account's own one does.
     */
    private fun supplyOf(method: KnownMethod, callData: String?, callTo: String?, legs: List<Leg>): TxType.Yield? {
        val supplied = legs.filter { it.isOutgoing && !it.isFee() }.firstAssetOrNull()
        val module = callTo ?: reference.yieldModule

        return when (method) {
            KnownMethod.YIELD_ENTER -> callData?.let(EthereumYieldSupplyEnterCallData::decode)
                ?.tokenContractAddress
                ?.let { TxType.Yield.Deposit(tokenContract = it, amount = supplied, moduleAddress = module) }
            KnownMethod.YIELD_ENTER_NATIVE ->
                TxType.Yield.Deposit(tokenContract = null, amount = supplied, moduleAddress = module)
            KnownMethod.YIELD_TOP_UP -> TxType.Yield.TopUp(amount = supplied, moduleAddress = reference.yieldModule)
            else -> null
        }
    }

    private fun payoutCallOf(
        method: KnownMethod,
        callData: String?,
        callTo: String?,
        paidOut: List<Leg>,
    ): TxType.Yield? = when (method) {
        KnownMethod.YIELD_EXIT -> callData?.let(EthereumYieldSupplyExitCallData::decode)
            ?.tokenContractAddress
            ?.let { exitOf(paidOut, callTo, tokenContract = it) }
        KnownMethod.YIELD_WITHDRAW_NATIVE -> withdrawalOf(
            withdrawn = paidOut,
            module = callTo,
            tokenContract = null,
            requestedAmount = decodeWithdrawNative(callData),
        )
        KnownMethod.YIELD_EXIT_NATIVE -> exitOf(paidOut, callTo, tokenContract = null)
        else -> null
    }

    private fun moduleSetupOf(method: KnownMethod, callData: String?, callTo: String?): TxType.Yield? = when (method) {
        KnownMethod.YIELD_DEPLOY -> callTo?.let(TxType.Yield::DeployModule)
        KnownMethod.YIELD_INIT_TOKEN -> callData?.let(EthereumYieldSupplyInitTokenCallData::decode)
            ?.tokenContractAddress
            ?.let(TxType.Yield::InitToken)
        KnownMethod.YIELD_REACTIVATE_TOKEN -> callData?.let(EthereumYieldSupplyReactivateTokenCallData::decode)
            ?.tokenContractAddress
            ?.let(TxType.Yield::ReactivateToken)
        else -> null
    }

    /**
     * What the account's module paid out to the wallet. A payout is one asset, so the legs of the asset that came first
     * are summed and a leg of another is skipped; no amount only when nothing was paid.
     */
    private fun withdrawalOf(
        withdrawn: List<Leg>,
        module: String?,
        tokenContract: String?,
        requestedAmount: BigDecimal?,
    ): TxType.Yield.Withdraw = TxType.Yield.Withdraw(
        tokenContract = tokenContract,
        requestedAmount = requestedAmount,
        amount = withdrawn.firstAssetOrNull(),
        moduleAddress = module ?: reference.yieldModule,
    )

    /** The whole position back: what came in is the payout, the legs of the asset that came first, summed */
    private fun exitOf(paidOut: List<Leg>, module: String?, tokenContract: String?): TxType.Yield.Exit =
        TxType.Yield.Exit(
            tokenContract = tokenContract,
            amount = paidOut.firstAssetOrNull(),
            moduleAddress = module ?: reference.yieldModule,
        )

    private fun decodeWithdrawNative(callData: String?): BigDecimal? = callData
        ?.let { EthereumYieldSupplyWithdrawNativeCallData.decode(it, coin.network.toBlockchain()) }
        ?.amount
        ?.value

    /**
     * What the module sent. When the account got the funds and sent nothing on, the module paid out a withdrawal; when
     * the account sent something on, that is the transfer, and the withdrawal was the step that freed the funds for it.
     */
    fun sendOf(legs: List<Leg>, withdrawn: List<Leg>, module: String?): TxType? {
        val payout = payoutOf(withdrawn, module)
        val sentOn = legs.filterNot { it.isFee() }

        return if (payout == null || sentOn.isNotEmpty()) sentOn.toTransferOrNull() else payout
    }

    /**
     * The supply of an asset read from its legs, for a call whose input is not known: what the account gave, one asset,
     * went to its own module and nowhere else. Nothing but a supply sends an account's assets to its module, and a
     * top-up is made by the relayer, not by the account, so this is the deposit.
     */
    fun depositOf(given: List<Leg>): TxType.Yield.Deposit? {
        val module = reference.yieldModule ?: return null
        val isSuppliedToModule = given.all { it.isOutgoing && it.to.equals(module, ignoreCase = true) }
        val supplied = given.singleAsset()?.takeIf { isSuppliedToModule } ?: return null

        return TxType.Yield.Deposit(
            tokenContract = given.first().tokenContract,
            amount = supplied,
            moduleAddress = module,
        )
    }

    /** All that the module or its pool paid out in a call that was not a withdrawal, `null` when nothing was paid */
    fun payoutOf(withdrawn: List<Leg>, module: String?): TxType.Yield.Withdraw? {
        val first = withdrawn.firstOrNull() ?: return null

        return withdrawalOf(
            withdrawn = withdrawn,
            module = module,
            tokenContract = first.tokenContract,
            requestedAmount = null,
        )
    }

    /**
     * The module pays a coin itself, a token comes from the pool the module supplied it to. The pools are the
     * protocol's own contracts that anybody can call, so a pool paying an account that has no yield module is not a
     * yield withdrawal.
     */
    fun isPayout(leg: Leg, isYieldAccount: Boolean): Boolean =
        leg.from.equals(reference.yieldModule, ignoreCase = true) ||
            isYieldAccount && leg.from.lowercase() in reference.yieldPayoutSources

    private fun Leg.isFee(): Boolean = isFeeTo(reference.feeCollectors)
}