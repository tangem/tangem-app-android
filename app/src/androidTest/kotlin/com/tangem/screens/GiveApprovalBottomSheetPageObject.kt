package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.GiveApprovalTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode

class GiveApprovalBottomSheetPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<GiveApprovalBottomSheetPageObject>(semanticsProvider = semanticsProvider) {

    val approveButton: KNode = child {
        hasTestTag(GiveApprovalTestTags.APPROVE_BUTTON)
    }
}

internal fun BaseTestCase.onGiveApprovalBottomSheet(function: GiveApprovalBottomSheetPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)