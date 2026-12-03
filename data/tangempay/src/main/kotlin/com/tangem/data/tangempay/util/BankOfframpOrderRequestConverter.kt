package com.tangem.data.tangempay.util

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderRequest
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.ClabeValidator
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.spend.datasource.tangempay.models.request.BankOfframpPlaceOrderRequest
import com.tangem.utils.converter.Converter

/**
 * Builds the create-order body. A saved recipient is sent by id alone; a new one is described in full, and the
 * backend requires every field its rail asks for while the domain model allows a recipient to be partial — so
 * anything missing, or a CLABE that fails its check digit, ends the call as [BankOfframpError.Validation] instead of
 * reaching the wire half-filled.
 */
internal object BankOfframpOrderRequestConverter :
    Converter<BankOfframpOrderRequest, Either<BankOfframpError, BankOfframpPlaceOrderRequest>> {

    private const val INDIVIDUAL_TYPE = "INDIVIDUAL"
    private const val BUSINESS_TYPE = "BUSINESS"
    private const val SPEI_CURRENCY = "MXN"

    override fun convert(value: BankOfframpOrderRequest): Either<BankOfframpError, BankOfframpPlaceOrderRequest> =
        either {
            val data = when (val recipient = value.recipient) {
                is BankOfframpRecipient.Saved -> data(request = value, bankAccountId = recipient.bankAccountId)
                is BankOfframpRecipient.New -> data(
                    request = value,
                    bankAccount = convertBankAccount(details = recipient.details, rail = value.rail).bind(),
                )
            }
            BankOfframpPlaceOrderRequest(data = data)
        }

    private fun data(
        request: BankOfframpOrderRequest,
        bankAccountId: String? = null,
        bankAccount: BankOfframpPlaceOrderRequest.BankAccount? = null,
    ) = BankOfframpPlaceOrderRequest.Data(
        chainId = request.chainId,
        amountInCents = request.amountInCents,
        tokenContractAddress = request.tokenContractAddress,
        bankAccountId = bankAccountId,
        bankAccount = bankAccount,
    )

    /** The rail comes from the route the customer picked, not from the recipient the wizard has just described. */
    fun convertBankAccount(
        details: BankAccountDetails,
        rail: BankRail,
    ): Either<BankOfframpError, BankOfframpPlaceOrderRequest.BankAccount> = either {
        BankOfframpPlaceOrderRequest.BankAccount(
            details = when (rail) {
                BankRail.ACH, BankRail.WIRE -> convertUsDetails(details = details, rail = rail)
                BankRail.SPEI -> convertSpeiDetails(details)
                BankRail.SEPA -> raise(
                    BankOfframpError.Unknown(
                        cause = IllegalArgumentException("A SEPA recipient is sent with the MoonPay order"),
                    ),
                )
            },
        )
    }

    private fun Raise<BankOfframpError>.convertUsDetails(details: BankAccountDetails, rail: BankRail) =
        BankOfframpPlaceOrderRequest.Details(
            currency = required(details.currency),
            rail = rail.name,
            isThirdParty = details.isThirdParty,
            beneficiary = convertBeneficiary(details.beneficiary),
            beneficiaryAddress = convertAddress(required(details.beneficiaryAddress)),
            bankName = required(details.bankName),
            bankAddress = convertAddress(required(details.bankAddress)),
            accountNumber = details.accountNumber,
            routingNumber = required(details.routingNumber),
            bankAccountType = required(details.accountType).name,
        )

    private fun Raise<BankOfframpError>.convertSpeiDetails(
        details: BankAccountDetails,
    ): BankOfframpPlaceOrderRequest.Details {
        ensure(ClabeValidator.isValid(details.accountNumber)) { BankOfframpError.Validation }
        return BankOfframpPlaceOrderRequest.Details(
            currency = SPEI_CURRENCY,
            rail = BankRail.SPEI.name,
            isThirdParty = details.isThirdParty,
            beneficiary = convertBeneficiary(details.beneficiary),
            accountNumber = details.accountNumber,
        )
    }

    private fun convertBeneficiary(value: Beneficiary) = when (value) {
        is Beneficiary.Individual -> BankOfframpPlaceOrderRequest.Beneficiary(
            type = INDIVIDUAL_TYPE,
            firstName = value.firstName,
            lastName = value.lastName,
        )
        is Beneficiary.Business -> BankOfframpPlaceOrderRequest.Beneficiary(
            type = BUSINESS_TYPE,
            businessName = value.name,
        )
    }

    private fun convertAddress(value: PostalAddress) = BankOfframpPlaceOrderRequest.Address(
        line1 = value.line1,
        line2 = value.line2,
        city = value.city,
        region = value.region,
        postalCode = value.postalCode,
        countryCode = value.countryCode,
    )

    private fun <T : Any> Raise<BankOfframpError>.required(value: T?): T =
        ensureNotNull(value) { BankOfframpError.Validation }
}