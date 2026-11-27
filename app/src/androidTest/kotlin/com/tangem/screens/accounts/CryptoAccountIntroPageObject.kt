package com.tangem.screens.accounts

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.accounts.CryptoAccountIntroTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode

class CryptoAccountIntroPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<CryptoAccountIntroPageObject>(semanticsProvider = semanticsProvider) {

    val continueButton: KNode = child {
        hasTestTag(CryptoAccountIntroTestTags.CONTINUE_BUTTON)
    }
}

internal fun BaseTestCase.onCryptoAccountIntroScreen(function: CryptoAccountIntroPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)