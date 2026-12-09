package com.tangem.store.datasource.txhistory.etherscan.db.entity

/** The explorer lists of an address; stored by name */
enum class EtherscanStream {
    Normal,
    Token,
    Internal,
}