package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.DetailsScreenTestTags
import com.tangem.core.ui.test.TopAppBarTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasText as withText
import com.tangem.core.res.R as CoreResR

class DetailsPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<DetailsPageObject>(semanticsProvider = semanticsProvider) {

    val screenContainer: KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_CONTAINER)
    }

    val topAppBarBackButton: KNode = child {
        hasTestTag(TopAppBarTestTags.CLOSE_BUTTON)
    }

    val walletConnectButton: KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_ITEM)
        addSemanticsMatcher(
            withText(getResourceString(CoreResR.string.wc_connections))
                .or(withText(getResourceString(CoreResR.string.wallet_connect_title))),
        )
    }

    val walletNameButton: KNode = child {
        hasTestTag(DetailsScreenTestTags.USER_WALLET_ITEM)
        useUnmergedTree = true
    }

    fun walletItemAt(index: Int): KNode = child {
        hasTestTag(DetailsScreenTestTags.USER_WALLET_ITEM)
        hasPosition(index)
        useUnmergedTree = true
    }

    val addWalletButton: KNode = child {
        hasTestTag(DetailsScreenTestTags.ADD_WALLET_BUTTON)
    }

    val buyTangemButton: KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_ITEM)
        hasText(getResourceString(CoreResR.string.details_buy_wallet))
    }

    val appSettingsButton: KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_ITEM)
        hasText(getResourceString(CoreResR.string.app_settings_title))
    }

    val contactSupportButton: KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_ITEM)
        hasText(getResourceString(CoreResR.string.common_contact_support))
    }
    val toSButton: KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_ITEM)
        hasText(getResourceString(CoreResR.string.disclaimer_title))
    }

    val versionName: KNode = child {
        hasTestTag(DetailsScreenTestTags.VERSION_NAME)
        useUnmergedTree = true
    }

    fun walletNameValue(name: String): KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_ITEM)
        hasAnyDescendant(withText(name))
        useUnmergedTree = true
    }

    val getTangemPayRow: KNode = child {
        hasTestTag(DetailsScreenTestTags.SCREEN_ITEM)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.tangempay_get_tangem_pay)))
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onDetailsScreen(function: DetailsPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)