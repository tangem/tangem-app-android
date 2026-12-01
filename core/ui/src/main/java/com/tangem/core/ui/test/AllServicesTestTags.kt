package com.tangem.core.ui.test

object AllServicesTestTags {
    const val SCREEN = "ALL_SERVICES_SCREEN"
    const val ADD_WALLET_BUTTON = "ALL_SERVICES_ADD_WALLET_BUTTON"
    const val BUY_TANGEM_BUTTON = "ALL_SERVICES_BUY_TANGEM_BUTTON"

    fun entry(key: String): String = "ALL_SERVICES_ENTRY_$key"

    fun sectionTitle(key: String): String = "ALL_SERVICES_SECTION_TITLE_$key"
}