package com.tangem.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.swipeDown
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.MARKETS_MAIN_NETWORK_SUFFIX
import com.tangem.core.ui.test.BaseButtonTestTags
import com.tangem.core.ui.test.MarketsTestTags
import com.tangem.core.ui.test.PredictionTestTags
import com.tangem.core.ui.test.TopAppBarTestTags
import com.tangem.features.onramp.impl.R
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasAnyDescendant as withAnyDescendant
import androidx.compose.ui.test.hasClickAction as withClickAction
import androidx.compose.ui.test.hasText as withText
import com.tangem.core.res.R as CoreResR

private val tangemPayBannerMatcher = withClickAction() and
    withAnyDescendant(withText(getResourceString(CoreResR.string.feed_promo_tangem_pay_title)))

private val forYouBlockMatcher = withText(getResourceString(CoreResR.string.for_you_title)) and withClickAction()

private val marketPulseHeaderMatcher = withText(getResourceString(CoreResR.string.markets_pulse_common_title))

class MarketsPageObject(private val semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<MarketsPageObject>(semanticsProvider = semanticsProvider) {

    val addAccountBanner: KNode = child {
        hasClickAction()
        hasAnyDescendant(withText(getResourceString(CoreResR.string.account_form_title_create)))
        useUnmergedTree = true
    }

    val predictionsBanner: KNode = child {
        hasTestTag(PredictionTestTags.FEED_BANNER)
    }

    val tangemPayBanner: KNode = child {
        addSemanticsMatcher(tangemPayBannerMatcher)
        useUnmergedTree = true
    }

    val tangemPayBannerTitle: KNode = child {
        hasText(getResourceString(CoreResR.string.feed_promo_tangem_pay_title))
        hasAnyAncestor(tangemPayBannerMatcher)
        useUnmergedTree = true
    }

    val tangemPayBannerDescription: KNode = child {
        hasText(getResourceString(CoreResR.string.feed_promo_tangem_pay_description))
        hasAnyAncestor(tangemPayBannerMatcher)
        useUnmergedTree = true
    }

    val tokensList: KNode = child {
        hasTestTag(MarketsTestTags.TOKENS_LIST)
    }

    val feedContent: KNode = child {
        hasTestTag(MarketsTestTags.FEED_CONTENT)
        useUnmergedTree = true
    }

    val addButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(R.string.common_add))
        useUnmergedTree = true
    }

    val mainNetworkSuffix: KNode = child {
        hasText(MARKETS_MAIN_NETWORK_SUFFIX)
    }

    val topBarBackButton: KNode = child {
        hasTestTag(TopAppBarTestTags.CLOSE_BUTTON)
        useUnmergedTree = true
    }

    val tokenDetailsContent: KNode = child {
        hasTestTag(MarketsTestTags.TOKEN_DETAILS_CONTENT)
        useUnmergedTree = true
    }

    val listedOnExchangesCount: KNode = child {
        hasTestTag(MarketsTestTags.LISTED_ON_EXCHANGES_COUNT)
        useUnmergedTree = true
    }

    val listedOnBlockContainer: KNode = child {
        hasTestTag(MarketsTestTags.LISTED_ON_BLOCK)
        useUnmergedTree = true
    }

    val listedOnEmptyText: KNode = child {
        hasText(getResourceString(R.string.markets_token_details_empty_exchanges))
        useUnmergedTree = true
    }

    /**
     * Search field of the markets sheet. The DS3 field carries no test tag — it is identified by the
     * placeholder it exposes as its content description.
     */
    val searchField: KNode = child {
        hasContentDescription(getResourceString(R.string.markets_search_title_placeholder))
        useUnmergedTree = true
    }

    val forYouBlock: KNode = child {
        addSemanticsMatcher(forYouBlockMatcher)
    }

    fun isForYouBlockDisplayed(): Boolean = isDisplayedIfComposed(forYouBlockMatcher)

    fun isMarketPulseHeaderDisplayed(): Boolean = isDisplayedIfComposed(marketPulseHeaderMatcher)

    fun tokenWithTitle(title: String): KNode {
        return child {
            hasTestTag(MarketsTestTags.TOKENS_LIST_ITEM)
            hasText(title)
        }
    }

    /**
     * Markets hides tokens under 100k USD market cap behind a "Show tokens" button; low-cap coins
     * (e.g. ZENIQ) appear in the search results only after it is tapped.
     */
    val showTokensButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.markets_search_show_tokens))
        useUnmergedTree = true
    }

    @ExperimentalTestApi
    fun scrollToListedOnBlock() {
        tokenDetailsContent {
            performScrollToNode(hasTestTag(MarketsTestTags.LISTED_ON_BLOCK))
        }
    }

    fun collapseFeedBySwipeDown() {
        forYouBlock.performTouchInput {
            swipeDown(startY = centerY, endY = centerY + visibleSize.height * FEED_COLLAPSE_SWIPE_HEIGHTS)
        }
    }

    // Raw Compose on purpose: a Kakao check here waits out Kaspresso's 10 s flaky-safety retry.
    private fun isDisplayedIfComposed(matcher: SemanticsMatcher): Boolean =
        semanticsProvider.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() &&
            semanticsProvider.onNode(matcher).isDisplayed()

    private companion object {
        const val FEED_COLLAPSE_SWIPE_HEIGHTS = 4f
    }
}

internal fun BaseTestCase.onMarketsScreen(function: MarketsPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)