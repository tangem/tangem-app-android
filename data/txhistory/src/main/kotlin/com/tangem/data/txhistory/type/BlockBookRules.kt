package com.tangem.data.txhistory.type

import com.tangem.data.txhistory.blockbook.converter.BlockBookUtxoFlow
import com.tangem.data.txhistory.blockbook.converter.TRON_CLAIM_REWARDS_CONTRACT
import com.tangem.data.txhistory.blockbook.converter.claimedReward
import com.tangem.data.txhistory.blockbook.converter.isPartyOf
import com.tangem.data.txhistory.blockbook.converter.isSendingCoin
import com.tangem.data.txhistory.blockbook.converter.isSentBy
import com.tangem.data.txhistory.blockbook.converter.recipient
import com.tangem.data.txhistory.blockbook.converter.sender
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import java.math.BigDecimal

/**
 * The rules for the transactions of BlockBook, which gives one list for everything: the Ethereum networks, Tron and
 * the UTXO chains each tell what moved in their own way.
 *
 * - Ethereum networks: the one input is the sender and the one output the recipient; an account that is neither has
 *   no call of its own, as with Etherscan: it was paid by someone else's transaction. The fee is the fee of the
 *   transaction when the account sent it. BlockBook of NowNodes names no method, so a swap is known by its selector
 *   only, never guessed from a name.
 * - Tron: a transfer and a call of a smart contract are read as on the Ethereum networks; every other contract is
 *   named by what it is, see [tronTypeOf]. BlockBook gives the fee `fees` as zero and the real one in the payload,
 *   and a transaction that is free for the sender, paid by its staked resources, has none.
 * - UTXO chains: nothing but a transfer, and the fee is the account's only when it funded the whole transaction, see
 *   [BlockBookUtxoFlow].
 */
internal class BlockBookRules(
    reference: Reference,
    context: TxTypeContext,
    currencies: CurrencyResolver,
) : ContractCallRules(reference, context, currencies) {

    private val gaslessFeeCollectors: Set<String> = reference.gaslessFeeCollectors

    override val isSwapReadWithoutName: Boolean = true

    fun detect(transaction: BlockBookTransaction): TxTypeResult {
        val call = transaction.call
        val tron = transaction.tron

        return when {
            call == null -> detectUtxo(transaction)
            tron == null -> detectCall(transaction, call, networkFee = transaction.fee.ifSentBy(transaction))
            else -> detectTron(transaction, call, tron)
        }
    }

    private fun detectCall(
        transaction: BlockBookTransaction,
        call: BlockBookTransaction.Call,
        networkFee: BigDecimal?,
    ): TxTypeResult {
        val legs = transaction.legs(call).withoutMovesToSelf()
        val method = transaction.method(call)
        val tokens = transaction.tokenTransfers.map(BlockBookTransaction.TokenTransfer::token)
        val type = typeOf(
            legs = legs,
            method = method,
            callTo = transaction.recipient(),
            tokens = tokens,
            plainTransfer = transaction.plainTransfer(),
        )

        return TxTypeResult(
            type = type,
            feeType = feeTypeOf(legs, method, networkFee),
            status = call.status.toTxStatus(),
        )
    }

    private fun detectTron(
        transaction: BlockBookTransaction,
        call: BlockBookTransaction.Call,
        tron: BlockBookTransaction.Tron,
    ): TxTypeResult {
        val networkFee = (tron.totalFee ?: BigDecimal.ZERO).ifSentBy(transaction)
        val byContract = tronTypeOf(tron)
            ?: return tronGaslessFeeOf(transaction, call) ?: detectCall(transaction, call, networkFee)

        return TxTypeResult(
            type = byContract,
            feeType = feeTypeOf(legs = emptyList(), method = null, networkFee = networkFee),
            status = call.status.toTxStatus(),
        )
    }

    /**
     * A gasless transaction on Tron pays its fee by a transfer of a token of its own, in a transaction of its own: it
     * is a payment of the fee when the account signed it and everything it moved went to a collector. A transfer to
     * a collector that someone else signed is what a spoofed event looks like, so it is no fee.
     */
    private fun tronGaslessFeeOf(transaction: BlockBookTransaction, call: BlockBookTransaction.Call): TxTypeResult? {
        if (!transaction.isSentBy(address)) return null

        val legs = transaction.legs(call)
        if (legs.isEmpty() || !legs.all { it.isOutgoing && it.to?.lowercase() in gaslessFeeCollectors }) return null

        return TxTypeResult(
            type = TxType.FeePayment,
            feeType = TxFeeType.Gasless(fee = legs.firstAsset()),
            status = call.status.toTxStatus(),
        )
    }

    /**
     * The type of a Tron contract that moves no coin to anyone: staking is named after what it did to the coin (the
     * freeze is a stake, the unfreeze starts the unstaking, the withdrawal of what expired takes it back, and the
     * withdrawal of the balance claims the rewards of the votes), and a vote after the first validator it was
     * given to. Anything else, such as the delegation of resources or a TRC-10 transfer, is a contract call named
     * by its contract type. `null` for a transfer and a call of a smart contract.
     */
    private fun tronTypeOf(tron: BlockBookTransaction.Tron): TxType? {
        val contractType = tron.contractType?.takeUnless { tron.isSendingCoin } ?: return null

        return when (contractType) {
            in TRON_STAKE -> TxType.Staking.Stake(amountOf(tron.stakeAmount), validatorAddress = null)
            in TRON_UNSTAKE -> TxType.Staking.Unstake(amountOf(tron.unstakeAmount), validatorAddress = null)
            TRON_WITHDRAW -> TxType.Staking.Withdraw(
                amount = amountOf(tron.withdrawnUnfreeze ?: tron.unstakeAmount),
                validatorAddress = null,
            )
            TRON_CLAIM_REWARDS_CONTRACT -> TxType.Staking.ClaimRewards(amountOf(tron.claimedReward))
            TRON_VOTE -> TxType.Staking.Vote(
                votes = tron.votes.mapNotNull { vote ->
                    vote.validatorAddress?.takeIf { it.isNotBlank() }
                        ?.let { TxType.Staking.Vote.Ballot(validatorAddress = it, count = vote.count) }
                },
            )
            else -> TxType.ContractCall(methodId = null, methodName = contractType)
        }
    }

    private fun amountOf(value: BigDecimal?): TxAmount? = value?.let(::coinAmount)

    private fun detectUtxo(transaction: BlockBookTransaction): TxTypeResult {
        val flow = BlockBookUtxoFlow.of(transaction, address)
        val feeType = flow.paidFee?.let { TxFeeType.Network(fee = coinAmount(it)) } ?: TxFeeType.None

        val status = if (transaction.confirmations > 0) TxStatus.Confirmed else TxStatus.Unconfirmed

        return TxTypeResult(type = utxoTransferOf(flow), feeType = feeType, status = status)
    }

    /**
     * The transfer of the coin: what the inputs of the account gave (the fee it paid is not part of it) against what
     * came back to it, so the net says what went to others or what the account got. The counterparty is the one
     * address the other side has, `null` for several; what went back to the account is its own, so a transaction that
     * sent nothing out has the account itself on the other side. In a transaction other people funded together with
     * the account, the account's own share is all that is counted.
     */
    private fun utxoTransferOf(flow: BlockBookUtxoFlow): TxType.Transfer {
        val recipients = flow.foreignRecipients
        val outgoingCounterparty = if (recipients.isEmpty()) address else recipients.singleOrNull()
        val given = Movement(
            amount = flow.ownIn - (flow.paidFee ?: BigDecimal.ZERO),
            isOutgoing = true,
            counterparty = outgoingCounterparty,
        ).takeIf { flow.isOutgoing }
        val received = Movement(
            amount = flow.ownOut,
            isOutgoing = false,
            counterparty = flow.foreignSenders.singleOrNull(),
        ).takeIf { !flow.isOutgoing || flow.ownOut.signum() != 0 }

        return netTransfer(coin, listOfNotNull(given, received))
    }

    /** The coin the call sent, as it was sent: whatever its status and amount */
    private fun BlockBookTransaction.plainTransfer(): Leg? {
        val sender = sender() ?: return null

        return Leg(
            from = sender,
            to = recipient(),
            currency = coin,
            value = value ?: BigDecimal.ZERO,
            isOutgoing = isSentBy(address),
        )
    }

    private fun BigDecimal?.ifSentBy(transaction: BlockBookTransaction): BigDecimal? =
        takeIf { transaction.isSentBy(address) }

    private fun BlockBookTransaction.method(call: BlockBookTransaction.Call): Method? {
        val selector = call.methodId
        val name = call.methodName?.takeIf { selector != null }
        val shape = if (isPartyOf(address)) {
            CallShape(
                to = if (call.createdContract != null) null else recipient().orEmpty(),
                hasName = name != null,
                isOutgoing = isSentBy(address),
                isFailed = call.status == TxInfo.TransactionStatus.Failed,
                isValueZero = !value.isNotZero(),
                hasTransfers = tokenTransfers.isNotEmpty() || internalTransfers.isNotEmpty(),
                callData = call.callData,
            )
        } else {
            null
        }
        if (!isContractInteraction(selector, shape)) return null

        return methodOf(selector, name, call.callData)
    }

    /** What moved for the account: the coin it sent or got as the call, what contracts moved, and the tokens */
    private fun BlockBookTransaction.legs(call: BlockBookTransaction.Call): List<Leg> = buildList {
        val sender = sender()
        val isCoinMoving = isPartyOf(address) && call.status != TxInfo.TransactionStatus.Failed &&
            tron?.isSendingCoin != false
        if (sender != null && isCoinMoving) {
            value?.takeIf { it.isNotZero() }?.let { value ->
                add(
                    Leg(
                        from = sender,
                        to = recipient(),
                        currency = coin,
                        value = value,
                        isOutgoing = isSentBy(address),
                    ),
                )
            }
        }
        internalTransfers
            .filter { it.type == BLOCKBOOK_INTERNAL_CALL_TYPE }
            .forEach { transfer ->
                transfer.amount?.takeIf { it.isNotZero() }?.let { amount ->
                    add(
                        Leg(
                            from = transfer.from,
                            to = transfer.to,
                            currency = coin,
                            value = amount,
                            isOutgoing = transfer.isOutgoing,
                        ),
                    )
                }
            }
        tokenTransfers.forEach { transfer ->
            transfer.amount?.takeIf { it.isNotZero() }?.let { amount ->
                add(
                    Leg(
                        from = transfer.from,
                        to = transfer.to,
                        currency = legToken(transfer.token),
                        value = amount,
                        isOutgoing = transfer.isOutgoing,
                    ),
                )
            }
        }
    }

    private companion object {
        const val BLOCKBOOK_INTERNAL_CALL_TYPE = 0

        val TRON_STAKE = setOf("FreezeBalanceContract", "FreezeBalanceV2Contract")
        val TRON_UNSTAKE = setOf("UnfreezeBalanceContract", "UnfreezeBalanceV2Contract")
        const val TRON_WITHDRAW = "WithdrawExpireUnfreezeContract"
        const val TRON_VOTE = "VoteWitnessContract"
    }
}