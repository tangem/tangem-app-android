package com.tangem.data.tangempay.util

import arrow.core.getOrElse
import com.tangem.data.tangempay.converter.TangemPayTariffPlanConverter
import com.tangem.domain.models.account.CardDisplayName
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.TangemPayCustomerTariffPlan
import com.tangem.domain.models.account.TangemPayTariffPlan
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardLimit
import com.tangem.domain.models.tangempay.TangemPayCardLimitPeriod
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.model.CustomerInfo.CardInfo
import com.tangem.domain.tangempay.model.CustomerInfo.ProductInstance
import com.tangem.domain.tangempay.model.CustomerInfo.ProductInstance.SpecificationDataType
import com.tangem.domain.tangempay.model.CustomerInfo.ProductInstance.Status
import com.tangem.spend.datasource.tangempay.models.response.BalanceResponse
import com.tangem.spend.datasource.tangempay.models.response.CustomerMeResponse
import com.tangem.spend.datasource.tangempay.models.response.FiatBalance
import com.tangem.utils.converter.Converter
import org.joda.time.DateTime

internal object CustomerInfoConverter : Converter<CustomerMeResponse.Result, CustomerInfo> {
    override fun convert(value: CustomerMeResponse.Result): CustomerInfo {
        val kycStatus = KycStatus.fromString(status = value.kyc?.status)
        val fiatBalance = value.balance?.fiat

        val productInstances = value.productInstances.map { it.toDomain() }
        val cards = value.cards.mapNotNull { it.toDomain() }

        return CustomerInfo(
            customerId = value.id,
            paymentAccount = value.paymentAccount?.toDomain(),
            productInstances = productInstances,
            cards = cards,
            kycStatus = kycStatus,
            state = CustomerInfo.State.fromString(value.state),
            fiatBalance = fiatBalance?.toDomain(),
            tariffPlan = value.customerTariffPlan?.toDomain(),
            networks = value.balance?.networks.orEmpty().map { it.toDomain() },
            country = value.profile?.country,
            phoneMask = value.profile?.phoneMask,
            email = value.profile?.email,
            embossName = cards.firstNotNullOfOrNull(CardInfo::embossName),
        )
    }

    private fun CustomerMeResponse.PaymentAccount.toDomain() = CustomerInfo.PaymentAccount(
        id = id,
        address = address,
        customerWalletAddress = customerWalletAddress,
    )

    private fun CustomerMeResponse.CustomerTariffPlan.toDomain(): TangemPayCustomerTariffPlan? {
        val plan = tariffPlan?.toDomain() ?: return null
        return TangemPayCustomerTariffPlan(
            status = TangemPayCustomerTariffPlan.Status.fromString(status),
            source = TangemPayCustomerTariffPlan.Source.fromString(source),
            plan = plan,
            nextBillingAt = nextBillingAt.toDateTimeOrNull(),
            pendingPlan = pendingTariffPlan?.toDomain(),
            pendingTransitionAt = pendingTransitionAt.toDateTimeOrNull(),
        )
    }

    private fun CustomerMeResponse.TariffPlan.toDomain(): TangemPayTariffPlan? =
        TangemPayTariffPlanConverter.convert(this)

    private fun CustomerMeResponse.ProductInstance.toDomain(): ProductInstance {
        val status = status.toDomain()
        val cardFrozenState = when (status) {
            Status.ACTIVE -> TangemPayCardFrozenState.Unfrozen
            else -> TangemPayCardFrozenState.Frozen
        }
        val name = displayName?.ifEmpty { null }
        return ProductInstance(
            id = id,
            cardId = cardId.orEmpty(),
            frozenState = cardFrozenState,
            status = status,
            displayName = if (name != null) CardDisplayName(name).getOrElse { null } else null,
            actualCardLimit = actualCardLimit?.parseCardLimit(),
            adminCardLimit = adminCardLimit?.parseCardLimit(),
            specificationDataType = specificationDataType.toDomain(),
            paymentAccountType = ProductInstance.PaymentAccountType.fromString(paymentAccountType),
            bankingAccountCurrency = bankingAccountCurrency?.let(ProductInstance.BankingAccountCurrency::fromString),
        )
    }

    private fun CustomerMeResponse.Card.toDomain(): CardInfo? {
        return CardInfo(
            cardId = id ?: return null,
            cardStatus = TangemPayCard.Status.fromString(cardStatus),
            lastFourDigits = cardNumberEnd,
            isPinSet = isPinSet == true,
            images = images.orEmpty().mapNotNull { tangemPayImageOrNull(it.type, it.url) },
            embossName = embossName?.trim()?.ifEmpty { null },
            cardType = TangemPayCardType.fromString(cardType),
        )
    }

    private fun CustomerMeResponse.CardLimit.parseCardLimit(): TangemPayCardLimit {
        return TangemPayCardLimit(
            amount = amount,
            period = TangemPayCardLimitPeriod.fromString(periodType),
        )
    }

    private fun FiatBalance.toDomain() = PaymentAccountStatusValue.FiatBalance(
        availableBalance = availableBalance,
        currency = currency,
    )

    private fun CustomerMeResponse.ProductInstance.Status.toDomain(): Status = when (this) {
        CustomerMeResponse.ProductInstance.Status.NEW -> Status.NEW
        CustomerMeResponse.ProductInstance.Status.READY_FOR_MANUFACTURING -> Status.READY_FOR_MANUFACTURING
        CustomerMeResponse.ProductInstance.Status.MANUFACTURING -> Status.MANUFACTURING
        CustomerMeResponse.ProductInstance.Status.SENT_TO_DELIVERY -> Status.SENT_TO_DELIVERY
        CustomerMeResponse.ProductInstance.Status.DELIVERED -> Status.DELIVERED
        CustomerMeResponse.ProductInstance.Status.ACTIVATING -> Status.ACTIVATING
        CustomerMeResponse.ProductInstance.Status.ACTIVE -> Status.ACTIVE
        CustomerMeResponse.ProductInstance.Status.BLOCKED -> Status.BLOCKED
        CustomerMeResponse.ProductInstance.Status.DEACTIVATING -> Status.DEACTIVATING
        CustomerMeResponse.ProductInstance.Status.DEACTIVATED -> Status.DEACTIVATED
        CustomerMeResponse.ProductInstance.Status.CANCELED -> Status.CANCELED
        CustomerMeResponse.ProductInstance.Status.UNKNOWN -> Status.UNKNOWN
    }

    private fun CustomerMeResponse.ProductInstance.SpecificationDataType.toDomain(): SpecificationDataType =
        when (this) {
            CustomerMeResponse.ProductInstance.SpecificationDataType.ACCOUNT -> SpecificationDataType.ACCOUNT
            CustomerMeResponse.ProductInstance.SpecificationDataType.CARD -> SpecificationDataType.CARD
            CustomerMeResponse.ProductInstance.SpecificationDataType.UNKNOWN -> SpecificationDataType.UNKNOWN
        }

    private fun String?.toDateTimeOrNull(): DateTime? = this?.let { runCatching { DateTime.parse(it) }.getOrNull() }

    private fun BalanceResponse.NetworkResponse.toDomain() = CustomerInfo.NetworkInfo(
        name = name,
        chainId = chainId,
        isTestnet = isTestnet,
        status = CustomerInfo.NetworkInfo.Status.fromWire(status),
        depositAddress = depositAddress,
        tokens = tokens.map { it.toDomain() },
    )

    private fun BalanceResponse.NetworkTokenResponse.toDomain() = CustomerInfo.NetworkInfo.Token(
        symbol = token,
        contractAddress = tokenContractAddress,
        availableForWithdrawal = availableForWithdrawal,
    )
}