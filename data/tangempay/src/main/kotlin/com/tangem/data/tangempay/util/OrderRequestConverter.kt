package com.tangem.data.tangempay.util

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.spend.datasource.tangempay.models.request.OrderRequest
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger

internal object OrderRequestConverter :
    Converter<OrderRequestConverter.Input, Either<TangemPayApiError, OrderRequest>> {

    data class Input(
        val customerWalletAddress: String,
        val request: CustomerOrderRequest,
    )

    override fun convert(value: Input): Either<TangemPayApiError, OrderRequest> = either {
        val address = value.customerWalletAddress
        val data = when (val request = value.request) {
            is CustomerOrderRequest.CardIssue -> convertCardIssue(address = address, request = request)
            is CustomerOrderRequest.PlasticCardIssue -> OrderRequest.PlasticCardIssue(
                customerWalletAddress = address,
                specificationName = request.specificationName,
                embossName = request.order.embossName,
                shippingAddress = ShippingAddressRequestConverter.convert(request.order.shippingAddress),
            )
            is CustomerOrderRequest.PlasticCardReissue -> OrderRequest.PlasticCardReissue(
                customerWalletAddress = address,
                sourceProductInstanceId = request.sourceProductInstanceId,
                embossName = request.order.embossName,
                shippingAddress = ShippingAddressRequestConverter.convert(request.order.shippingAddress),
            )
            is CustomerOrderRequest.CardActivation -> OrderRequest.PlasticCardActivation(
                customerWalletAddress = address,
                productInstanceId = request.order.productInstanceId,
                lastFourDigits = request.order.lastFourDigits,
            )
            is CustomerOrderRequest.TariffPlanTransition -> OrderRequest.TariffPlanTransition(
                customerWalletAddress = address,
                targetTariffPlanId = request.targetTariffPlanId,
                tariffPlanTransitionType = request.transitionType.name,
            )
            is CustomerOrderRequest.SmartContractIssue -> OrderRequest.SmartContractIssue(
                customerWalletAddress = address,
                chainId = request.chainId,
            )
            is CustomerOrderRequest.AccountIssueBankingUsd -> OrderRequest.RainBankingAccountIssue(
                depositAddress = request.depositCredentials.address,
                signature = request.depositCredentials.signature,
            )
            is CustomerOrderRequest.AccountIssueBankingEur -> OrderRequest.MoonpayBankingAccountIssue(
                depositAddress = request.depositCredentials.address,
                signature = request.depositCredentials.signature,
            )
            is CustomerOrderRequest.BankOfframpMoonpay -> convertBankOfframpMoonpay(request)
            is CustomerOrderRequest.Onboarding -> OrderRequest.Onboarding(
                customerWalletAddress = address,
                tariffPlanTransition = request.tariffPlanTransition?.let { transition ->
                    OrderRequest.OnboardingTariffPlanTransition(
                        targetTariffPlanId = transition.targetTariffPlanId,
                        tariffPlanTransitionType = transition.transitionType.name,
                    )
                },
                accountIssueBanking = request.depositCredentials?.let { credentials ->
                    OrderRequest.OnboardingAccountIssueBanking(
                        depositAddress = credentials.address,
                        signature = credentials.signature,
                    )
                },
            )
        }
        OrderRequest(data = data)
    }

    private fun Raise<TangemPayApiError>.convertBankOfframpMoonpay(
        request: CustomerOrderRequest.BankOfframpMoonpay,
    ): OrderRequest.BankOfframpMoonpay = when (val recipient = request.recipient) {
        is BankOfframpRecipient.Saved -> OrderRequest.BankOfframpMoonpay(
            productInstanceId = request.productInstanceId,
            bankAccountId = recipient.bankAccountId,
        )
        is BankOfframpRecipient.New -> OrderRequest.BankOfframpMoonpay(
            productInstanceId = request.productInstanceId,
            bankAccount = convertMoonpayBankAccount(recipient.details),
        )
    }

    private fun Raise<TangemPayApiError>.convertMoonpayBankAccount(
        details: BankAccountDetails,
    ): OrderRequest.MoonpayBankAccount {
        val bankName = ensureNotNull(details.bankName) { incompleteRecipient(field = "bank name") }
        val address = ensureNotNull(details.beneficiaryAddress) { incompleteRecipient(field = "holder address") }
        return OrderRequest.MoonpayBankAccount(
            iban = details.accountNumber,
            bankName = bankName,
            holder = BankOfframpOrderRequestConverter.convertBeneficiary(details.beneficiary),
            holderAddress = OrderRequest.MoonpayHolderAddress(
                street = listOfNotNull(address.line1, address.line2?.takeIf(String::isNotBlank))
                    .joinToString(separator = ", "),
                city = address.city,
                state = address.region,
                postalCode = address.postalCode,
                countryCode = address.countryCode,
            ),
            isThirdParty = details.isThirdParty,
        )
    }

    private fun incompleteRecipient(field: String): TangemPayApiError {
        TangemLogger.e("MoonPay payout recipient has no $field")
        return TangemPayApiError.Unspecified
    }

    private fun Raise<TangemPayApiError>.convertCardIssue(
        address: String,
        request: CustomerOrderRequest.CardIssue,
    ): OrderRequest.Data = when (request.type) {
        OrderType.CARD_ISSUE_VIRTUAL_RAIN -> OrderRequest.VirtualCardIssue(
            customerWalletAddress = address,
            specificationName = request.specificationName,
            deeplinkValue = request.deeplinkValue,
        )
        OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC -> OrderRequest.VirtualCardIssueKyc(
            customerWalletAddress = address,
            specificationName = request.specificationName,
            deeplinkValue = request.deeplinkValue,
        )
        OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC_V2 -> OrderRequest.VirtualCardIssueKycV2(
            customerWalletAddress = address,
            specificationName = request.specificationName,
            deeplinkValue = request.deeplinkValue,
        )
        OrderType.CARD_ISSUE_ADDITIONAL -> OrderRequest.AdditionalCardIssue(
            customerWalletAddress = address,
            specificationName = request.specificationName,
            deeplinkValue = request.deeplinkValue,
        )
        else -> {
            TangemLogger.e("Order type ${request.type} has no card issue request")
            raise(TangemPayApiError.Unspecified)
        }
    }
}