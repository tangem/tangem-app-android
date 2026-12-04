package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.AddWalletSheetTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode

class AddWalletBottomSheetPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<AddWalletBottomSheetPageObject>(semanticsProvider = semanticsProvider) {

    val cardOrRingRow: KNode = child {
        hasTestTag(AddWalletSheetTestTags.CARD_OR_RING_ROW)
    }

    val seedPhraseRow: KNode = child {
        hasTestTag(AddWalletSheetTestTags.SEED_PHRASE_ROW)
    }

    val importWalletRow: KNode = child {
        hasTestTag(AddWalletSheetTestTags.IMPORT_WALLET_ROW)
    }
}

internal fun BaseTestCase.onAddWalletBottomSheet(function: AddWalletBottomSheetPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)