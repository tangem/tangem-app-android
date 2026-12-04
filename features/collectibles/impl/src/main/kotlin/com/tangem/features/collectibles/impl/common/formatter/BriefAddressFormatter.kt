package com.tangem.features.collectibles.impl.common.formatter

import com.tangem.utils.toBriefAddressFormat

private const val BRIEF_START_CHARS_COUNT = 3
private const val BRIEF_END_CHARS_COUNT = 4

internal fun String.toBriefAddress(): String = toBriefAddressFormat(
    startCharsCount = BRIEF_START_CHARS_COUNT,
    endCharsCount = BRIEF_END_CHARS_COUNT,
)