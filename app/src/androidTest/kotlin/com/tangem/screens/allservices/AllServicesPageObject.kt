package com.tangem.screens.allservices

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.AllServicesTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import androidx.compose.ui.test.hasTestTag as withTestTag

class AllServicesPageObject(private val semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<AllServicesPageObject>(semanticsProvider = semanticsProvider) {

    val screenContainer: KNode = child {
        hasTestTag(AllServicesTestTags.SCREEN)
    }

    val addWalletButton: KNode = child {
        hasTestTag(AllServicesTestTags.ADD_WALLET_BUTTON)
    }

    val buyTangemButton: KNode = child {
        hasTestTag(AllServicesTestTags.BUY_TANGEM_BUTTON)
    }

    val cryptoAccountEntry: KNode = child {
        hasTestTag(AllServicesTestTags.entry(CRYPTO_ACCOUNT_ENTRY_KEY))
    }

    val jointAccountEntry: KNode = child {
        hasTestTag(AllServicesTestTags.entry(JOINT_ACCOUNT_ENTRY_KEY))
    }

    val paymentCardEntry: KNode = child {
        hasTestTag(AllServicesTestTags.entry(PAYMENT_CARD_ENTRY_KEY))
    }

    val stakingEntry: KNode = child {
        hasTestTag(AllServicesTestTags.entry(STAKING_ENTRY_KEY))
    }

    val yieldModeEntry: KNode = child {
        hasTestTag(AllServicesTestTags.entry(YIELD_MODE_ENTRY_KEY))
    }

    fun scrollToStakingEntry() = scrollToEntry(STAKING_ENTRY_KEY)

    fun scrollToYieldModeEntry() = scrollToEntry(YIELD_MODE_ENTRY_KEY)

    @OptIn(ExperimentalTestApi::class)
    private fun scrollToEntry(key: String) {
        semanticsProvider.onNode(hasScrollToNodeAction() and hasAnyAncestor(withTestTag(AllServicesTestTags.SCREEN)))
            .performScrollToNode(withTestTag(AllServicesTestTags.entry(key)))
    }

    val accountSectionTitle: KNode = child {
        hasTestTag(AllServicesTestTags.sectionTitle(ACCOUNT_SECTION_KEY))
    }

    private companion object {
        const val CRYPTO_ACCOUNT_ENTRY_KEY = "crypto_account"
        const val JOINT_ACCOUNT_ENTRY_KEY = "joint_account"
        const val PAYMENT_CARD_ENTRY_KEY = "payment_card"
        const val STAKING_ENTRY_KEY = "staking"
        const val YIELD_MODE_ENTRY_KEY = "yield_mode"
        const val ACCOUNT_SECTION_KEY = "account"
    }
}

internal fun BaseTestCase.onAllServicesScreen(function: AllServicesPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)