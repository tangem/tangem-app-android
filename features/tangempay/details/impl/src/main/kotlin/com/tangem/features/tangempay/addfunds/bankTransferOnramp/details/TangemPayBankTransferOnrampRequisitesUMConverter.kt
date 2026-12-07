package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import androidx.annotation.StringRes
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.RequisiteUM
import com.tangem.features.tangempay.details.impl.R
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

private const val IBAN_GROUP_SIZE = 4

internal class TangemPayBankTransferOnrampRequisitesUMConverter(
    private val onCopyClick: (field: RequisiteField, value: String) -> Unit,
) : Converter<BankCredentials, ImmutableList<RequisiteUM>> {

    override fun convert(value: BankCredentials): ImmutableList<RequisiteUM> {
        val requisites = when {
            value.isSpei -> speiRequisites(value)
            value.isSepa -> sepaRequisites(value)
            else -> usRequisites(value)
        }
        return requisites.toImmutableList()
    }

    private fun speiRequisites(value: BankCredentials): List<RequisiteUM> = listOfNotNull(
        requisite(
            field = RequisiteField.CLABE,
            titleId = R.string.virtual_account_requisites_clabe,
            value = value.accountNumber,
        ),
    )

    private fun sepaRequisites(value: BankCredentials): List<RequisiteUM> = listOfNotNull(
        requisite(
            field = RequisiteField.BENEFICIARY_NAME,
            titleId = R.string.virtual_account_requisites_beneficiary_name,
            value = value.beneficiaryName,
        ),
        requisite(
            field = RequisiteField.IBAN,
            titleId = R.string.virtual_account_requisites_iban,
            value = value.iban.orEmpty(),
            shownValue = value.iban.orEmpty().chunked(IBAN_GROUP_SIZE).joinToString(separator = " "),
        ),
        requisite(
            field = RequisiteField.BIC,
            titleId = R.string.virtual_account_requisites_bic,
            value = value.bic.orEmpty(),
        ),
        requisite(
            field = RequisiteField.BANK_NAME,
            titleId = R.string.virtual_account_requisites_bank_name,
            value = value.beneficiaryBankName,
        ),
        requisite(
            field = RequisiteField.BANK_ADDRESS,
            titleId = R.string.virtual_account_requisites_bank_address,
            value = value.beneficiaryBankAddress,
        ),
        requisite(
            field = RequisiteField.PAYMENT_REFERENCE,
            titleId = R.string.virtual_account_requisites_reference,
            value = value.paymentReference.orEmpty(),
        ),
    )

    private fun usRequisites(value: BankCredentials): List<RequisiteUM> = listOfNotNull(
        requisite(
            field = RequisiteField.ACCOUNT_NUMBER,
            titleId = R.string.virtual_account_requisites_account_number,
            value = value.accountNumber,
        ),
        requisite(
            field = RequisiteField.ROUTING_NUMBER,
            titleId = R.string.virtual_account_requisites_routing_number,
            value = value.routingNumber,
        ),
        requisite(
            field = RequisiteField.BENEFICIARY_NAME,
            titleId = R.string.virtual_account_requisites_beneficiary_name,
            value = value.beneficiaryName,
        ),
        requisite(
            field = RequisiteField.BENEFICIARY_ADDRESS,
            titleId = R.string.virtual_account_requisites_beneficiary_address,
            value = value.beneficiaryAddress,
        ),
        requisite(
            field = RequisiteField.BANK_NAME,
            titleId = R.string.virtual_account_requisites_bank_name,
            value = value.beneficiaryBankName,
        ),
        requisite(
            field = RequisiteField.BANK_ADDRESS,
            titleId = R.string.virtual_account_requisites_bank_address,
            value = value.beneficiaryBankAddress,
        ),
    )

    private fun requisite(
        field: RequisiteField,
        @StringRes titleId: Int,
        value: String,
        shownValue: String = value,
    ): RequisiteUM? {
        if (value.isBlank()) return null
        return RequisiteUM(
            key = field.label,
            title = resourceReference(titleId),
            value = shownValue,
            copyValue = value,
            onCopyClick = { onCopyClick(field, value) },
        )
    }
}