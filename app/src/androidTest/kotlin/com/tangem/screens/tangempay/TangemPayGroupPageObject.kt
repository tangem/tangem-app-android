package com.tangem.screens.tangempay

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.performSemanticsAction
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.MoneyAccountTestTags
import com.tangem.core.ui.test.TangemPayTestTags
import io.github.kakaocup.compose.intercept.operation.ComposeOperationType
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText

class TangemPayGroupPageObject(private val semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<TangemPayGroupPageObject>(semanticsProvider = semanticsProvider) {

    private val groupTitle = getResourceString(CoreResR.string.tangempay_main_group_title)

    val header: KNode = child {
        hasText(this@TangemPayGroupPageObject.groupTitle)
        hasClickAction()
    }

    // Taps on the header are swallowed while the group re-lays out its rows; its OnClick action still fires.
    fun clickHeaderViaOnClickAction() {
        header.delegate.perform(HeaderAction.ON_CLICK) { performSemanticsAction(SemanticsActions.OnClick) }
    }

    fun headerWithText(text: String): KNode = child {
        hasText(this@TangemPayGroupPageObject.groupTitle)
        hasText(text)
        hasClickAction()
    }

    val cardRow: KNode = child {
        hasTestTag(TangemPayTestTags.MAIN_SCREEN_TILE)
        useUnmergedTree = true
    }

    fun cardRowWithText(text: String): KNode = child {
        hasTestTag(TangemPayTestTags.MAIN_SCREEN_TILE)
        hasAnyDescendant(withText(text))
        useUnmergedTree = true
    }

    val moneyAccountRow: KNode = child {
        hasTestTag(MoneyAccountTestTags.MAIN_ROW)
    }

    val eurAccountRow: KNode = child {
        hasTestTag(MoneyAccountTestTags.MAIN_ROW_EUR)
    }

    fun moneyAccountRowWithText(text: String, substring: Boolean = false): KNode = child {
        hasTestTag(MoneyAccountTestTags.MAIN_ROW)
        hasText(text = text, substring = substring)
    }

    fun scrollToMoneyAccountRow() {
        moneyAccountRow { performScrollTo() }
    }

    val moneyAccountDetailsButton: KNode = child {
        hasText(getResourceString(CoreResR.string.money_account_main_details_button))
        hasClickAction()
        hasAnyAncestor(withTestTag(MoneyAccountTestTags.MAIN_ROW))
    }

    fun isHeaderShown(): Boolean = semanticsProvider.onAllNodes(tangemPayGroupHeaderMatcher())
        .fetchSemanticsNodes(atLeastOneRootRequired = false)
        .isNotEmpty()
}

private enum class HeaderAction : ComposeOperationType { ON_CLICK }

internal fun BaseTestCase.onTangemPayGroup(function: TangemPayGroupPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)