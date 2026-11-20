package com.tangem.domain.collectibles.utils

import com.tangem.utils.StringsSigns.NUMBER_SIGN

fun createCollectibleNftTitle(year: String?, serialNumber: String?, cardName: String?): String = listOfNotNull(
    year,
    serialNumber?.let { "$NUMBER_SIGN$it" },
    cardName,
).joinToString(separator = " ")