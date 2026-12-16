package com.tangem.screens

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.BaseButtonTestTags
import com.tangem.core.ui.test.BaseSearchBarTestTags
import com.tangem.core.ui.test.ManageTokensScreenTestTags
import com.tangem.core.ui.test.SearchBarTestTags
import com.tangem.core.ui.test.TopNavigationTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasContentDescription as withContentDescription
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.isToggleable as withToggleable
import androidx.compose.ui.test.hasText as withText
import androidx.compose.ui.test.hasAnySibling as withAnySibling
import androidx.compose.ui.test.hasAnyAncestor as withAnyAncestor
import com.tangem.core.res.R as CoreResR

class ManageTokensPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<ManageTokensPageObject>(semanticsProvider = semanticsProvider) {

    val topAppBarBackButton: KNode = child {
        hasTestTag(TopNavigationTestTags.CLOSE_BUTTON)
    }

    val topAppBarTitle: KNode = child {
        hasTestTag(TopNavigationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.main_manage_tokens))
        useUnmergedTree = true
    }

    val searchField: KNode = child {
        hasTestTag(BaseSearchBarTestTags.SEARCH_BAR)
    }

    val searchClearButton: KNode = child {
        hasTestTag(SearchBarTestTags.CLEAR_BUTTON)
    }

    val addCustomTokenButton: KNode = child {
        hasText(getResourceString(CoreResR.string.add_custom_token_title))
        hasClickAction()
    }

    fun tokenItem(tokenName: String): KNode = child {
        hasTestTag(ManageTokensScreenTestTags.TOKEN_ITEM)
        hasText(tokenName)
    }

    fun networkStandard(networkName: String, standard: String): KNode = child {
        useUnmergedTree = true
        addSemanticsMatcher(
            withText(standard).and(
                withAnySibling(networkNameMatcher(networkName))
                    .or(withAnyAncestor(withAnySibling(networkNameMatcher(networkName)))),
            ),
        )
    }

    fun networkName(networkName: String): KNode = child {
        useUnmergedTree = true
        addSemanticsMatcher(networkNameMatcher(networkName))
    }

    val contractAddressCopiedMessage: KNode = child {
        hasText(getResourceString(CoreResR.string.contract_address_copied_message))
    }

    fun networkSwitch(networkName: String): KNode = child {
        useUnmergedTree = true
        addSemanticsMatcher(withToggleable().and(withContentDescription(networkName, ignoreCase = true)))
    }

    val saveButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.common_save))
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onManageTokensScreen(function: ManageTokensPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)

private fun networkNameMatcher(networkName: String): SemanticsMatcher =
    withTestTag(ManageTokensScreenTestTags.NETWORK_NAME).and(withText(networkName, ignoreCase = true))