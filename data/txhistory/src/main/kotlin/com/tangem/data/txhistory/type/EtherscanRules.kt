package com.tangem.data.txhistory.type

import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.type.TxStatus
import java.math.BigDecimal

/** The rules for the transactions of Etherscan: the call, the internal and the token transfers it keeps apart */
internal class EtherscanRules(
    reference: Reference,
    context: TxTypeContext,
    currencies: CurrencyResolver,
) : ContractCallRules(reference, context, currencies) {

    fun detect(transaction: EtherscanTransaction): TxTypeResult {
        val legs = transaction.legs().withoutMovesToSelf()
        val method = transaction.method()
        val tokens = transaction.tokenTransfers.map(EtherscanTransaction.TokenTransfer::token)
        val type = typeOf(
            legs = legs,
            method = method,
            callTo = transaction.call?.to,
            tokens = tokens,
            plainTransfer = transaction.plainTransfer(),
        )

        return TxTypeResult(
            type = type,
            feeType = feeTypeOf(legs, method, transaction.call?.fee),
            status = transaction.call?.status?.toTxStatus() ?: TxStatus.Confirmed,
        )
    }

    /** The coin the call sent, as it was sent: whatever its status and amount */
    private fun EtherscanTransaction.plainTransfer(): Leg? = call?.let { call ->
        Leg(
            from = call.from,
            to = call.to,
            currency = coin,
            value = call.value ?: BigDecimal.ZERO,
            isOutgoing = call.isOutgoing,
        )
    }

    private fun EtherscanTransaction.method(): Method? {
        val selector = methodId
        val shape = call?.let { call ->
            CallShape(
                to = call.to,
                hasName = call.functionName != null,
                isOutgoing = call.isOutgoing,
                isFailed = call.status == TxInfo.TransactionStatus.Failed,
                isValueZero = !call.value.isNotZero(),
                hasTransfers = tokenTransfers.isNotEmpty() || internalTransfers.isNotEmpty(),
                callData = callData,
            )
        }
        if (!isContractInteraction(selector, shape)) return null

        return methodOf(selector, functionName, callData)
    }

    /** What moved for the account, whichever list says it: a leg of the coin or of a token, zero moves left out */
    private fun EtherscanTransaction.legs(): List<Leg> = buildList {
        val coinCall = call?.takeIf { it.status != TxInfo.TransactionStatus.Failed }
        val coinValue = coinCall?.value?.takeIf { it.isNotZero() }
        if (coinCall != null && coinValue != null) {
            add(
                Leg(
                    from = coinCall.from,
                    to = coinCall.to,
                    currency = coin,
                    value = coinValue,
                    isOutgoing = coinCall.isOutgoing,
                ),
            )
        }
        internalTransfers
            .filter { it.type == INTERNAL_CALL_TYPE && it.status != TxInfo.TransactionStatus.Failed }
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
        const val INTERNAL_CALL_TYPE = "call"
    }
}