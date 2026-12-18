package com.tangem.data.tangempay.store

import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class MoonpayWithdrawRecipientDM(
    @SerialName("currency") val currency: String? = null,
    @SerialName("rail") val rail: String? = null,
    @SerialName("is_third_party") val isThirdParty: Boolean,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("business_name") val businessName: String? = null,
    @SerialName("beneficiary_address") val beneficiaryAddress: PostalAddressDM? = null,
    @SerialName("bank_name") val bankName: String? = null,
    @SerialName("bank_address") val bankAddress: PostalAddressDM? = null,
    @SerialName("account_number") val accountNumber: String,
    @SerialName("routing_number") val routingNumber: String? = null,
    @SerialName("account_type") val accountType: String? = null,
)

@Serializable
internal data class PostalAddressDM(
    @SerialName("line1") val line1: String,
    @SerialName("line2") val line2: String? = null,
    @SerialName("city") val city: String,
    @SerialName("region") val region: String,
    @SerialName("postal_code") val postalCode: String,
    @SerialName("country_code") val countryCode: String,
)

internal fun BankAccountDetails.toDataModel(): MoonpayWithdrawRecipientDM {
    val individual = beneficiary as? Beneficiary.Individual
    return MoonpayWithdrawRecipientDM(
        currency = currency,
        rail = rail?.name,
        isThirdParty = isThirdParty,
        firstName = individual?.firstName,
        lastName = individual?.lastName,
        businessName = (beneficiary as? Beneficiary.Business)?.name,
        beneficiaryAddress = beneficiaryAddress?.toDataModel(),
        bankName = bankName,
        bankAddress = bankAddress?.toDataModel(),
        accountNumber = accountNumber,
        routingNumber = routingNumber,
        accountType = accountType?.name,
    )
}

internal fun MoonpayWithdrawRecipientDM.toDomainModel(): BankAccountDetails? {
    val beneficiary = when {
        businessName != null -> Beneficiary.Business(name = businessName)
        firstName != null && lastName != null -> Beneficiary.Individual(firstName = firstName, lastName = lastName)
        else -> return null
    }
    return BankAccountDetails(
        currency = currency,
        rail = BankRail.entries.firstOrNull { it.name == rail },
        isThirdParty = isThirdParty,
        beneficiary = beneficiary,
        beneficiaryAddress = beneficiaryAddress?.toDomainModel(),
        bankName = bankName,
        bankAddress = bankAddress?.toDomainModel(),
        accountNumber = accountNumber,
        routingNumber = routingNumber,
        accountType = BankAccountType.entries.firstOrNull { it.name == accountType },
    )
}

private fun PostalAddress.toDataModel() = PostalAddressDM(
    line1 = line1,
    line2 = line2,
    city = city,
    region = region,
    postalCode = postalCode,
    countryCode = countryCode,
)

private fun PostalAddressDM.toDomainModel() = PostalAddress(
    line1 = line1,
    line2 = line2,
    city = city,
    region = region,
    postalCode = postalCode,
    countryCode = countryCode,
)