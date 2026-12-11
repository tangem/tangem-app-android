package com.tangem.features.onramp.main.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.tangem.core.res.R
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.res.TangemThemeRedesign
import com.tangem.core.ui.test.OnrampOffersBlockTestTags
import com.tangem.domain.onramp.model.OnrampPaymentMethod
import com.tangem.domain.onramp.model.OnrampProcessingTime
import com.tangem.domain.onramp.model.PaymentMethodType
import com.tangem.features.marketing.api.MarketingBannerComponent
import com.tangem.features.onramp.main.entity.*
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun OnrampOffersContent(
    state: OnrampOffersBlockUM,
    linkedMarketingBannerComponent: MarketingBannerComponent,
    ctaMarketingBannerComponent: MarketingBannerComponent? = null,
) {
    val layout = state.layoutFor(ctaMarketingBannerComponent?.replacedSlots().orEmpty())
    if (state == OnrampOffersBlockUM.Empty && layout.recommendedRows.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        layout.recentOffer?.let { recentOffer ->
            Text(
                modifier = Modifier.padding(start = 12.dp),
                text = stringResourceSafe(R.string.onramp_recently_used_title),
                style = TangemTheme.typography.subtitle2,
                color = TangemTheme.colors3.text.secondary,
            )
            SpacerH(8.dp)
            OfferWithLinkedBanner(recentOffer, linkedMarketingBannerComponent)
            SpacerH(16.dp)
        }

        RecommendedOffersContent(layout.recommendedRows, linkedMarketingBannerComponent, ctaMarketingBannerComponent)

        if (state == OnrampOffersBlockUM.Loading) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                LoadingBlock()
            }
        }

        layout.allOffersButton?.let { button ->
            OnrampAllOffersButton(config = button)
        }
    }
}

@Composable
private fun RecommendedOffersContent(
    rows: ImmutableList<OnrampRecommendedRowUM>,
    linkedMarketingBannerComponent: MarketingBannerComponent,
    ctaMarketingBannerComponent: MarketingBannerComponent?,
) {
    if (rows.isEmpty()) return
    RecommendedTitle()
    SpacerH(8.dp)
    rows.fastForEach { row ->
        when (row) {
            is OnrampRecommendedRowUM.Offer -> {
                val offer = row.offer
                key("${offer.paymentMethod.id} ${offer.providerName}") {
                    OfferWithLinkedBanner(offer, linkedMarketingBannerComponent)
                }
            }
            is OnrampRecommendedRowUM.Banner -> key(row.slot) {
                TangemThemeRedesign {
                    ctaMarketingBannerComponent?.CtaContent(row.slot, Modifier.fillMaxWidth())
                }
            }
        }
        SpacerH(8.dp)
    }
}

@Composable
private fun RecommendedTitle() {
    Text(
        modifier = Modifier.padding(vertical = 12.dp),
        text = stringResourceSafe(R.string.onramp_recommended_title),
        style = TangemTheme.typography3.subheading.medium,
        color = TangemTheme.colors3.text.primary,
    )
}

@Composable
internal fun OfferWithLinkedBanner(offer: OnrampOfferUM, linkedMarketingBannerComponent: MarketingBannerComponent) {
    val hasBanner = linkedMarketingBannerComponent.hasLinkedBanner(offer.providerId)
    // Square the offer's bottom corners so the bottom-rounded banner glues to it as one card.
    Offer(offer, roundBottom = !hasBanner)
    if (hasBanner) {
        TangemThemeRedesign {
            linkedMarketingBannerComponent.LinkedContent(
                providerId = offer.providerId,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun OfferHeader(advantage: OnrampOfferAdvantagesUM) {
    when (advantage) {
        OnrampOfferAdvantagesUM.GreatRate -> {
            Text(
                text = stringResourceSafe(R.string.express_provider_great_rate),
                style = TangemTheme.typography.caption1,
                color = TangemTheme.colors3.icon.accent.blue,
                modifier = Modifier.testTag(OnrampOffersBlockTestTags.BEST_RATE_TITLE),
            )
        }
        OnrampOfferAdvantagesUM.Restricted -> {
            Text(
                modifier = Modifier
                    .background(
                        color = TangemTheme.colors3.bg.primary,
                        shape = RoundedCornerShape(4.dp),
                    )
                    .padding(horizontal = 4.dp),
                text = stringResourceSafe(R.string.common_not_available),
                style = TangemTheme.typography.caption1,
                color = TangemTheme.colors3.text.secondary,
            )
        }
        OnrampOfferAdvantagesUM.Default -> {
            Text(
                text = stringResourceSafe(R.string.onramp_title_you_get),
                style = TangemTheme.typography.caption2,
                color = TangemTheme.colors3.text.secondary,
            )
        }
        OnrampOfferAdvantagesUM.BestRate -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(CoreUiR.drawable.ic_best_rate_16),
                    tint = TangemTheme.colors3.icon.accent.blue,
                    contentDescription = null,
                    modifier = Modifier.testTag(OnrampOffersBlockTestTags.BEST_RATE_ICON),
                )
                Text(
                    text = stringResourceSafe(R.string.express_provider_best_rate),
                    style = TangemTheme.typography.caption1,
                    color = TangemTheme.colors3.icon.accent.blue,
                    modifier = Modifier.testTag(OnrampOffersBlockTestTags.BEST_RATE_TITLE),
                )
            }
        }
        OnrampOfferAdvantagesUM.Fastest -> {
            Text(
                text = stringResourceSafe(R.string.onramp_offer_type_fastet),
                style = TangemTheme.typography.caption1,
                color = TangemTheme.colors3.icon.accent.yellow,
            )
        }
        is OnrampOfferAdvantagesUM.Unavailable -> {
            val textResId = when (advantage) {
                OnrampOfferAdvantagesUM.Unavailable.MinAmount -> R.string.onramp_provider_min_amount
                OnrampOfferAdvantagesUM.Unavailable.MaxAmount -> R.string.onramp_provider_max_amount
            }
            Text(
                text = stringResourceSafe(textResId, ""),
                style = TangemTheme.typography.caption1,
                color = TangemTheme.colors3.text.secondary,
            )
        }
    }
}

@Composable
internal fun RateBlock(rate: String, diff: TextReference?, isOfferUnavailable: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = rate,
            style = TangemTheme.typography.subtitle1,
            color = if (isOfferUnavailable) TangemTheme.colors3.text.secondary else TangemTheme.colors3.text.primary,
            modifier = Modifier.testTag(OnrampOffersBlockTestTags.OFFER_TOKEN_AMOUNT),
        )

        if (diff != null) {
            Text(
                modifier = Modifier
                    .background(
                        color = TangemTheme.colors3.text.accent.red.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(4.dp),
                    )
                    .padding(horizontal = 4.dp),
                text = diff.resolveReference(),
                style = TangemTheme.typography.caption1,
                color = TangemTheme.colors3.text.accent.red,
            )
        }
    }
}

/**
 * Express `maxDuration` wins over the hard-coded [PaymentMethodType.getProcessingSpeed] table. [processingTime] is null
 * when the quote has no `maxDuration` or it is above the scale, and then [speed] decides the label.
 */
@Composable
internal fun TimingBlock(speed: PaymentMethodType.PaymentSpeed, processingTime: OnrampProcessingTime? = null) {
    val timingText = if (processingTime != null) {
        processingTimeText(processingTime)
    } else {
        paymentSpeedText(speed)
    }

    Text(
        text = timingText,
        style = TangemTheme.typography.caption2,
        color = TangemTheme.colors3.text.secondary,
        modifier = Modifier.testTag(OnrampOffersBlockTestTags.TIMING_TEXT),
    )
}

@Suppress("MagicNumber")
@Composable
private fun processingTimeText(processingTime: OnrampProcessingTime): String = when (processingTime) {
    OnrampProcessingTime.INSTANT -> stringResourceSafe(id = R.string.onramp_instant_status)
    OnrampProcessingTime.FROM_3_TO_5_MIN -> stringResourceSafe(R.string.onramp_timing_minutes_range, 3, 5)
    OnrampProcessingTime.FROM_5_TO_10_MIN -> stringResourceSafe(R.string.onramp_timing_minutes_range, 5, 10)
    OnrampProcessingTime.FROM_10_TO_30_MIN -> stringResourceSafe(R.string.onramp_timing_minutes_range, 10, 30)
    OnrampProcessingTime.UP_TO_1_HOUR -> pluralStringResourceSafe(id = R.plurals.onramp_timing_hours, count = 1, 1)
    OnrampProcessingTime.UP_TO_1_DAY -> pluralStringResourceSafe(id = R.plurals.onramp_timing_days, count = 1, 1)
    OnrampProcessingTime.UP_TO_3_DAYS -> pluralStringResourceSafe(id = R.plurals.onramp_timing_days, count = 3, 3)
}

@Composable
private fun paymentSpeedText(speed: PaymentMethodType.PaymentSpeed): String {
    return when (speed) {
        PaymentMethodType.PaymentSpeed.Instant -> {
            stringResourceSafe(id = R.string.onramp_instant_status)
        }
        PaymentMethodType.PaymentSpeed.FewMin -> {
            stringResourceSafe(
                id = R.string.onramp_timing_minutes,
                FEW_MINS_VALUE,
            )
        }
        PaymentMethodType.PaymentSpeed.FewDays -> {
            pluralStringResourceSafe(
                id = R.plurals.onramp_timing_days,
                count = FEW_DAYS_VALUE,
                FEW_DAYS_VALUE,
            )
        }
        PaymentMethodType.PaymentSpeed.PlentyDays -> {
            pluralStringResourceSafe(
                id = R.plurals.onramp_timing_days,
                count = PLENTY_DAYS_VALUE,
                PLENTY_DAYS_VALUE,
            )
        }
        PaymentMethodType.PaymentSpeed.Unknown -> ""
    }
}

@Composable
internal fun DrawDot(color: Color) {
    Spacer(
        modifier = Modifier
            .size(4.dp)
            .drawWithCache {
                val radius = size.minDimension / 2f
                onDrawBehind {
                    drawCircle(
                        color = color,
                        radius = radius,
                    )
                }
            },
    )
}

@Composable
private fun LoadingBlock(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SpacerH(100.dp)

        Text(
            text = stringResourceSafe(R.string.onramp_fetching_best_rates),
            style = TangemTheme.typography.subtitle2,
            color = TangemTheme.colors3.text.secondary,
        )

        SpacerH(8.dp)

        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            color = TangemTheme.colors3.icon.secondary,
            strokeWidth = 2.dp,
        )
    }
}

// will be hardcoded till server will be ready to provide this values
private const val FEW_MINS_VALUE = "3-5"
private const val FEW_DAYS_VALUE = 3
private const val PLENTY_DAYS_VALUE = 5

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OnrampOffersContentPreview() {
    val state = OnrampOffersBlockUM.Content(
        recentOffer = OnrampOfferUM(
            category = OnrampOfferCategoryUM.RecentlyUsed,
            advantages = OnrampOfferAdvantagesUM.Default,
            paymentMethod = OnrampPaymentMethod(
                id = "card",
                name = "Card",
                imageUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/express/PaymentMethods/visa-mc.png",
                type = PaymentMethodType.CARD,
            ),
            providerId = "simplex",
            providerName = "Simplex",
            rate = "0,00045334 BTC",
            diff = stringReference("–27%"),
            onBuyClicked = {},
            processingTime = OnrampProcessingTime.FROM_5_TO_10_MIN,
        ),
        recommended = persistentListOf(
            OnrampOfferUM(
                category = OnrampOfferCategoryUM.Recommended,
                advantages = OnrampOfferAdvantagesUM.GreatRate,
                paymentMethod = OnrampPaymentMethod(
                    id = "card",
                    name = "Card",
                    imageUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/express/PaymentMethods/visa-mc.png",
                    type = PaymentMethodType.CARD,
                ),
                providerId = "simplex",
                providerName = "Simplex",
                rate = "0,0245334 BTC",
                diff = null,
                onBuyClicked = {},
            ),
            OnrampOfferUM(
                category = OnrampOfferCategoryUM.Recommended,
                advantages = OnrampOfferAdvantagesUM.Fastest,
                paymentMethod = OnrampPaymentMethod(
                    id = "card",
                    name = "Card",
                    imageUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/express/PaymentMethods/visa-mc.png",
                    type = PaymentMethodType.SEPA,
                ),
                providerId = "simplex",
                providerName = "Simplex",
                rate = "0,00145334 BTC",
                diff = stringReference("–0.07%"),
                onBuyClicked = {},
            ),
        ),
        onrampAllOffersButtonConfig = OnrampAllOffersButtonConfig(
            title = TextReference.Res(R.string.onramp_all_offers_button_title),
            onClick = { },
        ),
    )
    TangemThemePreview {
        OnrampOffersContent(state = state, linkedMarketingBannerComponent = object : MarketingBannerComponent {
            @Composable
            override fun Content(modifier: Modifier) = Unit
        })
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OnrampOffersLoadingPreview() {
    TangemThemePreview {
        OnrampOffersContent(
            state = OnrampOffersBlockUM.Loading,
            linkedMarketingBannerComponent = object : MarketingBannerComponent {
                @Composable
                override fun Content(modifier: Modifier) = Unit
            },
        )
    }
}