package com.tangem.feature.tester.presentation.storybook.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import com.tangem.feature.tester.presentation.storybook.page.polymarket.chart.PolymarketProbabilityChartStory
import com.tangem.feature.tester.presentation.storybook.page.polymarket.chart.PolymarketEventChartStory
import androidx.compose.ui.Modifier
import com.tangem.feature.tester.presentation.storybook.entity.ButtonsStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemToastStory
import com.tangem.feature.tester.presentation.storybook.entity.DeviceIconStory
import com.tangem.feature.tester.presentation.storybook.entity.DsComponentsListStory
import com.tangem.feature.tester.presentation.storybook.entity.NorthernLightsStory
import com.tangem.feature.tester.presentation.storybook.entity.PolymarketProbabilityChartStory
import com.tangem.feature.tester.presentation.storybook.entity.PolymarketCryptoChartStory
import com.tangem.feature.tester.presentation.storybook.page.polymarket.crypto.PolymarketCryptoChartStory
import com.tangem.feature.tester.presentation.storybook.entity.PolymarketEventChartStory
import com.tangem.feature.tester.presentation.storybook.entity.OpportunitiesBGStory
import com.tangem.feature.tester.presentation.storybook.entity.PlaceholderStory
import com.tangem.feature.tester.presentation.storybook.entity.ProgressIndicatorStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemBadgeStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemBadgeV2Story
import com.tangem.feature.tester.presentation.storybook.entity.TangemButtonStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemFadeStory
import com.tangem.feature.tester.presentation.storybook.entity.StoryBookUM
import com.tangem.feature.tester.presentation.storybook.entity.StoryList
import com.tangem.feature.tester.presentation.storybook.entity.TangemCheckboxStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemHeaderRowStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemLoaderStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemWalletIconStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemScoreScaleStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemPaginationStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemStatusScreenStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemContextMenuStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemMessageStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemPagerIndicatorStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemSearchFieldStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemTabStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemToggleBadgeStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemTokenRowStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemTransactionRowStory
import com.tangem.feature.tester.presentation.storybook.entity.TangemTopBarStory
import com.tangem.feature.tester.presentation.storybook.entity.TypographyStory
import com.tangem.feature.tester.presentation.storybook.entity.*
import com.tangem.feature.tester.presentation.storybook.page.background.NorthernLightsStory
import com.tangem.feature.tester.presentation.storybook.page.badge.TangemBadgeStory
import com.tangem.feature.tester.presentation.storybook.page.buttons.ButtonsStory
import com.tangem.feature.tester.presentation.storybook.page.checkbox.TangemCheckboxStory
import com.tangem.feature.tester.presentation.storybook.page.contextmenu.TangemContextMenuStory
import com.tangem.feature.tester.presentation.storybook.page.deviceicon.DeviceIconStory
import com.tangem.feature.tester.presentation.storybook.page.ds.avatar.TangemAvatarStory
import com.tangem.feature.tester.presentation.storybook.page.ds.accountrow.TangemAccountRowStory
import com.tangem.feature.tester.presentation.storybook.page.ds.draggable.TangemDraggableStory
import com.tangem.feature.tester.presentation.storybook.page.ds.expandablerow.TangemExpandableRowStory
import com.tangem.feature.tester.presentation.storybook.page.ds.DsComponentsListStory
import com.tangem.feature.tester.presentation.storybook.page.ds.badge.TangemBadgeV2Story
import com.tangem.feature.tester.presentation.storybook.page.ds.button.TangemButtonStory
import com.tangem.feature.tester.presentation.storybook.page.ds.buttongroup.TangemButtonGroupStory
import com.tangem.feature.tester.presentation.storybook.page.ds.buttonstack.TangemButtonStackStory
import com.tangem.feature.tester.presentation.storybook.page.ds.checkbox.TangemCheckboxV2Story
import com.tangem.feature.tester.presentation.storybook.page.ds.checkmark.TangemCheckmarkStory
import com.tangem.feature.tester.presentation.storybook.page.ds.fade.TangemFadeStory
import com.tangem.feature.tester.presentation.storybook.page.ds.filter.TangemFilterGroupStory
import com.tangem.feature.tester.presentation.storybook.page.ds.footer.TangemFooterStory
import com.tangem.feature.tester.presentation.storybook.page.ds.glowring.TangemGlowRingStory
import com.tangem.feature.tester.presentation.storybook.page.ds.loader.TangemLoaderStory
import com.tangem.feature.tester.presentation.storybook.page.ds.walleticon.TangemWalletIconStory
import com.tangem.feature.tester.presentation.storybook.page.ds.scorescale.TangemScoreScaleStory
import com.tangem.feature.tester.presentation.storybook.page.ds.pagination.TangemPaginationStory
import com.tangem.feature.tester.presentation.storybook.page.ds.toggle.TangemSwitchStory
import com.tangem.feature.tester.presentation.storybook.page.ds.statusscreen.TangemStatusScreenStory
import com.tangem.feature.tester.presentation.storybook.page.ds.messagebanner.TangemMessageBannerStory
import com.tangem.feature.tester.presentation.storybook.page.ds.toast.TangemToastStory
import com.tangem.feature.tester.presentation.storybook.page.ds.menu.TangemMenuStory
import com.tangem.feature.tester.presentation.storybook.page.ds.messagebubble.TangemMessageBubbleStory
import com.tangem.feature.tester.presentation.storybook.page.ds.actionmessage.TangemActionMessageStory
import com.tangem.feature.tester.presentation.storybook.page.ds.modal.TangemModalStory
import com.tangem.feature.tester.presentation.storybook.page.ds.row.TangemRowStory
import com.tangem.feature.tester.presentation.storybook.page.ds.search.TangemSearchStory
import com.tangem.feature.tester.presentation.storybook.page.ds.segmentedcontrol.TangemSegmentedControlStory
import com.tangem.feature.tester.presentation.storybook.page.ds.shimmer.TangemShimmerStory
import com.tangem.feature.tester.presentation.storybook.page.ds.shtorka.TangemShtorkaStory
import com.tangem.feature.tester.presentation.storybook.page.ds.tabnavigation.TangemTabNavigationStory
import com.tangem.feature.tester.presentation.storybook.page.ds.textstyle.TextStyleStory
import com.tangem.feature.tester.presentation.storybook.page.ds.togglebadge.TangemToggleBadgeStory
import com.tangem.feature.tester.presentation.storybook.page.ds.tokenicon.TangemTokenIconStory
import com.tangem.feature.tester.presentation.storybook.page.ds.tokenrowmarket.TangemTokenRowMarketStory
import com.tangem.feature.tester.presentation.storybook.page.ds.tokenrowv2.TangemTokenRowV2Story
import com.tangem.feature.tester.presentation.storybook.page.ds.transactionrow.TangemTransactionRowStory
import com.tangem.feature.tester.presentation.storybook.page.ds.topnavigation.TangemTopNavigationStory
import com.tangem.feature.tester.presentation.storybook.page.headerrow.TangemHeaderRowStory
import com.tangem.feature.tester.presentation.storybook.page.message.TangemMessageStory
import com.tangem.feature.tester.presentation.storybook.page.opportunities.OpportunitiesBGStory
import com.tangem.feature.tester.presentation.storybook.page.pagerindicator.TangemPagerIndicatorStory
import com.tangem.feature.tester.presentation.storybook.page.placeholder.PlaceholderStory
import com.tangem.feature.tester.presentation.storybook.page.polymarket.counter.PolymarketCounterStory
import com.tangem.feature.tester.presentation.storybook.page.progress.ProgressIndicatorStory
import com.tangem.feature.tester.presentation.storybook.page.searchfield.TangemSearchFieldStory
import com.tangem.feature.tester.presentation.storybook.page.storiesv2.StoriesV2Story
import com.tangem.feature.tester.presentation.storybook.page.tab.TangemTabStory
import com.tangem.feature.tester.presentation.storybook.page.tokenrow.TangemTokenRowStory
import com.tangem.feature.tester.presentation.storybook.page.topbar.TangemTopBarStory
import com.tangem.feature.tester.presentation.storybook.page.typography.TypographyStory

@Suppress("CyclomaticComplexMethod", "LongMethod")
@Composable
internal fun StoryBookScreen(state: StoryBookUM, modifier: Modifier = Modifier) {
    BackHandler(onBack = state.onBackClick)

    AnimatedContent(
        targetState = state.currentPage,
        contentKey = { it::class },
        modifier = modifier,
    ) { storyState ->
        // The tester NavHost is edge-to-edge on the storybook route; every page except the
        // edge-to-edge ones (which manage insets themselves) keeps the usual system bars padding.
        val isEdgeToEdgePage = storyState is TangemShtorkaStory ||
            storyState is TangemModalStory ||
            storyState is StoriesV2Story ||
            storyState is TangemStatusScreenStory || storyState is PolymarketEventChartStory
        val insetsModifier = if (isEdgeToEdgePage) Modifier else Modifier.systemBarsPadding()
        Box(modifier = insetsModifier) {
            when (storyState) {
                PolymarketEventChartStory -> PolymarketEventChartStory()
                is PolymarketCryptoChartStory -> PolymarketCryptoChartStory(storyState)
                PolymarketProbabilityChartStory -> PolymarketProbabilityChartStory()
                StoryList -> StoryBookListScreen(state = state)
                StoriesV2Story -> StoriesV2Story()
                is NorthernLightsStory -> NorthernLightsStory(state = storyState)
                ButtonsStory -> ButtonsStory()
                is TangemBadgeStory -> TangemBadgeStory(state = storyState)
                OpportunitiesBGStory -> OpportunitiesBGStory()
                is TangemMessageStory -> TangemMessageStory(state = storyState)
                is TangemCheckboxStory -> TangemCheckboxStory(state = storyState)
                is TangemTokenRowStory -> TangemTokenRowStory(state = storyState)
                is TangemHeaderRowStory -> TangemHeaderRowStory(state = storyState)
                is TangemContextMenuStory -> TangemContextMenuStory(state = storyState)
                is TangemSearchFieldStory -> TangemSearchFieldStory(state = storyState)
                is TypographyStory -> TypographyStory(state = storyState)
                is TangemTopBarStory -> TangemTopBarStory(state = storyState)
                is TangemTabStory -> TangemTabStory(state = storyState)
                TangemPagerIndicatorStory -> TangemPagerIndicatorStory()
                PlaceholderStory -> PlaceholderStory()
                ProgressIndicatorStory -> ProgressIndicatorStory()
                DeviceIconStory -> DeviceIconStory()
                DsComponentsListStory -> DsComponentsListStory(onStoryClick = state.onStoryClick)
                is TangemLoaderStory -> TangemLoaderStory(state = storyState)
                is TangemWalletIconStory -> TangemWalletIconStory(state = storyState)
                is TangemScoreScaleStory -> TangemScoreScaleStory(state = storyState)
                is TangemPaginationStory -> TangemPaginationStory(state = storyState)
                is TangemButtonStory -> TangemButtonStory(state = storyState)
                is TangemButtonGroupStory -> TangemButtonGroupStory(state = storyState)
                is TangemButtonStackStory -> TangemButtonStackStory(state = storyState)
                is TangemFooterStory -> TangemFooterStory(state = storyState)
                is TangemBadgeV2Story -> TangemBadgeV2Story(state = storyState)
                is TangemToggleBadgeStory -> TangemToggleBadgeStory(state = storyState)
                is TangemCheckboxV2Story -> TangemCheckboxV2Story(state = storyState)
                is TangemSwitchStory -> TangemSwitchStory(state = storyState)
                is TangemCheckmarkStory -> TangemCheckmarkStory(state = storyState)
                is TangemTokenIconStory -> TangemTokenIconStory(state = storyState)
                is TangemGlowRingStory -> TangemGlowRingStory(state = storyState)
                is TangemRowStory -> TangemRowStory(state = storyState)
                is TangemSearchStory -> TangemSearchStory(state = storyState)
                is TangemShimmerStory -> TangemShimmerStory(state = storyState)
                is TangemShtorkaStory -> TangemShtorkaStory(state = storyState)
                is TangemModalStory -> TangemModalStory(state = storyState)
                is TangemFadeStory -> TangemFadeStory(state = storyState)
                is TangemTopNavigationStory -> TangemTopNavigationStory(state = storyState)
                is TangemMessageBannerStory -> TangemMessageBannerStory(state = storyState)
                is TangemToastStory -> TangemToastStory(state = storyState)
                is TangemMessageBubbleStory -> TangemMessageBubbleStory(state = storyState)
                is TangemMenuStory -> TangemMenuStory(state = storyState)
                is TangemActionMessageStory -> TangemActionMessageStory(state = storyState)
                is TangemStatusScreenStory -> TangemStatusScreenStory(state = storyState)
                is TangemAccountRowStory -> TangemAccountRowStory(state = storyState)
                is TangemExpandableRowStory -> TangemExpandableRowStory(state = storyState)
                is TangemDraggableStory -> TangemDraggableStory(state = storyState)
                is TangemAvatarStory -> TangemAvatarStory(state = storyState)
                is TangemTokenRowV2Story -> TangemTokenRowV2Story(state = storyState)
                is TangemTokenRowMarketStory -> TangemTokenRowMarketStory(state = storyState)
                is TangemTransactionRowStory -> TangemTransactionRowStory(state = storyState)
                is TangemFilterGroupStory -> TangemFilterGroupStory(state = storyState)
                is TangemTabNavigationStory -> TangemTabNavigationStory(state = storyState)
                is TangemSegmentedControlStory -> TangemSegmentedControlStory(state = storyState)
                is PolymarketCounterStory -> PolymarketCounterStory(state = storyState)
                is TextStyleStory -> TextStyleStory(state = storyState)
            }

            DsVersionBadge(version = state.currentVersion, withStatusBarPadding = isEdgeToEdgePage)
        }
    }
}