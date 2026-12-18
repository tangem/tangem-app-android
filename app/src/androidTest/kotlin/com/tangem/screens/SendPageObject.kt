package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.BaseButtonTestTags
import com.tangem.core.ui.test.SendScreenTestTags
import com.tangem.core.ui.test.TopAppBarTestTags
import com.tangem.utils.StringsSigns.TILDE_SIGN
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import com.tangem.core.res.R as CoreResR
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText

class SendPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<SendPageObject>(semanticsProvider = semanticsProvider) {

    val screenContainer: KNode = child {
        hasTestTag(SendScreenTestTags.SCREEN_CONTAINER)
    }

    val closeButton: KNode = child {
        hasTestTag(TopAppBarTestTags.CLOSE_BUTTON)
        useUnmergedTree = true
    }

    val title: KNode = child {
        hasTestTag(TopAppBarTestTags.TITLE)
        useUnmergedTree = true
    }

    val amountContainerTitle: KNode = child {
        hasTestTag(SendScreenTestTags.AMOUNT_CONTAINER_TITLE)
        useUnmergedTree = true
    }

    val amountInputTextField: KNode = child {
        hasTestTag(SendScreenTestTags.INPUT_TEXT_FIELD)
        useUnmergedTree = true
    }

    val amountErrorText: KNode = child {
        hasTestTag(SendScreenTestTags.AMOUNT_ERROR_TEXT)
        useUnmergedTree = true
    }

    val equivalentInputAmount: KNode = child {
        hasTestTag(SendScreenTestTags.EQUIVALENT_INPUT_AMOUNT)
        useUnmergedTree = true
    }

    val exchangeIcon: KNode = child {
        hasTestTag(SendScreenTestTags.EXCHANGE_ICON)
        useUnmergedTree = true
    }

    val tokenName: KNode = child {
        hasTestTag(SendScreenTestTags.TOKEN_NAME)
        useUnmergedTree = true
    }

    val primaryAmount: KNode = child {
        hasTestTag(SendScreenTestTags.PRIMARY_AMOUNT)
        useUnmergedTree = true
    }

    val secondaryAmount: KNode = child {
        hasTestTag(SendScreenTestTags.SECONDARY_AMOUNT)
        useUnmergedTree = true
    }

    val maxButton: KNode = child {
        hasTestTag(SendScreenTestTags.MAX_BUTTON)
        useUnmergedTree = true
    }

    val swapToAnotherTokenButton: KNode = child {
        hasTestTag(SendScreenTestTags.SWAP_TO_ANOTHER_TOKEN_BUTTON)
        useUnmergedTree = true
    }

    fun swapTokenName(tokenName: String): KNode = child {
        hasTestTag(SendScreenTestTags.SWAP_TOKEN_NAME)
        hasText(tokenName)
        useUnmergedTree = true
    }

    val fixedRateBadge: KNode = child {
        hasText(getResourceString(CoreResR.string.send_rate_is_fixed))
        useUnmergedTree = true
    }

    val floatingRateBadge: KNode = child {
        hasText(getResourceString(CoreResR.string.send_rate_floating_info_title))
        useUnmergedTree = true
    }

    val swapReceiveAmount: KNode = child {
        hasParent(withTestTag(SendScreenTestTags.SWAP_SUBTITLE_RIGHT))
        hasText(TILDE_SIGN, substring = true)
        useUnmergedTree = true
    }

    val swapSendAmount: KNode = child {
        hasParent(withTestTag(SendScreenTestTags.SWAP_SEND_SUBTITLE_VALUE))
        useUnmergedTree = true
    }

    val closeConvertIcon: KNode = child {
        hasTestTag(SendScreenTestTags.CLOSE_CONVERT_ICON)
        useUnmergedTree = true
    }

    val nextButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_next)))
        useUnmergedTree = true
    }

    val continueButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.common_continue))
        useUnmergedTree = true
    }

}

internal fun BaseTestCase.onSendScreen(function: SendPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)