package com.tangem.common.ui.account

import androidx.compose.runtime.Immutable
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.account.MoneyAccountCurrency

/**
 * A sealed interface representing the title of an account, which can be either a simple text
 * or a more complex account representation with a prefix, name, and icon.
 */
@Immutable
sealed interface AccountTitleUM {

    /** Represents a simple text title. */
    data class Text(
        val title: TextReference,
    ) : AccountTitleUM

    /** Represents an account with a prefix, name, and icon. */
    data class Account(
        val prefixText: TextReference,
        val name: TextReference,
        val icon: AccountIconUM,
    ) : AccountTitleUM {
        companion object {
            fun payment(prefixText: TextReference = TextReference.EMPTY): Account {
                return Account(
                    prefixText = prefixText,
                    name = resourceReference(R.string.tangempay_payment_account),
                    icon = AccountIconUM.Payment,
                )
            }

            fun prediction(prefixText: TextReference = TextReference.EMPTY): Account {
                return Account(
                    prefixText = prefixText,
                    name = resourceReference(R.string.prediction_account_title),
                    icon = AccountIconUM.Prediction,
                )
            }

            fun collectibles(prefixText: TextReference = TextReference.EMPTY): Account {
                return Account(
                    prefixText = prefixText,
                    name = resourceReference(R.string.collectibles_main_title),
                    icon = AccountIconUM.Collectibles,
                )
            }

            fun moneyAccount(currency: MoneyAccountCurrency, prefixText: TextReference = TextReference.EMPTY): Account {
                return Account(
                    prefixText = prefixText,
                    name = when (currency) {
                        MoneyAccountCurrency.USD -> resourceReference(R.string.money_account_main_name)
                        MoneyAccountCurrency.EUR -> resourceReference(R.string.money_account_eur_main_name)
                    },
                    icon = AccountIconUM.Money(currency),
                )
            }
        }
    }
}