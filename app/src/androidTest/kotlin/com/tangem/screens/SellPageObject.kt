package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R
import com.tangem.core.ui.test.*
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString

class SellPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<SellPageObject>(semanticsProvider = semanticsProvider) {

    val title: KNode = child {
        hasTestTag(TopAppBarTestTags.TITLE)
        hasText(getResourceString(R.string.common_sell))
        useUnmergedTree = true
    }

}

internal fun BaseTestCase.onSellScreen(function: SellPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)