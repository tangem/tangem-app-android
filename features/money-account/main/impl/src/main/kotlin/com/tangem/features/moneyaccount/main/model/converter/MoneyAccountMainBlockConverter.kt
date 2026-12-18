package com.tangem.features.moneyaccount.main.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.getJavaCurrencyByCode
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import com.tangem.utils.converter.Converter

internal class MoneyAccountMainBlockConverter(
    private val moneyAccountIntents: MoneyAccountMainBlockIntents,
) : Converter<AccountStatus.Money, MoneyAccountMainUM> {

    override fun convert(value: AccountStatus.Money): MoneyAccountMainUM {
        val userWalletId = value.account.userWalletId
        return when (val statusValue = value.value) {
            is MoneyAccountStatusValue.Empty,
            is MoneyAccountStatusValue.Error,
            -> MoneyAccountMainUM.Empty
            is MoneyAccountStatusValue.Onboarding.NotStarted -> MoneyAccountMainUM.NotStarted(
                onDetailsClick = { moneyAccountIntents.onMoneyAccountNotStartedClicked(userWalletId = userWalletId) },
            )
            is MoneyAccountStatusValue.Onboarding.Activating -> MoneyAccountMainUM.Onboarding(
                subtitle = resourceReference(statusValue.step.subtitleRes()),
                onClick = statusValue.step.onClick(),
            )
            is MoneyAccountStatusValue.Onboarding.ActionRequired -> MoneyAccountMainUM.Onboarding(
                subtitle = resourceReference(R.string.tangempay_action_required_title),
                isActionRequired = true,
                onClick = statusValue.onClick(userWalletId = userWalletId),
            )
            is MoneyAccountStatusValue.Onboarding.Failed -> MoneyAccountMainUM.Failed(
                subtitle = resourceReference(R.string.money_account_main_status_failed),
                onClick = {
                    moneyAccountIntents.onMoneyAccountFailedClicked(
                        userWalletId = userWalletId,
                        customerId = statusValue.customerId,
                    )
                },
            )
            is MoneyAccountStatusValue.Account.Active -> statusValue.toUM(
                userWalletId = userWalletId,
                currency = value.account.currency,
            )
        }
    }

    private fun MoneyAccountStatusValue.Onboarding.ActionRequired.onClick(userWalletId: UserWalletId): () -> Unit {
        return when (val action = action) {
            is MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms -> {
                {
                    moneyAccountIntents.onMoneyAccountAcceptTermsClicked(
                        userWalletId = userWalletId,
                        orderId = orderId,
                        termsDocuments = action.termsDocuments,
                    )
                }
            }
            is MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteVerification -> {
                {
                    moneyAccountIntents.onMoneyAccountCompleteVerificationClicked(
                        userWalletId = userWalletId,
                        orderId = orderId,
                        verificationUrl = action.verificationUrl,
                    )
                }
            }
            MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteAdditionalKyc -> {
                { moneyAccountIntents.onMoneyAccountCompleteAdditionalKycClicked(userWalletId = userWalletId) }
            }
            MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage -> {
                {
                    moneyAccountIntents.onMoneyAccountSignWalletMessageClicked(
                        userWalletId = userWalletId,
                        orderId = orderId,
                    )
                }
            }
        }
    }

    private fun MoneyAccountStatusValue.Onboarding.Activating.Step.onClick(): () -> Unit = when (this) {
        MoneyAccountStatusValue.Onboarding.Activating.Step.VERIFICATION -> {
            moneyAccountIntents::onMoneyAccountVerificationClicked
        }
        MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
        MoneyAccountStatusValue.Onboarding.Activating.Step.AWAITING_DEPOSIT,
        -> moneyAccountIntents::onMoneyAccountActivatingClicked
    }

    private fun MoneyAccountStatusValue.Onboarding.Activating.Step.subtitleRes(): Int = when (this) {
        MoneyAccountStatusValue.Onboarding.Activating.Step.VERIFICATION -> {
            R.string.money_account_main_status_verification
        }
        MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING -> R.string.money_account_main_status_activating
        MoneyAccountStatusValue.Onboarding.Activating.Step.AWAITING_DEPOSIT -> {
            R.string.money_account_main_status_awaiting_deposit
        }
    }

    private fun MoneyAccountStatusValue.Account.Active.toUM(
        userWalletId: UserWalletId,
        currency: MoneyAccountCurrency,
    ): MoneyAccountMainUM {
        val subtitleRes = when {
            isKycAdditionalInfoRequired -> R.string.tangempay_action_required_title
            currency == MoneyAccountCurrency.EUR -> currency.transferRailRes()
            cryptoCurrencyStatus?.value?.yieldSupply != null -> R.string.money_account_main_status_yield_mode_enabled
            else -> R.string.money_account_main_status_yield_mode_disabled
        }
        return MoneyAccountMainUM.Content(
            subtitle = resourceReference(subtitleRes),
            balance = balance?.toUM(source),
            isActionRequired = isKycAdditionalInfoRequired,
            onClick = { moneyAccountIntents.onMoneyAccountClicked(userWalletId) },
        )
    }

    private fun MoneyAccountStatusValue.Balance.toUM(source: StatusSource): MoneyAccountMainUM.BalanceUM {
        val currency = getJavaCurrencyByCode(currencyCode)
        return MoneyAccountMainUM.BalanceUM(
            amount = stringReference(
                displayedAmount.format {
                    fiat(
                        fiatCurrencyCode = currency.currencyCode,
                        fiatCurrencySymbol = currency.symbol,
                    )
                },
            ),
            currency = stringReference(currencyCode),
            isFlickering = source == StatusSource.CACHE,
            isFromCache = source == StatusSource.ONLY_CACHE,
        )
    }
}