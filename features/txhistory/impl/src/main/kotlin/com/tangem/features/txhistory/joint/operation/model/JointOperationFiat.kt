package com.tangem.features.txhistory.joint.operation.model

import com.tangem.domain.appcurrency.model.AppCurrency
import java.math.BigDecimal

/**
 * What the sheet needs to price the operation: the currency's [rate] in the selected [appCurrency], if quoted
 *
 * @property balance what the account holds of the currency; an operation that switches Yield Mode names no amount
 * and moves all of it
 */
internal data class JointOperationFiat(
    val rate: BigDecimal?,
    val appCurrency: AppCurrency,
    val balance: BigDecimal? = null,
)