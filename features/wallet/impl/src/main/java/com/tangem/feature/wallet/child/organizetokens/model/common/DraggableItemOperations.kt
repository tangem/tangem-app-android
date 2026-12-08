package com.tangem.feature.wallet.child.organizetokens.model.common

import com.tangem.feature.wallet.child.organizetokens.entity.OrganizeRowItemUM

internal fun getGroupPlaceholder(index: Int, accountId: String = ""): OrganizeRowItemUM.Placeholder {
    return OrganizeRowItemUM.Placeholder(
        id = "placeholder_${accountId}_${index.inc()}",
        accountId = accountId,
    )
}