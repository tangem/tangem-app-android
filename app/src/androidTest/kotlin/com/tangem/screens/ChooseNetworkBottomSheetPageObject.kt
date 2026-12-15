package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R
import com.tangem.core.ui.test.ChooseNetworkBottomSheetTestTags
import com.tangem.core.ui.test.TopNavigationTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasText as withText

class ChooseNetworkBottomSheetPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<ChooseNetworkBottomSheetPageObject>(semanticsProvider = semanticsProvider) {

    val title: KNode = child {
        hasTestTag(TopNavigationTestTags.TITLE)
        hasText(getResourceString(R.string.common_choose_network))
        useUnmergedTree = true
    }

    val closeButton: KNode = child {
        hasTestTag(TopNavigationTestTags.CLOSE_BUTTON)
        useUnmergedTree = true
    }

    fun networkItem(name: String, type: String? = null): KNode = child {
        hasTestTag(ChooseNetworkBottomSheetTestTags.NETWORK_ITEM)
        hasAnyDescendant(withText(name))
        if (!type.isNullOrBlank()) {
            hasAnyDescendant(withText(type, ignoreCase = true))
        }
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onChooseNetworkBottomSheet(function: ChooseNetworkBottomSheetPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)