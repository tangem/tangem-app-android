package com.tangem.domain.txhistory.models.type

import com.tangem.domain.models.currency.CryptoCurrency
import java.math.BigDecimal

/**
 * An amount of one asset together with the asset: whatever draws it needs the currency for the icon, the name and the
 * network, and the symbol and the decimals to write the number.
 *
 * The currency is the coin of the network, a token the app knows, or a custom token built from what the transaction
 * itself says about it (name, symbol, decimals), the way the app shows any token it has no backend id for.
 *
 * @property currency the asset
 * @property value the amount in whole units of the currency; `null` for an unlimited allowance
 */
data class TxAmount(
    val currency: CryptoCurrency,
    val value: BigDecimal? = null,
)