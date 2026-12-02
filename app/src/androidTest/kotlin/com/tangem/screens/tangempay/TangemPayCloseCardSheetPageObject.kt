package com.tangem.screens.tangempay

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.ModalStatusTestTags
import com.tangem.core.ui.test.WarningBottomSheetTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString

class TangemPayCloseCardSheetPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<TangemPayCloseCardSheetPageObject>(semanticsProvider = semanticsProvider) {

    val title: KNode = child {
        hasTestTag(ModalStatusTestTags.TITLE)
        useUnmergedTree = true
    }

    val description: KNode = child {
        hasTestTag(ModalStatusTestTags.DESCRIPTION)
        useUnmergedTree = true
    }

    val closeCardButton: KNode = button(
        tag = WarningBottomSheetTestTags.BUTTON_SECONDARY,
        label = CoreResR.string.tangempay_close_card_sheet_confirm,
    )

    val freezeInsteadButton: KNode = button(
        tag = WarningBottomSheetTestTags.BUTTON_PRIMARY,
        label = CoreResR.string.tangempay_close_card_sheet_freeze_instead,
    )

    val keepCardButton: KNode = button(
        tag = WarningBottomSheetTestTags.BUTTON_PRIMARY,
        label = CoreResR.string.tangempay_close_card_sheet_keep,
    )

    private fun button(tag: String, @StringRes label: Int): KNode = child {
        hasTestTag(tag)
        hasText(getResourceString(label))
    }
}

internal fun BaseTestCase.onTangemPayCloseCardSheet(function: TangemPayCloseCardSheetPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)