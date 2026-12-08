package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.features.tangempay.details.impl.R
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

internal object TangemPayRequisitesNotesUMConverter : Converter<BankCredentials, ImmutableList<TextReference>> {

    override fun convert(value: BankCredentials): ImmutableList<TextReference> {
        if (!value.isSepa) return persistentListOf()
        return listOfNotNull(
            resourceReference(R.string.tangempay_bank_transfer_details_reference_warning)
                .takeUnless { value.paymentReference.isNullOrBlank() },
            resourceReference(R.string.tangempay_bank_transfer_details_first_party_notice),
        ).toImmutableList()
    }
}