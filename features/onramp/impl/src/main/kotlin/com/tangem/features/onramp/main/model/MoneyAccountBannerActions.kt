package com.tangem.features.onramp.main.model

import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.features.marketing.api.MoneyAccountBannerAction

internal fun MoneyAccountStatusValue.toBannerAction(): MoneyAccountBannerAction? = when (this) {
    is MoneyAccountStatusValue.Account -> MoneyAccountBannerAction.CONTINUE
    is MoneyAccountStatusValue.Onboarding -> MoneyAccountBannerAction.ACTIVATE
    MoneyAccountStatusValue.Empty,
    MoneyAccountStatusValue.Unknown,
    is MoneyAccountStatusValue.Error,
    -> null
}