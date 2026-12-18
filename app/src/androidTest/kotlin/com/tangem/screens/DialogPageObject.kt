package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.BaseButtonTestTags
import com.tangem.core.ui.test.BaseDialogTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText

class DialogPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<DialogPageObject>(semanticsProvider = semanticsProvider) {

    val dialogContainer: KNode = child {
        hasTestTag(BaseDialogTestTags.CONTAINER)
    }

    fun containerWithText(text: String): KNode = child {
        hasTestTag(BaseDialogTestTags.CONTAINER)
        hasAnyDescendant(withText(text = text, substring = true))
        useUnmergedTree = true
    }

    val title: KNode = child {
        hasTestTag(BaseDialogTestTags.TITLE)
    }

    val text: KNode = child {
        hasTestTag(BaseDialogTestTags.TEXT)
    }

    val inputField: KNode = child {
        hasSetTextAction()
        hasAnyAncestor(withTestTag(BaseDialogTestTags.TEXT_INPUT_FIELD))
        useUnmergedTree = true
    }

    val gotItButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_got_it))
    }

    // The deactivated-account banner carries a button with the same label, so this one is scoped to the dialog.
    val removeAccountButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.tangempay_remove_account))
        hasAnyAncestor(withTestTag(BaseDialogTestTags.CONTAINER))
    }

    val cancelButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_cancel))
    }

    val contactSupportButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_contact_support))
    }

    val hideButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.token_details_hide_alert_hide))
    }

    val confirmButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_confirm))
    }

    val archiveButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.account_details_archive_action))
    }

    val discardButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.account_unsaved_dialog_action_second))
    }

    val keepEditButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.account_unsaved_dialog_action_first))
    }

    val continueButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_continue))
    }

    val addButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_add))
    }

    val laterButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_later))
    }

    val okButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_ok))
    }

    val forgetButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_forget))
    }

    val changeButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.common_change))
    }

    val skipAnywayButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreResR.string.access_code_alert_skip_ok))
    }
}

internal fun BaseTestCase.onDialog(function: DialogPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)