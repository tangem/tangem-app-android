package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.WalletSettingsScreenTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasText as withText
import com.tangem.core.res.R as CoreResR

class WelcomePageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<WelcomePageObject>(semanticsProvider = semanticsProvider) {

    val title: KNode = child {
        hasText(getResourceString(CoreResR.string.auth_info_title))
    }

    fun walletItem(walletName: String): KNode = child {
        hasTestTag(WalletSettingsScreenTestTags.USER_ACCOUNT_ITEM)
        hasAnyDescendant(withText(walletName))
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onWelcomeScreen(function: WelcomePageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)