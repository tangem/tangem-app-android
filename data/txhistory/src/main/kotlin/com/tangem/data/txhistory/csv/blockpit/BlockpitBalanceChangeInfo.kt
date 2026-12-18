package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.solana.converter.SolanaWalletFlow
import com.tangem.data.txhistory.xrp.converter.XrpWalletFlow
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.XrpTransaction

private const val XRP_PAYMENT = "Payment"

/**
 * Solana: no sender and recipient, so what moved is how the balances of the wallet changed, see [SolanaWalletFlow]:
 * its SOL and each token it holds, without the fee and without the rent of its token accounts. An NFT is no movement,
 * see [SolanaWalletFlow.assetChanges]. A failed transaction moved nothing.
 *
 * @param symbolOf the symbol of a token by its mint, `null` when nobody knows it: the mint stands in for it
 */
internal fun solanaInfo(
    tx: SolanaTransaction,
    address: String,
    coin: CryptoCurrency.Coin,
    symbolOf: (mint: String) -> String?,
): BlockpitInfo {
    val flow = SolanaWalletFlow.of(tx, address)
    val movements = if (flow.isFailed) emptyList() else solanaMovements(flow, coin, symbolOf)

    return BlockpitInfo(
        hash = tx.signature,
        timestampMillis = tx.timestampMillis ?: 0L,
        hasCall = flow.isParty,
        isSignedByUs = flow.isSigner,
        isFailed = flow.isFailed,
        isContractCreation = false,
        isSelfTransfer = false,
        methodId = null,
        methodName = null,
        movements = movements,
        sender = movements.firstOrNull { !it.isOutgoing }?.counterparty,
        suspiciousToken = null,
        areContractsCaseSensitive = true,
    )
}

/**
 * The XRP Ledger: a payment names its sender and recipient, an exchange does not, so what moved is how the balances of
 * the account changed, see [XrpWalletFlow]: its XRP and each issued currency it holds a trust line for, without the
 * fee. A failed transaction moved nothing.
 *
 * @param symbolOf what the app calls the issued currency of a contract, `null` leaves it to its own code
 */
internal fun xrpInfo(
    tx: XrpTransaction,
    address: String,
    coin: CryptoCurrency.Coin,
    symbolOf: (contract: String) -> String?,
): BlockpitInfo {
    val flow = XrpWalletFlow.of(tx, address)
    val movements = if (flow.isFailed) emptyList() else xrpMovements(flow, coin, symbolOf)
    val isSelfPayment = tx.transactionType == XRP_PAYMENT && tx.account == address && tx.destination == address

    return BlockpitInfo(
        hash = tx.hash,
        timestampMillis = tx.timestampMillis ?: 0L,
        hasCall = flow.isParty,
        isSignedByUs = flow.isSigner,
        isFailed = flow.isFailed,
        isContractCreation = false,
        isSelfTransfer = isSelfPayment && !flow.isFailed && movements.isEmpty(),
        methodId = null,
        methodName = null,
        movements = movements,
        sender = movements.firstOrNull { !it.isOutgoing }?.counterparty,
        suspiciousToken = null,
        areContractsCaseSensitive = true,
    )
}

private fun xrpMovements(
    flow: XrpWalletFlow,
    coin: CryptoCurrency.Coin,
    symbolOf: (String) -> String?,
): List<BlockpitMovement> = buildList {
    val xrp = flow.xrpChange
    if (xrp.signum() != 0) {
        add(
            coinMovement(
                coin = coin,
                amount = xrp.abs(),
                isOutgoing = xrp.signum() < 0,
                counterparty = flow.xrpCounterparty,
                source = BlockpitLegSource.Balance,
            ),
        )
    }
    flow.issuedChanges.forEach { change ->
        add(
            BlockpitMovement(
                asset = symbolOf(change.contract)?.takeIf(String::isNotBlank) ?: change.symbol,
                assetKey = change.contract,
                amount = change.amount.abs(),
                isOutgoing = change.amount.signum() < 0,
                isCoin = false,
                counterparty = change.counterparty,
                source = BlockpitLegSource.Balance,
            ),
        )
    }
}

private fun solanaMovements(
    flow: SolanaWalletFlow,
    coin: CryptoCurrency.Coin,
    symbolOf: (String) -> String?,
): List<BlockpitMovement> = buildList {
    val sol = flow.solChangeWithoutRent
    if (sol.signum() != 0) {
        add(
            coinMovement(
                coin = coin,
                amount = sol.abs(),
                isOutgoing = sol.signum() < 0,
                counterparty = flow.solCounterparty,
                source = BlockpitLegSource.Balance,
            ),
        )
    }
    flow.assetChanges(symbolOf).forEach { change ->
        add(
            BlockpitMovement(
                asset = symbolOf(change.mint)?.takeIf(String::isNotBlank) ?: change.mint,
                assetKey = change.mint,
                amount = change.amount.abs(),
                isOutgoing = change.amount.signum() < 0,
                isCoin = false,
                counterparty = change.counterparty,
                source = BlockpitLegSource.Balance,
            ),
        )
    }
}