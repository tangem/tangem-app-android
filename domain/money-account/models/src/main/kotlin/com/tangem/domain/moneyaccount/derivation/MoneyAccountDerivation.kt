package com.tangem.domain.moneyaccount.derivation

import com.tangem.crypto.hdWallet.DerivationPath

val MONEY_ACCOUNT_DERIVATION_PATH: DerivationPath = DerivationPath("m/44'/60'/999998'/0/0")
val MONEY_ACCOUNT_EUR_DERIVATION_PATH: DerivationPath = DerivationPath("m/44'/60'/999997'/0/0")

private const val RESERVED_NODE_POSITION = 2

fun isMoneyAccountReservedPath(rawPath: String): Boolean =
    isReservedPath(rawPath = rawPath, reservedPath = MONEY_ACCOUNT_DERIVATION_PATH) ||
        isReservedPath(rawPath = rawPath, reservedPath = MONEY_ACCOUNT_EUR_DERIVATION_PATH)

fun isReservedPath(rawPath: String, reservedPath: DerivationPath): Boolean {
    val path = runCatching { DerivationPath(rawPath) }.getOrNull() ?: return false
    return path.nodes.getOrNull(RESERVED_NODE_POSITION) == reservedPath.nodes[RESERVED_NODE_POSITION]
}