package com.tangem.data.txhistory.type

import com.tangem.blockchain.blockchains.ethereum.EthereumUtils
import com.tangem.blockchain.blockchains.ethereum.gasless.GaslessExecuteCall
import com.tangem.blockchain.blockchains.ethereum.multicall.MulticallDecoder
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.ApprovalERC20TokenCallData
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.blockchain.blockchains.tron.tokenmethods.TronApprovalTokenCallData
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.extensions.formatHex
import com.tangem.blockchain.extensions.hexToBytesOrNull
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplySendCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyUpgradeToAndCallCallData
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.data.txhistory.blockbook.converter.recipient
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeRefund
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.SafeExecTransactionDecoder
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import java.math.BigDecimal

/**
 * The rules of the networks where a transaction calls a contract by a selector: the Ethereum networks, and the smart
 * contracts of Tron, which speak the same ABI. They say what a selector stands for, how a swap, an approval or a yield
 * call is read and who pays the fee, for one account: they read the coin and the address the transaction was loaded
 * for. What a provider's records look like is read by its own rules ([EtherscanRules], [BlockBookRules]), which hand
 * over what these need. The UTXO chains and Solana have no such calls and do not use them.
 */
internal open class ContractCallRules(
    private val reference: Reference,
    protected val context: TxTypeContext,
    private val currencies: CurrencyResolver,
) {

    protected val coin = context.coin

    private val yieldRules = YieldRules(reference, coin)

    protected val address = context.address

    private val feeCollectors: Set<String> = reference.feeCollectors

    /**
     * Whether a call that has no name may be taken for a swap by its legs alone. It may when the provider names no
     * method at all (BlockBook); for a provider that does (Etherscan) no name means an unverified contract, and
     * what it moved is no proof of a swap.
     */
    protected open val isSwapReadWithoutName: Boolean = false

    protected fun coinAmount(value: BigDecimal): TxAmount = TxAmount(currency = coin, value = value)

    /**
     * A transaction is a call when it is not a plain transfer; the method of a plain transfer is not looked for.
     * What the call means is decided by its selector, see [KnownMethod]. The name is only what the call is called
     * by: the one the provider gives, which Etherscan knows for a verified contract only.
     *
     * A selector alone does not make a call: Etherscan also reports the first four bytes of a memo as one, so a
     * transfer that carries a payment and nothing a contract did stays a transfer. A call is what has a name, a
     * contract creation, a selector the app knows, or calldata that is a selector and whole 32-byte words, which
     * text almost never is (the paid `mint` of an unverified contract is one). The shape counts only in a call the
     * account signed: what someone else sends to the account's address is a message to it, whatever it looks like.
     * Failing those, it is the work left behind: a failure (only code can revert), no coin moved, or token or
     * internal transfers.
     *
     * @param call `null` when the account neither signed the transaction nor is its recipient
     */
    protected fun isContractInteraction(selector: String?, call: CallShape?): Boolean {
        if (call == null) return selector != null
        if (call.to == null || call.hasName) return true
        if (selector == null) return false

        val isKnownSelector = KnownMethod.of(selector.toSelectorKey()) != null
        val isContractWork = call.isFailed || call.isValueZero || call.hasTransfers
        return isKnownSelector || call.isOutgoing && call.callData.isAbiEncoded() || isContractWork
    }

    protected fun methodOf(selector: String?, functionName: String?, callData: String?): Method {
        val wrappedYieldCall = callData?.let(::decodeYieldCallInsideUpgrade)
        val effectiveSelector = (wrappedYieldCall?.methodId ?: selector)?.toSelectorKey()

        return Method(
            selector = selector,
            known = KnownMethod.of(effectiveSelector),
            name = functionName?.substringBefore(FUNCTION_ARGUMENTS_START),
            callData = wrappedYieldCall?.dataHex ?: callData,
        )
    }

    /**
     * @param callTo where the call went, `null` for a creation of a contract or no call
     * @param tokens the tokens the transaction's own records name
     * @param plainTransfer the coin the call itself sent, whatever happened to it: what a transfer that failed or sent
     * nothing is made of, as it has no legs
     */
    protected fun typeOf(
        legs: List<Leg>,
        method: Method?,
        callTo: String?,
        tokens: List<SdkToken>,
        plainTransfer: Leg?,
    ): TxType {
        if (isRefundOnly(legs)) return TxType.FeePayment
        if (method == null) {
            return transferOf(legs, plainTransfer) ?: TxType.ContractCall(methodId = null, methodName = null)
        }

        val isYieldAccount = yieldRules.isYieldAccount(method)
        val (withdrawn, own) = legs.partition { yieldRules.isPayout(it, isYieldAccount) }
        val type = typeOfMethod(
            legs = own,
            withdrawn = withdrawn,
            method = method,
            callTo = callTo,
            tokens = tokens,
            plainTransfer = plainTransfer,
        ) ?: swapByLegs(own, method, feeCollectors).takeIf { method.canBeSwap(isNameOptional = isSwapReadWithoutName) }
            ?: TxType.ContractCall(methodId = method.selector, methodName = method.name, transfer = movedBy(own))
        val module = callTo.takeIf { method.known == KnownMethod.YIELD_SEND }
        val isAccountActing = own.any { it.isOutgoing }

        return type.withYieldWithdrawal(yieldRules.payoutOf(withdrawn, module).takeIf { isAccountActing })
    }

    @Suppress("CyclomaticComplexMethod", "LongParameterList")
    private fun typeOfMethod(
        legs: List<Leg>,
        withdrawn: List<Leg>,
        method: Method,
        callTo: String?,
        tokens: List<SdkToken>,
        plainTransfer: Leg?,
    ): TxType? {
        val callData = method.callData

        return when (method.known) {
            null -> null
            KnownMethod.TRANSFER ->
                transferOf(legs, plainTransfer = null) ?: transferByCallData(
                    callData = callData,
                    callTo = callTo,
                    tokens = tokens,
                    call = plainTransfer,
                )
            KnownMethod.APPROVE -> decodeApprove(callData, callTo, tokens)
            KnownMethod.SWAP -> swapOf(legs)
            KnownMethod.STAKE -> stakeOf(legs, callTo, feeCollectors)
            KnownMethod.UNSTAKE -> TxType.Staking.Unstake(amount = null, validatorAddress = callTo)
            KnownMethod.WITHDRAW_STAKE -> TxType.Staking.Withdraw(movedAmount(legs, isOutgoing = false), callTo)
            KnownMethod.ENTER_EXIT_QUEUE,
            KnownMethod.CLAIM_EXITED_ASSETS,
            -> vaultCallOf(method.known, legs, callTo)
            KnownMethod.MULTICALL -> multicallOf(callData, legs, callTo)
            KnownMethod.CLAIM_STAKING_REWARDS -> TxType.Staking.ClaimRewards(movedAmount(legs, isOutgoing = false))
            KnownMethod.RESTAKE -> TxType.Staking.Restake(amount = null, validatorAddress = callTo)
            KnownMethod.CLAIM_MERKL_REWARDS -> TxType.IncentiveClaim(movedAmount(legs, isOutgoing = false))
            KnownMethod.GASLESS -> gaslessOf(
                method = method,
                legs = legs,
                withdrawn = withdrawn,
                tokens = tokens,
            )
            KnownMethod.SAFE_EXECUTION -> decodeJointTransfer(callData, callTo, tokens)
            KnownMethod.YIELD_SEND -> yieldRules.sendOf(legs, withdrawn, callTo)
                ?: yieldSendByCallData(
                    callData = callData,
                    tokens = tokens,
                    call = plainTransfer,
                    moved = legs + withdrawn,
                )
            else -> yieldRules.typeOf(
                method = method.known,
                callData = callData,
                callTo = callTo,
                legs = legs,
                withdrawn = withdrawn,
            )
        }
    }

    /**
     * `multicall(bytes[])` only batches calls, so it is named after them: when every call inside it does the same
     * staking thing, that is what the multicall did. A batch of anything else, or of different things, stays a
     * contract call: the selector is shared by routers, position managers and the like.
     */
    private fun multicallOf(callData: String?, legs: List<Leg>, callTo: String?): TxType.Staking? {
        val vaultCalls = callData?.let(MulticallDecoder::innerSelectors)
            ?.map { selector -> KnownMethod.of(selector)?.takeIf { it in VAULT_CALLS } }
            ?: return null
        val first = vaultCalls.firstOrNull() ?: return null

        return vaultCallOf(first, legs, callTo).takeIf { vaultCalls.all { selected -> selected == first } }
    }

    /**
     * The staking action a call of a StakeWise vault stands for: the vault is who the stake is with, the call that
     * takes the exited assets back brings them in, and the one that starts the exit moves nothing.
     */
    private fun vaultCallOf(method: KnownMethod, legs: List<Leg>, vault: String?): TxType.Staking =
        if (method == KnownMethod.ENTER_EXIT_QUEUE) {
            TxType.Staking.Unstake(amount = null, validatorAddress = vault)
        } else {
            TxType.Staking.Withdraw(movedAmount(legs, isOutgoing = false), vault)
        }

    /**
     * What the account gave to a pool or took from it: the legs of that direction, a gasless fee left out, when they
     * are of one asset; `null` when nothing moved that way or several assets did.
     */
    private fun movedAmount(legs: List<Leg>, isOutgoing: Boolean): TxAmount? =
        legs.filter { it.isOutgoing == isOutgoing && !it.isFee() }.singleAsset()

    /** What a call moved for the account, the fee of a gasless call left out, as a transfer if it is of one asset */
    private fun movedBy(legs: List<Leg>): TxType.Transfer? = legs.filterNot { it.isFee() }.toTransferOrNull()

    /**
     * A transfer of a token that moved nothing (it failed, or sent zero) has no leg, but its calldata says what it
     * asked for: the recipient and the amount, in the token the call went to. It is the account's when it sent the call
     * ([call], as it was sent) or when the call was to pay it; a call between others is not.
     */
    private fun transferByCallData(
        callData: String?,
        callTo: String?,
        tokens: List<SdkToken>,
        call: Leg?,
    ): TxType.Transfer? {
        val data = callData?.removePrefix(HEX_PREFIX)?.hexToBytesOrNull() ?: return null
        val transfer = TransferERC20TokenCallData(compiledData = data) ?: return null

        return askedTransferOf(
            tokenContract = callTo,
            destination = transfer.destination,
            rawAmount = transfer.amount.value,
            tokens = tokens,
            call = call,
        )
    }

    /** A `send` of the yield module that moved nothing, read like a failed token transfer: `send(token, to, amount)` */
    private fun yieldSendByCallData(
        callData: String?,
        tokens: List<SdkToken>,
        call: Leg?,
        moved: List<Leg>,
    ): TxType.Transfer? {
        if (moved.isNotEmpty()) return null

        val send = callData?.let(EthereumYieldSupplySendCallData::decode) ?: return null

        return askedTransferOf(
            tokenContract = send.tokenContractAddress,
            destination = send.destinationAddress,
            rawAmount = send.amount.value,
            tokens = tokens,
            call = call,
        )
    }

    /**
     * What a call asked to move, in the token it names; `null` when the token is not known, or the call is not the
     * account's: it did not send it and it is not the one to be paid.
     */
    private fun askedTransferOf(
        tokenContract: String?,
        destination: String,
        rawAmount: BigDecimal?,
        tokens: List<SdkToken>,
        call: Leg?,
    ): TxType.Transfer? {
        val sender = call ?: return null
        val isOwnRecipient = destination.equals(address, ignoreCase = true)
        if (!sender.isOutgoing && !isOwnRecipient) return null

        val token = currencies.tokenAt(tokenContract ?: return null, tokens) ?: return null
        val amount = rawAmount?.movePointLeft(token.decimals) ?: return null
        val counterparty = if (sender.isOutgoing) destination else sender.from

        return netTransfer(token, listOf(Movement(amount, sender.isOutgoing, counterparty)))
    }

    private fun decodeApprove(callData: String?, callTo: String?, tokens: List<SdkToken>): TxType.Approve? {
        val (spender, rawAmount) = decodeApproval(callData) ?: return null
        val tokenContract = callTo ?: return null

        return TxType.Approve(
            spender = spender,
            tokenContract = tokenContract,
            allowance = allowanceOf(tokenContract, rawAmount, tokens),
        )
    }

    /**
     * The spender of an `approve` call and the raw amount it allows, `null` for an unlimited one. Tron writes the
     * address of the spender in its own way, so its call is read by its own decoder and the spender comes back as a
     * Tron address, as every other address of the network is written.
     */
    private fun decodeApproval(callData: String?): Pair<String, BigDecimal?>? {
        if (coin.network.toBlockchain() == Blockchain.Tron) {
            val approval = callData?.let { TronApprovalTokenCallData(it) } ?: return null

            return approval.spenderAddress to approval.amount?.value
        }

        val data = callData?.removePrefix(HEX_PREFIX)?.hexToBytesOrNull() ?: return null
        val approval = ApprovalERC20TokenCallData(data) ?: return null

        return approval.spenderAddress.lowercase() to approval.amount?.value
    }

    /**
     * The allowance is raw, in the smallest units of a token nobody told us about. The token is taken from the cache
     * or the transaction's own records, and is asked for when neither has it. Until it is known there is no allowance:
     * the number cannot be written without the decimals of the token.
     */
    private fun allowanceOf(contract: String, raw: BigDecimal?, tokens: List<SdkToken>): TxAmount? =
        tokenAmount(contract, raw, tokens)

    /**
     * The two sides are what the account gave and received, each one asset: the fee a gasless transaction pays the
     * collector is not part of the swap, and a side with several assets is not guessed at.
     */
    private fun swapOf(legs: List<Leg>): TxType.Swap = TxType.Swap(
        from = legs.filter { it.isOutgoing && !it.isFee() }.singleAsset(),
        to = legs.filterNot(Leg::isOutgoing).singleAsset(),
    )

    /**
     * What a gasless transaction did is what the calls it runs did, and they are in its call data: each one is named
     * the way the same call made directly would be. Without call data (an explorer that lists only the transfers of a
     * transaction the relayer sent) or with call data of another version of the service, only the legs are left. The
     * name of the transaction says nothing of the calls it runs, so a swap is told by the legs alone then.
     */
    private fun gaslessOf(method: Method, legs: List<Leg>, withdrawn: List<Leg>, tokens: List<SdkToken>): TxType? {
        val calls = method.callData?.let(GaslessExecuteCall::decode)?.calls
            ?: return gaslessByLegs(legs, withdrawn) ?: swapByLegs(legs, method, feeCollectors)

        return gaslessCallsTypeOf(calls = calls, legs = legs, withdrawn = withdrawn, tokens = tokens)
            ?: gaslessByLegs(legs, withdrawn)
    }

    /**
     * The steps that only make ready for the call (an approval, the setup of a token in the yield module) are not
     * what the transaction did unless nothing else is. A batch of different things, or of the same kind with other
     * arguments, is not named: `null`.
     */
    private fun gaslessCallsTypeOf(
        calls: List<GaslessExecuteCall.Call>,
        legs: List<Leg>,
        withdrawn: List<Leg>,
        tokens: List<SdkToken>,
    ): TxType? {
        val payload = legs.filterNot { it.isFee() }
        val types = calls.map { gaslessCallTypeOf(call = it, legs = payload, withdrawn = withdrawn, tokens = tokens) }
        val main = types.filterNot { it.isPreparation() }.ifEmpty { types.take(1) }

        return main.distinct().singleOrNull()
    }

    private fun gaslessCallTypeOf(
        call: GaslessExecuteCall.Call,
        legs: List<Leg>,
        withdrawn: List<Leg>,
        tokens: List<SdkToken>,
    ): TxType {
        if (call.data.removePrefix(HEX_PREFIX).isEmpty()) {
            return legs.toTransferOrNull() ?: TxType.ContractCall(methodId = null, methodName = null)
        }

        val selector = call.data.take(HEX_PREFIX.length + SELECTOR_HEX_LENGTH)
        val method = methodOf(selector = selector, functionName = null, callData = call.data)

        return typeOfMethod(
            legs = legs,
            withdrawn = withdrawn,
            method = method,
            callTo = call.target,
            tokens = tokens,
            plainTransfer = null,
        )
            ?: swapByLegs(legs, method, feeCollectors)
            ?: TxType.ContractCall(methodId = selector, methodName = null, transfer = legs.toTransferOrNull())
    }

    /**
     * The legs of a gasless transaction are all there is to read here: a leg to a fee collector is the fee, a leg from
     * the yield module is the withdrawal that freed the funds, and what is left is a transfer if it all goes one way.
     * When nothing is left the transaction only withdrew, or only paid the fee. What went one way to the account's own
     * yield module is the supply. Anything else, such as something received for what was paid, is not named a transfer.
     */
    private fun gaslessByLegs(legs: List<Leg>, withdrawn: List<Leg>): TxType? {
        val payload = legs.filterNot { it.isFee() }

        return when {
            payload.isEmpty() && withdrawn.isNotEmpty() -> yieldRules.sendOf(legs, withdrawn, module = null)
            legs.isNotEmpty() && payload.isEmpty() -> TxType.FeePayment
            payload.isNotEmpty() && payload.distinctBy(Leg::isOutgoing).size == 1 ->
                yieldRules.depositOf(payload) ?: payload.toTransferOrNull()
            else -> null
        }
    }

    /**
     * The Safe pays the relayer back even when the operation failed: a transaction of nothing else is that fee. An
     * account that is no Safe has no relayer to refund, so none of its transactions is one.
     */
    private fun isRefundOnly(legs: List<Leg>): Boolean {
        if (legs.isEmpty()) return false

        return legs.all {
            it.from.equals(context.address, ignoreCase = true) && it.to?.lowercase() in reference.refundReceivers
        }
    }

    /**
     * Only a token transfer the account's own Safe executes with a plain `CALL` is read; another Safe paying the
     * account, a batch of something else or calldata that does not decode stays a plain contract call.
     */
    private fun decodeJointTransfer(
        callData: String?,
        callTo: String?,
        tokens: List<SdkToken>,
    ): TxType.Joint.Transfer? {
        if (callData == null) return null

        val execution = SafeExecTransactionDecoder.decode(callData) ?: return null
        val executingSafe = execution.safe ?: callTo
        val isOwnPlainCall = execution.operation == SafeTx.OPERATION_CALL &&
            context.address.equals(executingSafe, ignoreCase = true)
        if (!isOwnPlainCall) return null

        val transfer = TransferERC20TokenCallData(compiledData = execution.call.data) ?: return null
        val rawAmount = transfer.amount.value ?: return null
        val amount = tokenAmount(execution.call.to, rawAmount, tokens) ?: return null

        return TxType.Joint.Transfer(
            recipient = transfer.destination,
            amount = amount,
            signaturesCount = execution.signaturesCount,
            refundCap = refundCapOf(execution.refund, tokens),
        )
    }

    /** In the gas token the operation was signed with, the coin or a token; `null` for a token nobody knows yet */
    private fun refundCapOf(refund: SafeRefund, tokens: List<SdkToken>): TxAmount? {
        val maxPayment = refund.maxPayment.toBigDecimal()

        return if (refund.gasToken.equals(SafeGasToken.Coin.address, ignoreCase = true)) {
            coinAmount(maxPayment.movePointLeft(coin.decimals))
        } else {
            tokenAmount(contract = refund.gasToken, raw = maxPayment, tokens = tokens)
        }
    }

    /**
     * The fee is gasless when the account paid it to a collector of a gasless transaction, and its amount is what
     * went to the collectors; failing that it is the network fee when the account signed the transaction, and
     * nothing otherwise. A leg to a collector of a call that is not a gasless one is no fee: such a leg is also
     * what a spoofed transfer looks like. The one exception is the relayer a Safe refunds: it is paid in whatever
     * call the Safe made, and an account that is no Safe has none.
     *
     * @param networkFee what the account paid for the transaction, `null` when it did not sign it
     */
    protected fun feeTypeOf(legs: List<Leg>, method: Method?, networkFee: BigDecimal?): TxFeeType {
        val collectors = if (method?.known == KnownMethod.GASLESS) feeCollectors else reference.refundReceivers
        val feeLegs = legs.filter { it.isOutgoing && it.to?.lowercase() in collectors }

        return when {
            feeLegs.isNotEmpty() -> TxFeeType.Gasless(fee = feeLegs.firstAsset())
            networkFee != null -> TxFeeType.Network(fee = coinAmount(networkFee))
            else -> TxFeeType.None
        }
    }

    private fun tokenAmount(contract: String, raw: BigDecimal?, tokens: List<SdkToken>): TxAmount? {
        val token = currencies.tokenAt(contract, tokens) ?: return null

        return TxAmount(currency = token, value = raw?.movePointLeft(token.decimals))
    }

    /** The token a leg moved, as the app would draw it */
    protected fun legToken(token: SdkToken): CryptoCurrency = currencies.tokenOf(token)

    private fun Leg.isFee(): Boolean = isFeeTo(feeCollectors)
}

internal fun String.toSelectorKey(): String = lowercase().formatHex()

internal fun BigDecimal?.isNotZero(): Boolean = this != null && signum() != 0

/** XDC writes its addresses with `xdc` where Etherscan answers with `0x` */
internal fun String.toComparableContract(): String = lowercase().removePrefix("0x").removePrefix("xdc")

private const val FUNCTION_ARGUMENTS_START = "("
private const val SWAP_NAME_PART = "swap"
private const val ROUTER_EXECUTE_NAME = "execute"
private const val UNNAMED_METHOD = "unknown"
private const val HEX_PREFIX = "0x"
private const val SELECTOR_HEX_LENGTH = 8
private const val WORD_HEX_LENGTH = 64
private val VAULT_CALLS = setOf(KnownMethod.ENTER_EXIT_QUEUE, KnownMethod.CLAIM_EXITED_ASSETS)

private fun String?.isAbiEncoded(): Boolean {
    val argumentsLength = this?.removePrefix(HEX_PREFIX)?.length?.minus(SELECTOR_HEX_LENGTH) ?: return false

    return argumentsLength >= 0 && argumentsLength % WORD_HEX_LENGTH == 0
}

/**
 * The withdrawal that came before what the call did: the payout is not what the call is named after. Only a call
 * the account acted in carries it: a pool paying the account in somebody else's call is no withdrawal of its own.
 */
private fun TxType.withYieldWithdrawal(withdrawal: TxType.Yield.Withdraw?): TxType = when {
    withdrawal == null -> this
    this is TxType.Transfer -> copy(yieldWithdrawal = withdrawal)
    this is TxType.Swap -> copy(yieldWithdrawal = withdrawal)
    this is TxType.ContractCall -> copy(yieldWithdrawal = withdrawal)
    else -> this
}

/** A yield module call can arrive inside the generic `upgradeToAndCall`: the call it wraps is the one named */
private fun decodeYieldCallInsideUpgrade(callData: String): SmartContractCallData? =
    EthereumYieldSupplyUpgradeToAndCallCallData.decode(callData)
        ?.innerCallData
        ?.takeIf { KnownMethod.of(it.methodId.toSelectorKey())?.isYieldModuleCall == true }

/**
 * The transfer the legs add up to. A transfer with no legs of its own is made of [plainTransfer], the call as it
 * was sent. `null` when there is nothing to say it moved or when it moved several assets: that is no simple
 * transfer.
 */
private fun transferOf(legs: List<Leg>, plainTransfer: Leg?): TxType.Transfer? =
    legs.ifEmpty { listOfNotNull(plainTransfer) }.toTransferOrNull()

/**
 * The last resort for a swap whose method is not known: 1inch v6, LiFi, `swapAndExecute`, the Universal Router
 * and whatever comes next. It runs after every rule that names a call, so a method that gets a rule of its
 * own is never guessed at.
 *
 * The call is taken for a swap when the legs agree: the account gave exactly one asset and received exactly one
 * other, and what it received was not minted to it. What a router gives back of the asset that was paid is change,
 * not a side of the swap, so the legs of one asset are netted: a router and the collector of its fee can take the paid
 * asset in two legs. A leg that pays the fee of a gasless transaction is no side either, whatever token it is in. The
 * result is marked in [TxType.Swap.heuristic]; anything that does not fit stays a contract call.
 */
private fun swapByLegs(legs: List<Leg>, method: Method, feeCollectors: Set<String>): TxType.Swap? {
    val sides = legs
        .filterNot { it.isFeeTo(feeCollectors) || !it.isOutgoing && it.isMint() }
        .groupBy(Leg::assetKey).values
        .map { sameAsset ->
            netTransfer(
                sameAsset.first().currency,
                sameAsset.map { Movement(it.value, it.isOutgoing, it.counterparty) },
            )
        }
        .filter { it.amount.value.let { value -> value != null && value.signum() > 0 } }
    val given = sides.singleOrNull { it.isOutgoing }?.amount ?: return null
    val received = sides.singleOrNull { !it.isOutgoing }?.amount ?: return null

    return TxType.Swap(
        from = given,
        to = received,
        heuristic = TxType.Swap.Heuristic(methodId = method.selector, methodName = method.name ?: UNNAMED_METHOD),
    )
}

/**
 * A call that has a name must say swap: `swap` in it, or the router's `execute`. A call without one is read by its legs
 * only when [isNameOptional], that is when the provider names no method at all.
 */
private fun Method.canBeSwap(isNameOptional: Boolean): Boolean = name?.looksLikeSwap() ?: isNameOptional

private fun String.looksLikeSwap(): Boolean =
    contains(SWAP_NAME_PART, ignoreCase = true) || equals(ROUTER_EXECUTE_NAME, ignoreCase = true)

/**
 * What the account gave is the stake. What it got back of the same asset is the rewards of the stake it already had
 * with the [validator]; what was minted to it is the receipt of the stake and no reward.
 */
private fun stakeOf(legs: List<Leg>, validator: String?, feeCollectors: Set<String>): TxType.Staking.Stake {
    val staked = legs.filter { it.isOutgoing && !it.isFeeTo(feeCollectors) }.singleAsset()
    val rewards = legs.filter { !it.isOutgoing && !it.isMint() && it.assetKey == staked?.assetKey() }

    return TxType.Staking.Stake(amount = staked, validatorAddress = validator, reward = rewards.singleAsset())
}

private fun TxType.isPreparation(): Boolean =
    this is TxType.Approve || this is TxType.Yield.InitToken || this is TxType.Yield.ReactivateToken

/** A token minted to the account comes from the zero address: it was not bought with what the account gave */
private fun Leg.isMint(): Boolean = from.equals(EthereumUtils.ZERO_ADDRESS, ignoreCase = true)

private fun TxAmount.assetKey(): String =
    (currency as? CryptoCurrency.Token)?.contractAddress?.toComparableContract().orEmpty()