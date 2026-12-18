package com.tangem.data.moneyaccount.converter

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.Action as RequiredAction
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.Activating.Step as ActivatingStep
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.Failed.Reason as FailureReason
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM.ActionRequired.ActionDM as RequiredActionDM
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM.ActionRequired.TermsDocumentDM
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM.Activating.StepDM as ActivatingStepDM
import com.tangem.spend.datasource.tangempay.entity.MoneyAccountStatusValueDM.Failed.ReasonDM as FailureReasonDM
import com.tangem.utils.converter.Converter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class MoneyAccountStatusValueDMConverter @Inject constructor(
    private val moneyAccountCurrencyFactory: MoneyAccountCurrencyFactory,
) : Converter<MoneyAccountStatusValue, MoneyAccountStatusValueDM?> {

    override fun convert(value: MoneyAccountStatusValue): MoneyAccountStatusValueDM? {
        return when (value) {
            is MoneyAccountStatusValue.Empty,
            is MoneyAccountStatusValue.Onboarding.NotStarted,
            -> MoneyAccountStatusValueDM.Empty
            is MoneyAccountStatusValue.Onboarding.Activating -> MoneyAccountStatusValueDM.Activating(
                customerId = value.customerId,
                step = value.step.toDM(),
            )
            is MoneyAccountStatusValue.Onboarding.ActionRequired -> MoneyAccountStatusValueDM.ActionRequired(
                customerId = value.customerId,
                orderId = value.orderId,
                action = value.action.toDM(),
            )
            is MoneyAccountStatusValue.Onboarding.Failed -> MoneyAccountStatusValueDM.Failed(
                customerId = value.customerId,
                reason = value.reason.toDM(),
            )
            is MoneyAccountStatusValue.Account.Active -> MoneyAccountStatusValueDM.ActiveAccount(
                customerId = value.customerId,
                productInstanceId = value.productInstanceId,
                balance = value.balance?.toDM(),
                isKycAdditionalInfoRequired = value.isKycAdditionalInfoRequired,
            )
            is MoneyAccountStatusValue.Error.ExposedDevice,
            is MoneyAccountStatusValue.Error.Unavailable,
            is MoneyAccountStatusValue.Error.NotSynced,
            -> null
        }
    }

    fun convertBack(
        userWalletId: UserWalletId,
        currency: MoneyAccountCurrency,
        value: MoneyAccountStatusValueDM?,
    ): MoneyAccountStatusValue {
        return when (value) {
            is MoneyAccountStatusValueDM.Empty -> MoneyAccountStatusValue.Empty
            is MoneyAccountStatusValueDM.Activating -> MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.CACHE,
                customerId = value.customerId,
                step = value.step.toDomain(),
            )
            is MoneyAccountStatusValueDM.ActionRequired -> MoneyAccountStatusValue.Onboarding.ActionRequired(
                source = StatusSource.CACHE,
                customerId = value.customerId,
                orderId = value.orderId,
                action = value.action.toDomain(),
            )
            is MoneyAccountStatusValueDM.Failed -> MoneyAccountStatusValue.Onboarding.Failed(
                source = StatusSource.CACHE,
                customerId = value.customerId,
                reason = value.reason?.toDomain() ?: FailureReason.UNKNOWN,
            )
            is MoneyAccountStatusValueDM.ActiveAccount -> value.productInstanceId?.let { productInstanceId ->
                MoneyAccountStatusValue.Account.Active(
                    source = StatusSource.CACHE,
                    cryptoCurrency = moneyAccountCurrencyFactory.create(userWalletId, currency),
                    balance = value.balance?.toDomain(),
                    customerId = value.customerId,
                    productInstanceId = productInstanceId,
                    error = null,
                    isKycAdditionalInfoRequired = value.isKycAdditionalInfoRequired,
                )
            } ?: MoneyAccountStatusValue.Error.Unavailable
            null -> MoneyAccountStatusValue.Error.Unavailable
        }
    }

    private fun ActivatingStep.toDM(): ActivatingStepDM {
        return when (this) {
            ActivatingStep.VERIFICATION -> ActivatingStepDM.VERIFICATION
            ActivatingStep.ISSUING -> ActivatingStepDM.ISSUING
            ActivatingStep.AWAITING_DEPOSIT -> ActivatingStepDM.AWAITING_DEPOSIT
        }
    }

    private fun ActivatingStepDM.toDomain(): ActivatingStep {
        return when (this) {
            ActivatingStepDM.VERIFICATION -> ActivatingStep.VERIFICATION
            ActivatingStepDM.ISSUING -> ActivatingStep.ISSUING
            ActivatingStepDM.AWAITING_DEPOSIT -> ActivatingStep.AWAITING_DEPOSIT
        }
    }

    private fun RequiredAction.toDM(): RequiredActionDM {
        return when (this) {
            is RequiredAction.AcceptTerms -> RequiredActionDM.AcceptTerms(
                termsDocuments = termsDocuments.map { document ->
                    TermsDocumentDM(id = document.id, displayName = document.displayName, url = document.url)
                },
            )
            is RequiredAction.CompleteVerification -> RequiredActionDM.CompleteVerification(
                verificationUrl = verificationUrl,
            )
            RequiredAction.SignWalletMessage -> RequiredActionDM.SignWalletMessage
            RequiredAction.CompleteAdditionalKyc -> RequiredActionDM.CompleteAdditionalKyc
        }
    }

    private fun RequiredActionDM.toDomain(): RequiredAction {
        return when (this) {
            is RequiredActionDM.AcceptTerms -> RequiredAction.AcceptTerms(
                termsDocuments = termsDocuments.map { document ->
                    TermsDocument(id = document.id, displayName = document.displayName, url = document.url)
                },
            )
            is RequiredActionDM.CompleteVerification -> RequiredAction.CompleteVerification(
                verificationUrl = verificationUrl,
            )
            RequiredActionDM.SignWalletMessage -> RequiredAction.SignWalletMessage
            RequiredActionDM.CompleteAdditionalKyc -> RequiredAction.CompleteAdditionalKyc
        }
    }

    private fun FailureReason.toDM(): FailureReasonDM {
        return when (this) {
            FailureReason.REJECTED -> FailureReasonDM.REJECTED
            FailureReason.EXPIRED -> FailureReasonDM.EXPIRED
            FailureReason.TECHNICAL -> FailureReasonDM.TECHNICAL
            FailureReason.UNKNOWN -> FailureReasonDM.UNKNOWN
        }
    }

    private fun FailureReasonDM.toDomain(): FailureReason {
        return when (this) {
            FailureReasonDM.REJECTED -> FailureReason.REJECTED
            FailureReasonDM.EXPIRED -> FailureReason.EXPIRED
            FailureReasonDM.TECHNICAL -> FailureReason.TECHNICAL
            FailureReasonDM.UNKNOWN -> FailureReason.UNKNOWN
        }
    }

    private fun MoneyAccountStatusValue.Balance.toDM(): MoneyAccountStatusValueDM.BalanceDM {
        return MoneyAccountStatusValueDM.BalanceDM(
            cryptoAmount = cryptoAmount,
            depositAddress = depositAddress,
            currencyCode = currencyCode,
            fiatRate = fiatRate,
            fiatRateUSD = fiatRateUSD,
        )
    }

    private fun MoneyAccountStatusValueDM.BalanceDM.toDomain(): MoneyAccountStatusValue.Balance {
        return MoneyAccountStatusValue.Balance(
            cryptoAmount = cryptoAmount,
            depositAddress = depositAddress,
            currencyCode = currencyCode,
            fiatRate = fiatRate,
            fiatRateUSD = fiatRateUSD,
        )
    }
}