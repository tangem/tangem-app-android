package com.tangem.features.collectibles.impl.common.formatter

import com.tangem.utils.StringsSigns.DOT
import com.tangem.utils.StringsSigns.NUMBER_SIGN

/**
 * Names a collectible card the same way on every screen: `{year} #{serial} {card name}` on the first line,
 * `{grading company} {grade} • {insured value}` on the second. A missing part is skipped with its separator;
 * the backend already falls back when the provider has no card name or grade.
 */
internal object CollectibleCardNameFormatter {

    fun title(year: String?, serialNumber: String?, cardName: String?): String = listOfNotNull(
        year?.takeIf(String::isNotBlank),
        serialNumber?.takeIf(String::isNotBlank)?.let { "$NUMBER_SIGN$it" },
        cardName?.takeIf(String::isNotBlank),
    ).joinToString(separator = " ")

    fun grade(gradingCompany: String?, gradeNum: String?): String? = listOfNotNull(
        gradingCompany?.takeIf(String::isNotBlank),
        gradeNum?.takeIf(String::isNotBlank),
    )
        .joinToString(separator = " ")
        .ifEmpty { null }

    fun subtitle(grade: String?, insuredValue: String?): String = listOfNotNull(
        grade?.takeIf(String::isNotBlank),
        insuredValue?.takeIf(String::isNotBlank),
    ).joinToString(separator = " $DOT ")
}