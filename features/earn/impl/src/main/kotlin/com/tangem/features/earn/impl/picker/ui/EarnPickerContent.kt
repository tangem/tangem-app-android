package com.tangem.features.earn.impl.picker.ui

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.decompose.ui.stack.LocalIsStackTransitionRunning
import com.tangem.core.media.VideoSurfaceState
import com.tangem.core.res.R
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.ds2.tabnavigation.TangemTabNavigation
import com.tangem.core.ui.ds2.topnavigation.TangemNavigationText
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.impl.fake.FakeEarnPosition
import com.tangem.features.earn.impl.fake.FakeEarnProductPreset
import com.tangem.features.earn.impl.fake.createFakeEarnProduct
import com.tangem.features.earn.impl.fake.fakeReadyState
import com.tangem.features.earn.impl.fake.fakeSummary
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.features.earn.impl.picker.model.EarnPickerClickIntents
import com.tangem.features.earn.impl.picker.model.EarnPickerConverter
import com.tangem.features.earn.impl.picker.model.EarnPickerDepositCapacity
import com.tangem.features.earn.impl.picker.model.EarnPickerCta
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerTab
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerUM
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerUM.ContentUM
import com.tangem.features.earn.impl.ui.EarnDetailRow
import com.tangem.features.earn.impl.ui.EarnIncentiveBadge
import com.tangem.features.earn.impl.ui.EarnIncentiveUM
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnRisk
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.session.EarnAction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import java.math.BigDecimal

/** The page is the haze source: the calculator's horizon menu blurs what is behind it. */
@Composable
internal fun EarnPickerContent(
    state: EarnPickerUM,
    heroVideo: VideoSurfaceState?,
    heroPoster: ImageBitmap?,
    onHeroVisibilityChange: (isVisible: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    calculator: @Composable () -> Unit,
) {
    val listState = rememberLazyListState()
    ReportHeroVisibility(listState = listState, onHeroVisibilityChange = onHeroVisibilityChange)
    var heroHeightPx by remember { mutableIntStateOf(0) }
    var barHeightPx by remember { mutableIntStateOf(0) }
    var tabsHeightPx by remember { mutableIntStateOf(0) }
    var footerHeightPx by remember { mutableIntStateOf(0) }

    val sections = (state.content as? ContentUM.Ready)?.sections ?: persistentListOf()
    val firstSectionIndex = FIRST_PAGE_ITEMS + if (state.products.isNotEmpty()) 1 else 0

    val barProgress by remember {
        derivedStateOf {
            listState.barProgress(heroHeightPx = heroHeightPx.toFloat(), barHeightPx = barHeightPx.toFloat())
        }
    }
    val isTabsPinned by remember(sections, firstSectionIndex) {
        derivedStateOf {
            sections.isNotEmpty() &&
                listState.isItemAbove(TABS_KEY, firstSectionIndex - 1, barHeightPx.toFloat())
        }
    }
    val tabs = rememberSectionTabs(
        listState = listState,
        sections = sections,
        firstSectionIndex = firstSectionIndex,
        headerHeightPx = { barHeightPx + tabsHeightPx },
        onTabClick = (state.content as? ContentUM.Ready)?.onTabClick ?: {},
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TangemTheme.colors3.bg.primary),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .hazeSourceTangem()
                .background(TangemTheme.colors3.bg.primary),
            contentPadding = PaddingValues(bottom = with(LocalDensity.current) { footerHeightPx.toDp() }),
        ) {
            item(key = "hero") {
                EarnPickerHero(heroVideo, heroPoster, Modifier.onSizeChanged { heroHeightPx = it.height })
            }
            item(key = "title") { EarnPickerTitle(title = state.title, subtitle = state.subtitle) }
            if (state.products.isNotEmpty()) {
                item(key = "products") { EarnProductCards(state.products, state.isCardsLayout) }
            }
            content(state = state, calculator = calculator) { tabsItem(tabs) { tabsHeightPx = it } }
        }
        PinnedHeader(
            barTitle = state.barTitle,
            barProgress = barProgress,
            tabs = tabs.takeIf { isTabsPinned },
            onClose = state.onClose,
            onTabsHeightChange = { tabsHeightPx = it },
            onBarHeightChange = { barHeightPx = it },
            modifier = Modifier.align(Alignment.TopCenter),
        )
        Footer(
            cta = state.cta,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { footerHeightPx = it.height },
        )
    }
}

@Composable
private fun ReportHeroVisibility(listState: LazyListState, onHeroVisibilityChange: (isVisible: Boolean) -> Unit) {
    val isHeroInView by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    // The hero parks its video during a transition; paused, the parked video shows its first frame and stalls nothing.
    val isHeroVisible = isHeroInView && !LocalIsStackTransitionRunning.current
    val currentOnHeroVisibilityChange by rememberUpdatedState(onHeroVisibilityChange)
    LaunchedEffect(isHeroVisible) { currentOnHeroVisibilityChange(isHeroVisible) }
}

private fun LazyListScope.content(
    state: EarnPickerUM,
    calculator: @Composable () -> Unit,
    tabsItem: LazyListScope.() -> Unit,
) {
    when (val content = state.content) {
        ContentUM.Loading -> pageItem(key = "loading") { LoadingBody() }
        is ContentUM.Unavailable -> pageItem(key = "unavailable") {
            UnavailableBody(onRetryClick = content.onRetryClick)
        }
        is ContentUM.Ready -> {
            pageItem(key = "description", bottom = if (content.sections.isEmpty()) SECTION_GAP else 0.dp) {
                Description(description = content.description, incentive = content.incentive)
            }
            if (content.sections.isNotEmpty()) tabsItem()
            content.sections.forEach { section ->
                pageItem(key = section.name) {
                    when (section) {
                        EarnPickerTab.Calculator -> CalculatorSection(calculator = calculator)
                        EarnPickerTab.Benefits -> BenefitsSection(content = content)
                        EarnPickerTab.Details -> DetailsSection(content = content)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.tabsItem(tabs: ImmutableList<TangemTabItemUM>, onHeightChange: (Int) -> Unit) {
    item(key = TABS_KEY) {
        Column {
            Box(
                modifier = Modifier
                    .onSizeChanged { onHeightChange(it.height) }
                    .padding(vertical = TABS_VERTICAL_PADDING),
            ) {
                TangemTabNavigation(tabs = tabs, contentPadding = PaddingValues(horizontal = PAGE_MARGIN))
            }
            Spacer(modifier = Modifier.height(TABS_VERTICAL_PADDING))
        }
    }
}

private fun LazyListScope.pageItem(key: String, bottom: Dp = SECTION_GAP, content: @Composable () -> Unit) {
    item(key = key) {
        Box(modifier = Modifier.padding(bottom = bottom)) { content() }
    }
}

@Composable
private fun rememberSectionTabs(
    listState: LazyListState,
    sections: ImmutableList<EarnPickerTab>,
    firstSectionIndex: Int,
    headerHeightPx: () -> Int,
    onTabClick: (EarnPickerTab) -> Unit,
): ImmutableList<TangemTabItemUM> {
    val scope = rememberCoroutineScope()
    val reached by remember(sections, firstSectionIndex) {
        derivedStateOf { listState.reachedSection(sections, firstSectionIndex, headerHeightPx().toFloat()) }
    }

    return remember(sections, reached, firstSectionIndex, onTabClick) {
        val active = reached ?: sections.firstOrNull()
        sections.mapIndexed { position, section ->
            TangemTabItemUM.Content(
                id = section.name,
                label = section.label(),
                isSelected = section == active,
                onClick = {
                    if (section != reached) onTabClick(section)
                    scope.launch {
                        listState.animateScrollToItem(
                            index = firstSectionIndex + position,
                            scrollOffset = -headerHeightPx(),
                        )
                    }
                },
            )
        }.toImmutableList()
    }
}

private fun EarnPickerTab.label(): TextReference = when (this) {
    EarnPickerTab.Calculator -> resourceReference(R.string.earn_yield_picker_calculator)
    EarnPickerTab.Benefits -> resourceReference(R.string.lending_position_benefits)
    EarnPickerTab.Details -> resourceReference(R.string.lending_position_details)
}

@Suppress("LongParameterList")
@Composable
private fun PinnedHeader(
    barTitle: TextReference,
    barProgress: Float,
    tabs: ImmutableList<TangemTabItemUM>?,
    onClose: () -> Unit,
    onBarHeightChange: (Int) -> Unit,
    onTabsHeightChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val titleAlpha = ((barProgress - TITLE_FADE_START) / (1f - TITLE_FADE_START)).coerceIn(0f, 1f)

    Box(modifier = modifier.fillMaxWidth()) {
        PinnedFade(isPinned = tabs != null, modifier = Modifier.matchParentSize())
        Column {
            TangemTopNavigation(
                modifier = Modifier.onSizeChanged { onBarHeightChange(it.height) },
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                fadeEnabled = barProgress > 0f && tabs == null,
                endButton = { TangemButton.Close(onClick = onClose) },
                contentColumn = {
                    TangemNavigationText(
                        text = barTitle,
                        role = TangemNavigationText.Role.Title,
                        modifier = Modifier.graphicsLayer {
                            alpha = titleAlpha
                            translationY = (1f - titleAlpha) * TITLE_SHIFT.toPx()
                        },
                    )
                },
            )
            if (tabs != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { onTabsHeightChange(it.height) }
                        .padding(vertical = TABS_VERTICAL_PADDING),
                ) {
                    TangemTabNavigation(tabs = tabs, contentPadding = PaddingValues(horizontal = PAGE_MARGIN))
                }
            }
        }
    }
}

/** A haze source above the list's: the glass buttons and the pill sample the fade instead of punching holes in it. */
@Composable
private fun PinnedFade(isPinned: Boolean, modifier: Modifier = Modifier) {
    val fadeOutAlpha by animateFloatAsState(
        targetValue = if (isPinned) 1f else 0f,
        animationSpec = if (isPinned) snap() else spring(),
        label = "EarnPicker.pinnedFadeAlpha",
    )
    val isBlurred by remember(isPinned) { derivedStateOf { isPinned || fadeOutAlpha > 0f } }

    Box(modifier = modifier.hazeSourceTangem(zIndex = 1f)) {
        TangemFade(
            position = TangemFade.Position.Top,
            variant = TangemFade.Variant.Hard,
            blur = isBlurred,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (isPinned) 1f else fadeOutAlpha },
        )
    }
}

/** 0 while the hero fills the top, 1 once it is under the bar. */
private fun LazyListState.barProgress(heroHeightPx: Float, barHeightPx: Float): Float {
    if (firstVisibleItemIndex > 0) return 1f
    if (heroHeightPx <= 0f) return 0f
    val end = heroHeightPx - barHeightPx
    val start = end - barHeightPx.coerceAtLeast(1f)
    return ((firstVisibleItemScrollOffset - start) / (end - start)).coerceIn(0f, 1f)
}

private fun LazyListState.isItemAbove(key: String, index: Int, limitPx: Float): Boolean {
    val info = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    return if (info != null) info.offset <= limitPx else firstVisibleItemIndex > index
}

/** The last section that has reached the pinned header (the last one at the end of the page), `null` before any. */
private fun LazyListState.reachedSection(
    sections: List<EarnPickerTab>,
    firstSectionIndex: Int,
    headerBottomPx: Float,
): EarnPickerTab? {
    if (sections.isEmpty()) return null
    if (canScrollBackward && !canScrollForward) return sections.last()

    return sections.withIndex()
        .lastOrNull { (position, section) -> isItemAbove(section.name, firstSectionIndex + position, headerBottomPx) }
        ?.value
}

@Composable
private fun Description(description: TextReference?, incentive: EarnIncentiveUM?) {
    if (description == null && incentive == null) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (incentive != null) EarnIncentiveBadge(incentive = incentive)
        if (description != null) DescriptionText(description = description)
    }
}

@Composable
private fun DescriptionText(description: TextReference, modifier: Modifier = Modifier) {
    Text(
        text = description.resolveReference(),
        style = TangemTheme.typography3.subheading.medium,
        color = TangemTheme.colors3.text.primary,
        modifier = modifier,
    )
}

@Composable
private fun CalculatorSection(calculator: @Composable () -> Unit) {
    Section(title = resourceReference(R.string.earn_calculator_title)) {
        Box(
            modifier = Modifier
                .padding(horizontal = PAGE_MARGIN)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(TangemTheme.colors3.bg.secondary)
                .padding(top = CALCULATOR_TOP_PADDING),
        ) {
            calculator()
        }
    }
}

@Composable
private fun BenefitsSection(content: ContentUM.Ready) {
    Section(title = resourceReference(R.string.lending_position_benefits)) {
        Column(
            modifier = Modifier.padding(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content.benefits.forEach { benefit -> EarnBenefitRow(benefit = benefit) }
        }
    }
}

/** The rows keep 8 dp of the page margin and 16 dp of their own: their text lines up with the heading. */
@Composable
private fun DetailsSection(content: ContentUM.Ready) {
    Section(title = resourceReference(R.string.earn_product_details_more_details)) {
        if (content.detailsDescription != null) {
            DescriptionText(
                description = content.detailsDescription,
                modifier = Modifier.padding(horizontal = PAGE_MARGIN, vertical = 12.dp),
            )
        }
        Column(modifier = Modifier.padding(horizontal = 8.dp)) {
            content.details.forEachIndexed { index, row ->
                EarnDetailRow(state = row, divider = index < content.details.lastIndex)
            }
        }
    }
}

@Composable
private fun Section(title: TextReference, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.resolveReference(),
            style = TangemTheme.typography3.heading.small,
            color = TangemTheme.colors3.text.primary,
            modifier = Modifier.padding(horizontal = PAGE_MARGIN, vertical = 12.dp),
        )
        content()
    }
}

@Composable
private fun LoadingBody() {
    ProvideTangemShimmer {
        Column(
            modifier = Modifier.padding(horizontal = PAGE_MARGIN),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TangemShimmer(style = TangemTheme.typography3.subheading.medium, modifier = Modifier.fillMaxWidth())
            TangemShimmer(modifier = Modifier.fillMaxWidth().height(LOADING_BODY_HEIGHT))
        }
    }
}

@Composable
private fun UnavailableBody(onRetryClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_MARGIN, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResourceSafe(R.string.common_unable_to_load),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
            textAlign = TextAlign.Center,
        )
        TangemButton(
            variant = TangemButton.Variant.Secondary,
            text = resourceReference(R.string.common_retry),
            onClick = onRetryClick,
        )
    }
}

@Composable
private fun Footer(cta: TangemButtonUM, modifier: Modifier = Modifier) {
    val pageColor = TangemTheme.colors3.bg.primary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { drawFooterFade(color = pageColor) }
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TangemButton(buttonUM = cta, modifier = Modifier.fillMaxWidth())
    }
}

private fun DrawScope.drawFooterFade(color: Color) {
    val top = FOOTER_FADE_OVERSHOOT.toPx()
    val total = size.height + top
    val ramp = FOOTER_RAMP_HEIGHT.toPx() / total
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                ramp * FOOTER_RAMP_STOP_1 to color.copy(alpha = FOOTER_RAMP_ALPHA_1),
                ramp * FOOTER_RAMP_STOP_2 to color.copy(alpha = FOOTER_RAMP_ALPHA_2),
                ramp to color.copy(alpha = FADE_ALPHA),
                1f to color.copy(alpha = FADE_ALPHA),
            ),
            startY = 0f,
            endY = total,
        ),
        topLeft = Offset(x = 0f, y = -top),
        size = Size(width = size.width, height = total),
    )
}

private val LOADING_BODY_HEIGHT = 240.dp

private const val FADE_ALPHA = 0.95f
private val FOOTER_FADE_OVERSHOOT = 16.dp
private val FOOTER_RAMP_HEIGHT = 24.dp
private const val FOOTER_RAMP_STOP_1 = 0.3f
private const val FOOTER_RAMP_STOP_2 = 0.697f
private const val FOOTER_RAMP_ALPHA_1 = 0.4f
private const val FOOTER_RAMP_ALPHA_2 = 0.85f

private val SECTION_GAP = 24.dp
private val TABS_VERTICAL_PADDING = 12.dp
private val CALCULATOR_TOP_PADDING = 40.dp
private val TITLE_SHIFT = 8.dp
private const val TITLE_FADE_START = 0.4f
private const val TABS_KEY = "tabs"

/** The hero, the title block and the description come before the first section; the tab row is one more item. */
private const val FIRST_PAGE_ITEMS = 4

@Composable
private fun PreviewContent(state: EarnPickerUM) {
    TangemThemePreviewRedesign {
        EarnPickerContent(
            state = state,
            heroVideo = null,
            heroPoster = null,
            onHeroVisibilityChange = {},
            calculator = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LOADING_BODY_HEIGHT),
                )
            },
        )
    }
}

private object PreviewData {

    private val lending = createFakeEarnProduct(FakeEarnProductPreset.Lending)
    private val vault = createFakeEarnProduct(FakeEarnProductPreset.Vault)
    private val registry = EarnProductsRegistry(products = setOf(lending, vault), rateSources = emptySet())
    private val converter = converter(isCardsLayout = false)
    private val cardsConverter = converter(isCardsLayout = true)
    private val intents = object : EarnPickerClickIntents {
        override fun onProductClick(id: EarnProductId) = Unit
        override fun onActionClick(offerId: EarnProductId, action: EarnAction) = Unit
        override fun onBlockedClick(block: EarnBlock) = Unit
        override fun onAddFundsClick() = Unit
        override fun onRetryClick(offerId: EarnProductId) = Unit
        override fun onOverviewRetryClick() = Unit
        override fun onIncentiveClick() = Unit
        override fun onTabClick(tab: EarnPickerTab) = Unit
        override fun onInfoClick(info: EarnRowInfo, row: EarnRowKind?) = Unit
        override fun onLinkClick(url: String, row: EarnRowKind?) = Unit
        override fun onCloseClick() = Unit
    }
    private val summaries = listOf(
        fakeSummary(FakeEarnProductPreset.Lending, FakeEarnPosition.None),
        fakeSummary(FakeEarnProductPreset.Vault, FakeEarnPosition.None),
    )

    private val cardSummaries = listOf(
        fakeSummary(FakeEarnProductPreset.Lending, FakeEarnPosition.None),
        fakeSummary(FakeEarnProductPreset.Vault, FakeEarnPosition.None).copy(risk = EarnRisk.Medium),
    )

    private fun converter(isCardsLayout: Boolean) = EarnPickerConverter(
        registry = registry,
        cta = EarnPickerCta(),
        toggles = object : EarnFeatureToggles {
            override val isGauntletVaultEnabled = isCardsLayout
        },
    )

    fun cards(): EarnPickerUM = cardsConverter.convert(
        product = lending,
        state = fakeReadyState(FakeEarnProductPreset.Lending, FakeEarnPosition.None),
        summaries = cardSummaries,
        selectedId = lending.id,
        ethBalance = BigDecimal.ONE,
        capacity = EarnPickerDepositCapacity.Unknown,
        intents = intents,
    )

    fun ready(
        position: FakeEarnPosition = FakeEarnPosition.None,
        ethBalance: BigDecimal = BigDecimal.ONE,
    ): EarnPickerUM = converter.convert(
        product = lending,
        state = fakeReadyState(FakeEarnProductPreset.Lending, position),
        summaries = summaries,
        selectedId = lending.id,
        ethBalance = ethBalance,
        capacity = EarnPickerDepositCapacity.Unknown,
        intents = intents,
    )

    fun loading(): EarnPickerUM = converter.initial(intents)

    fun unavailable(): EarnPickerUM = converter.unavailable(intents)
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnPickerContentReadyPreview() {
    PreviewContent(state = PreviewData.ready())
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnPickerContentCardsPreview() {
    PreviewContent(state = PreviewData.cards())
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnPickerContentLoadingPreview() {
    PreviewContent(state = PreviewData.loading())
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnPickerContentUnavailablePreview() {
    PreviewContent(state = PreviewData.unavailable())
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnPickerContentDimmedButtonPreview() {
    PreviewContent(state = PreviewData.ready(position = FakeEarnPosition.Unknown))
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnPickerContentAddFundsPreview() {
    PreviewContent(state = PreviewData.ready(ethBalance = BigDecimal.ZERO))
}