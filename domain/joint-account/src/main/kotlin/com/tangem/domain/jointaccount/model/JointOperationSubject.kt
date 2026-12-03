package com.tangem.domain.jointaccount.model

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What a joint operation does, decoded from its `SafeTx` and matched to a currency the account holds. Sealed so a
 * place that reads a recipient or an amount cannot be handed a Yield Mode operation by mistake.
 */
sealed interface JointOperationSubject {

    val currency: CryptoCurrency
}