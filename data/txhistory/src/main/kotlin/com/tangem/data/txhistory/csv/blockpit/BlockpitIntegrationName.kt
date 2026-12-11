package com.tangem.data.txhistory.csv.blockpit

import com.tangem.domain.models.account.AccountName

/**
 * The Integration Name column: where the rows come from, told by the wallet, the account and the network they belong
 * to, so that a reader of a file with several of them can tell the places apart. A part that has no name is left out.
 */
internal object BlockpitIntegrationName {

    const val DEFAULT = "Tangem"
    const val MAIN_ACCOUNT = "Main account"
    private const val SEPARATOR = " / "

    /**
     * The main account that was never renamed has no name of its own to write down, the app shows it under a title,
     * so it is called by that title.
     */
    fun of(walletName: String, accountName: AccountName, networkName: String): String {
        val account = when (accountName) {
            AccountName.DefaultMain -> MAIN_ACCOUNT
            is AccountName.Custom -> accountName.value
        }

        return listOf(walletName, account, networkName)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString(separator = SEPARATOR)
            .ifEmpty { DEFAULT }
    }
}