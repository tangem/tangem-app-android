package com.tangem.data.txhistory.type

import com.tangem.store.datasource.txhistory.SentTokenTransfer

/**
 * What tells the fee of a gasless transaction from a transfer that is made to look like one. The collector and the
 * selector prove nothing alone: whoever makes up a token calls it with any selector and puts any receiver into it. A
 * token that is known to be real cannot be moved from the account without its consent.
 *
 * @property collectors the addresses that collect the fee, in lower case
 * @property userTokens the contracts of the tokens the user has in the app, in lower case
 * @property loadServiceTokens reads the contracts of the tokens the gasless service takes the fee in, in lower case. It
 * is a request, so it is made only for a fee in a token that nothing else vouches for
 */
internal class GaslessFees(
    val collectors: Set<String>,
    val userTokens: Set<String>,
    val loadServiceTokens: suspend () -> Set<String>,
)

/**
 * The contracts of the tokens the account sent itself, in lower case. Such a token is no spam, even when the user has
 * removed it from the app: without its other transfers the report would show what left and not what came before.
 *
 * A transfer that names the account as its sender proves nothing by itself: whoever makes up a token puts any sender
 * into it. It counts when the account signed the transaction, or when the transaction is a gasless one that paid its
 * fee from the account, see [GaslessFees]: the service sends it, so the account is not its signer.
 */
internal suspend fun List<SentTokenTransfer>.toSentContracts(gaslessFees: GaslessFees): Set<String> {
    val signedContracts = filter { it.isSigned }.mapTo(hashSetOf()) { it.contractKey() }
    val gaslessHashes = filter { !it.isSigned && it.isPaidAsGaslessFee(gaslessFees.collectors) }
        .hashesOfRealFees(knownTokens = signedContracts + gaslessFees.userTokens, gaslessFees.loadServiceTokens)

    return signedContracts + filter { it.hashKey() in gaslessHashes }.map { it.contractKey() }
}

private suspend fun List<SentTokenTransfer>.hashesOfRealFees(
    knownTokens: Set<String>,
    loadServiceTokens: suspend () -> Set<String>,
): Set<String> {
    val (known, unknown) = partition { it.contractKey() in knownTokens }
    val knownHashes = known.mapTo(hashSetOf()) { it.hashKey() }
    val unproven = unknown.filterNot { it.hashKey() in knownHashes }
    if (unproven.isEmpty()) return knownHashes

    val serviceTokens = loadServiceTokens()

    return unproven.filter { it.contractKey() in serviceTokens }.mapTo(knownHashes) { it.hashKey() }
}

private fun SentTokenTransfer.isPaidAsGaslessFee(collectors: Set<String>): Boolean =
    KnownMethod.of(methodId?.toSelectorKey()) == KnownMethod.GASLESS && toAddress?.lowercase() in collectors

private fun SentTokenTransfer.contractKey(): String = contractAddress.lowercase()

private fun SentTokenTransfer.hashKey(): String = hash.lowercase()