package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.BaseButtonTestTags
import com.tangem.core.ui.test.BaseDialogTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import com.tangem.core.res.R as CoreResR

class ActionIsUnavailableDialogPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<ActionIsUnavailableDialogPageObject>(semanticsProvider = semanticsProvider) {

    val dialogContainer: KNode = child {
        hasTestTag(BaseDialogTestTags.CONTAINER)
    }

    val title: KNode = child {
        hasTestTag(BaseDialogTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.action_buttons_something_wrong_alert_title))
        useUnmergedTree = true
    }

    val text: KNode = child {
        hasTestTag(BaseDialogTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.action_buttons_something_wrong_alert_message))
        useUnmergedTree = true
    }

    val okButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_ok))
    }
}

internal fun BaseTestCase.onActionIsUnavailableDialog(function: ActionIsUnavailableDialogPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)