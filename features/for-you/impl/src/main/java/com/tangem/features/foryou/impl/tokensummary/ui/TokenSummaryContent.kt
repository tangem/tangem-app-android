package com.tangem.features.foryou.impl.tokensummary.ui

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.R
import com.tangem.core.ui.components.*
import com.tangem.core.ui.components.marketprice.PriceChangeInPercent
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.segmentedcontrol.TangemSegmentedControl
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_binoculars_20
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.foryou.impl.components.state.AiInsightUM
import com.tangem.features.foryou.impl.entity.forYouPeriodPickerItems
import com.tangem.features.foryou.impl.tokensummary.entity.*
import com.tangem.features.foryou.impl.tokensummary.ui.preivew.previewBottomButton
import com.tangem.features.foryou.impl.tokensummary.ui.preivew.previewContentSentiment
import com.tangem.features.foryou.impl.tokensummary.ui.preivew.previewNoOutlookSentiment
import com.tangem.features.foryou.impl.tokensummary.ui.preivew.previewTokenSummary
import com.tangem.features.foryou.impl.ui.components.AiInsightContent
import com.tangem.features.foryou.impl.ui.components.GradientScaleBar
import com.tangem.features.foryou.impl.ui.components.GradientScaleBarState
import com.tangem.features.foryou.model.ForYouPeriod
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Composable
internal fun TokenSummaryContent(
    tokenSummary: TokenSummaryUm,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val isCardLayout = tokenSummary.isCardLayout
    var buttonHeight by remember { mutableStateOf(0.dp) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = contentPadding.calculateTopPadding()),
        ) {
            when (val periodPicker = tokenSummary.periodPicker) {
                is PeriodPickerUM.Content -> TangemSegmentedControl(
                    items = if (isCardLayout) periodPicker.items.withOutlookCardTitles() else periodPicker.items,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                )
                PeriodPickerUM.Loading -> TangemSegmentedControl(
                    state = TangemSegmentedControl.State.Loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                )
                PeriodPickerUM.Empty -> Unit
            }

            tokenSummary.priceBlock?.let { priceBlock ->
                PriceBlock(
                    priceBlock = priceBlock,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 32.dp, end = 16.dp),
                )
            }

            SpacerH32()

            SentimentSection(tokenSummary = tokenSummary, isCardLayout = isCardLayout)

            IndicatorsList(
                indicators = tokenSummary.tokenSentiment.indicators,
                onInfoClick = tokenSummary.onInfoClick,
                isCard = isCardLayout,
                modifier = if (isCardLayout) {
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                } else {
                    Modifier.fillMaxWidth()
                },
            )

            // Reserve space equal to the pinned button's full height
            Spacer(modifier = Modifier.height(buttonHeight))
        }

        BottomButtons(
            bottomButton = tokenSummary.bottomButton,
            tokenSummaryButton = tokenSummary.tokenSummaryButton,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { buttonHeight = with(density) { it.height.toDp() } }
                .navigationBarsPadding()
                .padding(16.dp),
        )
    }
}

// TODO localise ([REDACTED_TASK_KEY]): variant B copy from Figma, replace with Lokalise keys
private const val OUTLOOK_CARD_TITLE = "Market indicators · Beta"
private const val OUTLOOK_CARD_UPDATED_FORMAT = "Updated: %s"
private const val OUTLOOK_CARD_PERIOD_DAY = "Day"

private fun outlookCardUpdated(date: String): String = OUTLOOK_CARD_UPDATED_FORMAT.format(date)

private fun ImmutableList<TangemSegmentedControl.Item>.withOutlookCardTitles() =
    map { item -> item.copy(label = ForYouPeriod.fromId(item.id).outlookCardTitle()) }.toImmutableList()

private fun ForYouPeriod.outlookCardTitle(): TextReference = when (this) {
    ForYouPeriod.Day -> stringReference(OUTLOOK_CARD_PERIOD_DAY)
    ForYouPeriod.Week -> resourceReference(R.string.for_you_period_week)
    ForYouPeriod.Month -> resourceReference(R.string.for_you_period_month)
}

@Composable
private fun SentimentSection(tokenSummary: TokenSummaryUm, isCardLayout: Boolean, modifier: Modifier = Modifier) {
    when (val tokenSentiment = tokenSummary.tokenSentiment) {
        is TokenSentimentUM.Content -> if (isCardLayout) {
            SentimentCard(
                tokenSentiment = tokenSentiment,
                aiInsight = tokenSummary.aiInsight,
                onOutlookInfoClick = tokenSummary.onOutlookInfoClick,
                modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else {
            SentimentsContent(
                tokenSentiment = tokenSentiment,
                aiInsight = tokenSummary.aiInsight,
                onOutlookInfoClick = tokenSummary.onOutlookInfoClick,
                modifier = modifier.padding(horizontal = 16.dp),
            )
        }
        is TokenSentimentUM.Empty -> if (isCardLayout) {
            EmptySentimentCard(
                tokenSentiment = tokenSentiment,
                modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else {
            EmptySentimentContent(
                tokenSentiment = tokenSentiment,
                modifier = modifier.padding(horizontal = 16.dp),
            )
        }
        is TokenSentimentUM.Loading -> LoadingSentimentContent(
            modifier = modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun PriceBlock(priceBlock: TokenPriceUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = priceBlock.price,
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography3.heading.medium,
        )

        SpacerH4()

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = priceBlock.periodCaption.resolveReference(),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography3.subheading.medium,
            )
            priceBlock.change?.let { change ->
                PriceChangeInPercent(
                    valueInPercent = change.text,
                    type = change.type,
                    textStyle = TangemTheme.typography3.subheading.medium,
                )
            }
        }
    }
}

@Composable
private fun BottomButtons(
    bottomButton: BottomButtonUM,
    tokenSummaryButton: TokenSummaryButtonUM?,
    modifier: Modifier = Modifier,
) {
    if (tokenSummaryButton == null) {
        BottomButton(bottomButton = bottomButton, modifier = modifier)
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TangemButton(
            modifier = Modifier.fillMaxWidth(),
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X12,
            text = tokenSummaryButton.text,
            onClick = tokenSummaryButton.onClick,
        )
        BottomButton(bottomButton = bottomButton, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun BottomButton(bottomButton: BottomButtonUM, modifier: Modifier = Modifier) {
    when (bottomButton) {
        BottomButtonUM.Loading -> RectangleShimmer(
            modifier = modifier.height(48.dp),
            radius = 12.dp,
        )
        is BottomButtonUM.Content -> PrimaryButton(
            text = bottomButton.text.resolveReference(),
            modifier = modifier,
            enabled = bottomButton.isEnabled,
            onClick = bottomButton.onClick,
        )
    }
}

@Composable
private fun EmptySentimentContent(tokenSentiment: TokenSentimentUM.Empty, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = tokenSentiment.message.resolveReference(),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.heading.small,
        )

        if (tokenSentiment.hasScale) {
            GradientScaleBar(
                state = GradientScaleBarState.NoData,
                modifier = Modifier.padding(vertical = 40.dp),
            )
        } else {
            SpacerH32()
        }
    }
}

@Composable
private fun LoadingSentimentContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResourceSafe(R.string.token_summary_title),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.heading.small,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        SpacerH8()

        RectangleShimmer(
            modifier = Modifier.size(width = 140.dp, height = 24.dp),
        )

        SpacerH8()

        RectangleShimmer(
            modifier = Modifier.size(width = 180.dp, height = 16.dp),
        )

        GradientScaleBar(
            state = GradientScaleBarState.Loading,
            modifier = Modifier.padding(vertical = 40.dp),
        )
    }
}

@Composable
private fun SentimentsContent(
    tokenSentiment: TokenSentimentUM.Content,
    aiInsight: AiInsightUM,
    onOutlookInfoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OutlookTitle(
            title = stringResourceSafe(R.string.token_summary_title),
            isInfoVisible = tokenSentiment.isOutlookInfoVisible,
            onClick = onOutlookInfoClick,
            textStyle = TangemTheme.typography3.heading.small,
        )

        SpacerH4()

        Text(
            text = tokenSentiment.sentiment.resolveReference(),
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography3.heading.small,
        )

        SpacerH4()

        Text(
            text = tokenSentiment.lastUpdate.resolveReference(),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.caption.medium,
        )

        GradientScaleBar(
            state = GradientScaleBarState.Content(
                value = tokenSentiment.totalScore,
                range = -tokenSentiment.scaleMax..tokenSentiment.scaleMax,
            ),
            modifier = Modifier.padding(vertical = 40.dp),
        )

        if (aiInsight is AiInsightUM.Displayed) SpacerH8()

        AiInsightContent(
            aiInsightUM = aiInsight,
            modifier = Modifier.padding(bottom = 16.dp),
        )
    }
}

@Composable
private fun OutlookTitle(
    title: String,
    isInfoVisible: Boolean,
    onClick: () -> Unit,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = if (isInfoVisible) {
            modifier.clickableSingle(
                onClickLabel = stringResourceSafe(R.string.common_more_info),
                role = Role.Button,
                onClick = onClick,
            )
        } else {
            modifier
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f, fill = false),
            color = TangemTheme.colors3.text.secondary,
            style = textStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (isInfoVisible) {
            Icon(
                modifier = Modifier.size(16.dp),
                painter = painterResource(id = R.drawable.ic_information_24),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.tertiary,
            )
        }
    }
}

@Composable
private fun SentimentCard(
    tokenSentiment: TokenSentimentUM.Content,
    aiInsight: AiInsightUM,
    onOutlookInfoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlookCard(modifier = modifier.fillMaxWidth()) {
        SentimentCardBody(
            tokenSentiment = tokenSentiment,
            aiInsight = aiInsight,
            onOutlookInfoClick = onOutlookInfoClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        )
    }
}

@Composable
private fun SentimentCardBody(
    tokenSentiment: TokenSentimentUM.Content,
    aiInsight: AiInsightUM,
    onOutlookInfoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            OutlookTitle(
                title = OUTLOOK_CARD_TITLE,
                isInfoVisible = tokenSentiment.isOutlookInfoVisible,
                onClick = onOutlookInfoClick,
                textStyle = TangemTheme.typography3.caption.medium,
                modifier = Modifier.padding(end = 8.dp),
            )
            tokenSentiment.lastUpdateDate?.let { date ->
                Text(
                    text = outlookCardUpdated(date),
                    color = TangemTheme.colors3.text.secondary,
                    style = TangemTheme.typography3.caption.medium,
                )
            }
        }

        SpacerH8()

        Text(
            text = tokenSentiment.sentiment.resolveReference(),
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography3.heading.small,
        )

        SpacerH16()

        GradientScaleBar(
            state = GradientScaleBarState.Content(
                value = tokenSentiment.totalScore,
                range = -tokenSentiment.scaleMax..tokenSentiment.scaleMax,
            ),
        )

        if (aiInsight !is AiInsightUM.Hide) SpacerH24()

        AiInsightContent(aiInsightUM = aiInsight)
    }
}

@Composable
private fun EmptySentimentCard(tokenSentiment: TokenSentimentUM.Empty, modifier: Modifier = Modifier) {
    val icon = when (tokenSentiment) {
        is TokenSentimentUM.Empty.NotEnoughIndicators -> TangemAvatar.UiState.Icon(imageVector = Icons.ic_binoculars_20)
        else -> TangemAvatar.UiState.Icon(iconRes = R.drawable.ic_alert_24)
    }

    OutlookCard(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 156.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TangemAvatar(state = icon, size = TangemAvatar.Size.X40)
            Text(
                text = tokenSentiment.cardMessage.resolveReference(),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography3.caption.medium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun OutlookCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    TangemSurface(
        modifier = modifier,
        color = TangemTheme.colors3.bg.transparent.primary,
        shape = RoundedCornerShape(24.dp),
        content = content,
    )
}

@Composable
private fun IndicatorsList(
    indicators: ImmutableList<TokenIndicatorUM>,
    onInfoClick: (TokenIndicatorUM.Loaded) -> Unit,
    isCard: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isCard) {
        OutlookCard(modifier = modifier) {
            IndicatorRows(indicators = indicators, onInfoClick = onInfoClick, isCard = true)
        }
    } else {
        IndicatorRows(indicators = indicators, onInfoClick = onInfoClick, isCard = false, modifier = modifier)
    }
}

@Composable
private fun IndicatorRows(
    indicators: ImmutableList<TokenIndicatorUM>,
    onInfoClick: (TokenIndicatorUM.Loaded) -> Unit,
    isCard: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        indicators.forEachIndexed { index, indicator ->
            IndicatorRow(
                indicator = indicator,
                showDivider = !isCard || index != indicators.lastIndex,
                // A skeleton row has no name and no description to open — nothing to click
                onInfoClick = if (indicator is TokenIndicatorUM.Loaded) {
                    { onInfoClick(indicator) }
                } else {
                    {}
                },
            )
        }
    }
}

@Composable
private fun IndicatorRow(
    indicator: TokenIndicatorUM,
    showDivider: Boolean,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemRow(
        modifier = modifier,
        divider = showDivider,
        includeInnerPaddings = true,
        contentLead = TangemRowContentLead.Equal,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        titleSlot = { IndicatorRowTitle(indicator = indicator, onInfoClick = onInfoClick) },
        valueSlot = {
            when (indicator) {
                is TokenIndicatorUM.Content -> {
                    TangemBadge(
                        text = indicator.scoreBadgeText,
                        status = TangemBadge.Status.Neutral,
                        variant = TangemBadge.Variant.Tinted,
                        size = TangemBadge.Size.X6,
                    )
                    TangemBadge(
                        text = indicator.sentimentBadgeText,
                        status = indicator.sentimentBadgeStatus,
                        variant = TangemBadge.Variant.Tinted,
                        size = TangemBadge.Size.X6,
                    )
                }
                is TokenIndicatorUM.Loading -> {
                    RectangleShimmer(
                        modifier = Modifier.size(width = 48.dp, height = 24.dp),
                        radius = 12.dp,
                    )
                }
                is TokenIndicatorUM.NoData -> {
                    TangemBadge(
                        text = resourceReference(R.string.common_none),
                        status = TangemBadge.Status.Neutral,
                        variant = TangemBadge.Variant.Tinted,
                        size = TangemBadge.Size.X6,
                    )
                }
            }
        },
    )
}

/** Only a row built from a reading has a name — the skeleton row shimmers instead, with nothing to explain. */
@Composable
private fun IndicatorRowTitle(indicator: TokenIndicatorUM, onInfoClick: () -> Unit, modifier: Modifier = Modifier) {
    when (indicator) {
        is TokenIndicatorUM.Loaded -> Row(
            modifier = modifier
                .clickableSingle(onClick = onInfoClick)
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = indicator.title,
                color = TangemTheme.colors3.text.primary,
                style = TangemTheme.typography3.caption.medium,
            )
            Icon(
                modifier = Modifier.size(16.dp),
                painter = painterResource(id = R.drawable.ic_information_24),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.tertiary,
            )
        }
        is TokenIndicatorUM.Loading -> RectangleShimmer(
            modifier = modifier
                .padding(vertical = 3.dp)
                .size(width = 72.dp, height = 16.dp),
            radius = 8.dp,
        )
    }
}

// region Preview

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentPreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Content(
                    forYouPeriodPickerItems(selected = ForYouPeriod.Day, onClick = {}),
                ),
                tokenSentiment = previewContentSentiment,
            ),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "Price block · Light", showBackground = true, widthDp = 360)
@Preview(name = "Price block · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentPriceBlockPreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Content(
                    forYouPeriodPickerItems(selected = ForYouPeriod.Day, onClick = {}),
                ),
                tokenSentiment = previewContentSentiment,
            ).copy(
                isCardLayout = true,
                priceBlock = TokenPriceUM(
                    price = "$2,345.67",
                    periodCaption = stringReference("Mar 1 – Now"),
                    change = TokenPriceUM.Change(text = "1.23%", type = PriceChangeType.UP),
                ),
            ),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "Token summary button · Light", showBackground = true, widthDp = 360)
@Preview(name = "Token summary button · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentButtonPreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Content(
                    forYouPeriodPickerItems(selected = ForYouPeriod.Day, onClick = {}),
                ),
                tokenSentiment = previewContentSentiment,
            ).copy(
                tokenSummaryButton = TokenSummaryButtonUM(
                    text = stringReference("Go to token summary"),
                    onClick = {},
                ),
            ),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "Loading · Light", showBackground = true, widthDp = 360)
@Preview(name = "Loading · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentLoadingPreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Loading,
                tokenSentiment = TokenSentimentUM.Loading,
                bottomButton = BottomButtonUM.Loading,
            ),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "No response · Light", showBackground = true, widthDp = 360)
@Preview(name = "No response · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentNoResponsePreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Empty,
                tokenSentiment = TokenSentimentUM.Empty.NoResponse,
                bottomButton = previewBottomButton(text = resourceReference(R.string.common_add_funds)),
            ),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "No outlook · Light", showBackground = true, widthDp = 360)
@Preview(name = "No outlook · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentNoOutlookPreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Empty,
                tokenSentiment = previewNoOutlookSentiment,
                bottomButton = previewBottomButton(text = resourceReference(R.string.common_add_funds)),
            ),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "Swap unavailable · Light", showBackground = true, widthDp = 360)
@Preview(name = "Swap unavailable · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentSwapUnavailablePreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Empty,
                tokenSentiment = previewContentSentiment,
                bottomButton = previewBottomButton(isEnabled = false),
            ),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "Card · No outlook · Light", showBackground = true, widthDp = 360)
@Preview(name = "Card · No outlook · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentCardNoOutlookPreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Empty,
                tokenSentiment = previewNoOutlookSentiment,
                bottomButton = previewBottomButton(text = resourceReference(R.string.common_add_funds)),
            ).copy(isCardLayout = true),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

@Preview(name = "Card · No response · Light", showBackground = true, widthDp = 360)
@Preview(name = "Card · No response · Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TokenSummaryContentCardNoResponsePreview() {
    TangemThemePreviewRedesign {
        TokenSummaryContent(
            tokenSummary = previewTokenSummary(
                periodPickerUm = PeriodPickerUM.Empty,
                tokenSentiment = TokenSentimentUM.Empty.NoResponse,
                bottomButton = previewBottomButton(text = resourceReference(R.string.common_add_funds)),
            ).copy(isCardLayout = true),
            contentPadding = PaddingValues.Zero,
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}
// endregion