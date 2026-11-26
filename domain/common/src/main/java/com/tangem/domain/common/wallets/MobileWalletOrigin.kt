package com.tangem.domain.common.wallets

/** How a mobile wallet got onto the device: a new seed phrase or one the user already had */
enum class MobileWalletOrigin {
    Created,
    Imported,
}