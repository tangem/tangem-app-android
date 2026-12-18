package com.tangem.feature.wallet.child.organizetokens.model.common

import com.tangem.domain.models.currency.CryptoCurrency

internal fun getTokenItemId(currencyId: CryptoCurrency.ID): String = currencyId.value