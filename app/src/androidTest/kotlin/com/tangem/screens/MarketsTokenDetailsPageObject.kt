package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasText as withText
import com.tangem.core.res.R as CoreResR

class MarketsTokenDetailsPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<MarketsTokenDetailsPageObject>(semanticsProvider = semanticsProvider) {

    val addFundsButton: KNode = child {
        hasText(getResourceString(CoreResR.string.common_add_funds))
        hasClickAction()
    }

    val inYourPortfolioBlock: KNode = child {
        hasText(getResourceString(CoreResR.string.markets_portfolio_block_subtitle), substring = true)
        useUnmergedTree = true
    }

    fun tokenWithTitle(title: String): KNode = child {
        hasAnyChild(withText(title))
        hasClickAction()
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onMarketsTokenDetailsScreen(function: MarketsTokenDetailsPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)