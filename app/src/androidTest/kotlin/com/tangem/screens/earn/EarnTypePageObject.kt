package com.tangem.screens.earn

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.BaseButtonTestTags
import com.tangem.core.ui.test.TopNavigationTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import com.tangem.core.res.R as CoreResR
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText

class EarnTypePageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<EarnTypePageObject>(semanticsProvider = semanticsProvider) {

    val stakingIntroSubtitle: KNode = child {
        hasText(getResourceString(CoreResR.string.all_services_staking_intro_subtitle))
        useUnmergedTree = true
    }

    val yieldModeIntroSubtitle: KNode = child {
        hasText(getResourceString(CoreResR.string.all_services_yield_mode_intro_subtitle))
        useUnmergedTree = true
    }

    val continueButton: KNode = child {
        addSemanticsMatcher(
            withTestTag(BaseButtonTestTags.TEXT).and(withText(getResourceString(CoreResR.string.common_continue))),
        )
        useUnmergedTree = true
    }

    val earnAssetsHeader: KNode = child {
        hasText(getResourceString(CoreResR.string.earn_assets))
        useUnmergedTree = true
    }

    fun title(text: String): KNode = child {
        hasTestTag(TopNavigationTestTags.TITLE)
        hasText(text)
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onEarnTypeScreen(function: EarnTypePageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)