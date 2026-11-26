package com.tangem.features.account.entry

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.account.Account

// TODO: Remove once account hosts its inner screens in its own childStack instead of the root stack
internal sealed interface AccountInnerRoute : FeatureEntry {

    data class EditAccount(
        val account: Account.Personal,
    ) : AccountInnerRoute
}