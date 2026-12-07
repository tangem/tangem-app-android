package com.tangem.features.moneyaccount.main.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.text.applyBladeBrush
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.ds2.row.*
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_cloud_exclamation_20
import com.tangem.core.ui.test.MoneyAccountTestTags
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import com.tangem.features.moneyaccount.main.impl.R
import com.tangem.features.moneyaccount.main.model.converter.MoneyAccountCurrencyAppearanceConverter
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountCurrencyRowUM
import com.tangem.utils.StringsSigns.DASH_SIGN

private const val INACTIVE_FLAG_ALPHA = 0.2f

@Composable
internal fun MoneyAccountCurrencyRowContent(
    state: MoneyAccountCurrencyRowUM,
    isBalanceHidden: Boolean,
    isGrouped: Boolean,
    modifier: Modifier = Modifier,
) {
    val appearance = state.appearance
    when (val accountState = state.state) {
        is MoneyAccountMainUM.Empty -> Unit
        is MoneyAccountMainUM.NotStarted -> if (isGrouped) {
            CurrencyNotStartedRow(
                appearance = appearance,
                onDetailsClick = accountState.onDetailsClick,
                modifier = modifier,
            )
        }
        is MoneyAccountMainUM.Onboarding -> CurrencyRow(
            appearance = appearance,
            isGrouped = isGrouped,
            subtitle = accountState.subtitle,
            isBalanceHidden = isBalanceHidden,
            isActionRequired = accountState.isActionRequired,
            modifier = modifier,
            onClick = accountState.onClick,
        )
        is MoneyAccountMainUM.Failed -> CurrencyRow(
            appearance = appearance,
            isGrouped = isGrouped,
            subtitle = accountState.subtitle,
            isBalanceHidden = isBalanceHidden,
            subtitleColor = TangemTheme.colors3.text.status.error,
            modifier = modifier,
            onClick = accountState.onClick,
        )
        is MoneyAccountMainUM.Content -> CurrencyRow(
            appearance = appearance,
            isGrouped = isGrouped,
            subtitle = accountState.subtitle,
            balance = accountState.balance,
            isBalanceHidden = isBalanceHidden,
            isActionRequired = accountState.isActionRequired,
            modifier = modifier,
            onClick = accountState.onClick,
        )
        is MoneyAccountMainUM.Unavailable -> CurrencyUnavailableRow(
            appearance = appearance,
            isGrouped = isGrouped,
            modifier = modifier,
        )
    }
}

@Composable
private fun CurrencyRow(
    appearance: MoneyAccountCurrencyRowUM.AppearanceUM,
    isGrouped: Boolean,
    subtitle: TextReference,
    isBalanceHidden: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    balance: MoneyAccountMainUM.BalanceUM? = null,
    subtitleColor: Color = TangemTheme.colors3.text.secondary,
    isActionRequired: Boolean = false,
) {
    Box(modifier = modifier) {
        TangemRow(
            modifier = Modifier
                .currencyCard(isActionRequired = isActionRequired, isGrouped = isGrouped)
                .testTag(appearance.testTag),
            contentLead = TangemRowContentLead.Start,
            verticalAlignment = TangemRowVerticalAlignment.Center,
            onClick = onClick,
            startSlot = { CurrencyFlag(flagRes = appearance.flagRes, isInactive = false) },
            titleSlot = {
                TangemRowText(
                    text = appearance.title,
                    role = TangemRowTextRole.Title,
                )
            },
            subtitleSlot = if (!subtitle.isNullOrEmpty()) {
                {
                    Text(
                        text = subtitle.resolveReference(),
                        color = if (isActionRequired) TangemTheme.colors3.text.status.warning else subtitleColor,
                        style = TangemTheme.typography3.caption.medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                null
            },
            valueSlot = balance?.let {
                {
                    CurrencyFiatAmount(
                        text = balance.amount.orMaskWithStars(isBalanceHidden).resolveReference(),
                        isBalanceFlickering = balance.isFlickering,
                        isBalanceFromCache = balance.isFromCache,
                    )
                }
            },
            subvalueSlot = balance?.let {
                { TangemRowText(text = balance.currency, role = TangemRowTextRole.Subvalue) }
            },
        )
        if (isActionRequired && !isGrouped) {
            TangemGlowRing(
                modifier = Modifier.matchParentSize(),
                variant = TangemGlowRing.Variant.Warning,
                cornerRadius = 24.dp,
            )
        }
    }
}

@Composable
private fun CurrencyUnavailableRow(
    appearance: MoneyAccountCurrencyRowUM.AppearanceUM,
    isGrouped: Boolean,
    modifier: Modifier = Modifier,
) {
    TangemRow(
        modifier = modifier
            .currencyCard(isActionRequired = false, isGrouped = isGrouped)
            .testTag(appearance.testTag),
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = { CurrencyFlag(flagRes = appearance.flagRes, isInactive = true) },
        titleSlot = {
            Text(
                text = appearance.title.resolveReference(),
                color = TangemTheme.colors3.text.tertiary,
                style = TangemTheme.typography3.body.medium,
            )
        },
        subtitleSlot = {
            Text(
                text = DASH_SIGN,
                color = TangemTheme.colors3.text.tertiary,
                style = TangemTheme.typography3.caption.medium,
            )
        },
    )
}

@Composable
private fun CurrencyNotStartedRow(
    appearance: MoneyAccountCurrencyRowUM.AppearanceUM,
    onDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemRow(
        modifier = modifier.testTag(appearance.testTag),
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        onClick = onDetailsClick,
        startSlot = { CurrencyFlag(flagRes = appearance.flagRes, isInactive = true) },
        titleSlot = {
            Text(
                text = appearance.title.resolveReference(),
                color = TangemTheme.colors3.text.tertiary,
                style = TangemTheme.typography3.body.medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        subtitleSlot = {
            Text(
                text = appearance.subtitle.resolveReference(),
                color = TangemTheme.colors3.text.tertiary,
                style = TangemTheme.typography3.caption.medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        endSlot = {
            TangemButton(
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X8,
                text = resourceReference(R.string.money_account_main_details_button),
                onClick = onDetailsClick,
            )
        },
    )
}

@Composable
private fun CurrencyFlag(@DrawableRes flagRes: Int, isInactive: Boolean) {
    Image(
        painter = painterResource(id = flagRes),
        contentDescription = null,
        modifier = Modifier
            .size(40.dp)
            .alpha(if (isInactive) INACTIVE_FLAG_ALPHA else 1f),
    )
}

@Composable
private fun CurrencyFiatAmount(text: String, isBalanceFlickering: Boolean, isBalanceFromCache: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (isBalanceFromCache) {
            Icon(
                modifier = Modifier
                    .size(20.dp)
                    .testTag(MoneyAccountTestTags.MAIN_ROW_CACHE_ICON),
                imageVector = Icons.ic_cloud_exclamation_20,
                tint = TangemTheme.colors3.icon.primary,
                contentDescription = null,
            )
        }
        Text(
            text = text,
            style = TangemTheme.typography3.body.medium.applyBladeBrush(
                isEnabled = isBalanceFlickering,
                textColor = TangemTheme.colors3.text.primary,
            ),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Modifier.currencyCard(isActionRequired: Boolean, isGrouped: Boolean): Modifier = if (isGrouped) {
    this
} else {
    clip(RoundedCornerShape(24.dp))
        .background(
            if (isActionRequired) TangemTheme.colors3.bg.status.warningSubtle else TangemTheme.colors3.bg.secondary,
        )
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MoneyAccountCurrencyRowContent_Preview(
    @PreviewParameter(MoneyAccountCurrencyRowContentPreviewParameterProvider::class)
    state: MoneyAccountMainUM,
) {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.secondary)
                .padding(16.dp),
        ) {
            MoneyAccountCurrency.entries.forEach { currency ->
                MoneyAccountCurrencyRowContent(
                    state = MoneyAccountCurrencyRowUM(
                        appearance = MoneyAccountCurrencyAppearanceConverter().convert(currency),
                        state = state,
                    ),
                    isBalanceHidden = false,
                    isGrouped = true,
                    modifier = Modifier,
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MoneyAccountCurrencyRowContent_Ungrouped_Preview(
    @PreviewParameter(MoneyAccountCurrencyRowContentPreviewParameterProvider::class)
    state: MoneyAccountMainUM,
) {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MoneyAccountCurrency.entries.forEach { currency ->
                MoneyAccountCurrencyRowContent(
                    state = MoneyAccountCurrencyRowUM(
                        appearance = MoneyAccountCurrencyAppearanceConverter().convert(currency),
                        state = state,
                    ),
                    isBalanceHidden = false,
                    isGrouped = false,
                    modifier = Modifier,
                )
            }
        }
    }
}

private class MoneyAccountCurrencyRowContentPreviewParameterProvider :
    CollectionPreviewParameterProvider<MoneyAccountMainUM>(
        collection = listOf(
            MoneyAccountMainUM.NotStarted(onDetailsClick = {}),
            MoneyAccountMainUM.Unavailable,
            MoneyAccountMainUM.Onboarding(
                subtitle = TextReference.Str("Activating…"),
                isActionRequired = false,
                onClick = {},
            ),
            MoneyAccountMainUM.Onboarding(
                subtitle = TextReference.Str("Action required"),
                isActionRequired = true,
                onClick = {},
            ),
            MoneyAccountMainUM.Failed(subtitle = TextReference.Str("Failed"), onClick = {}),
            MoneyAccountMainUM.Content(
                subtitle = TextReference.Str("SEPA"),
                balance = previewBalance,
                isActionRequired = false,
                onClick = {},
            ),
            MoneyAccountMainUM.Content(
                subtitle = TextReference.Str("Action required"),
                balance = previewBalance,
                isActionRequired = true,
                onClick = {},
            ),
        ),
    )

private val previewBalance = MoneyAccountMainUM.BalanceUM(
    amount = TextReference.Str("€1,545.35"),
    currency = TextReference.Str("EUR"),
    isFlickering = false,
    isFromCache = false,
)
// endregion