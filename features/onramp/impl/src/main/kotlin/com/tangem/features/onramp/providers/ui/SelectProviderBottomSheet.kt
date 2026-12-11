package com.tangem.features.onramp.providers.ui

import android.content.res.Configuration
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.tangem.core.res.R
import com.tangem.core.ui.components.RectangleShimmer
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.bottomsheets.sheet.TangemBottomSheet
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.SelectProviderBottomSheetTestTags
import com.tangem.domain.onramp.model.OnrampPaymentMethod
import com.tangem.features.onramp.paymentmethod.ui.PaymentMethodIcon
import com.tangem.features.onramp.providers.entity.ProviderListItemUM
import com.tangem.features.onramp.providers.entity.SelectPaymentAndProviderUM
import com.tangem.features.onramp.providers.model.previewData.SelectProviderPreviewData
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun SelectProviderBottomSheet(config: TangemBottomSheetConfig, content: @Composable () -> Unit) {
    TangemBottomSheet<TangemBottomSheetConfigContent.Empty>(
        config = config,
        titleText = resourceReference(R.string.express_choose_providers_title),
        content = { content() },
    )
}

@Composable
internal fun SelectProviderBottomSheetContent(state: SelectPaymentAndProviderUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(TangemTheme.colors3.bg.primary)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResourceSafe(id = R.string.onramp_choose_provider_title_hint),
            style = TangemTheme.typography.caption2,
            color = TangemTheme.colors3.text.secondary,
            textAlign = TextAlign.Center,
        )
        PaymentMethodBlock(
            modifier = Modifier.padding(top = 20.dp, bottom = 16.dp),
            state = state.selectedPaymentMethod.paymentMethod,
            isClickEnabled = state.isPaymentMethodClickEnabled,
            onPaymentMethodClick = state.onPaymentMethodClick,
        )
        state.selectedPaymentMethod.providers.fastForEach { provider ->
            key(provider.providerId) { ProviderItem(state = provider) }
        }
        OnrampMoreProviders()
    }
}

@Composable
private fun PaymentMethodBlock(
    state: OnrampPaymentMethod,
    isClickEnabled: Boolean,
    onPaymentMethodClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = 1.dp,
                color = TangemTheme.colors3.border.tertiary,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(enabled = isClickEnabled, onClick = onPaymentMethodClick)
            .padding(all = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaymentMethodIcon(method = state)
        Column(modifier = Modifier.weight(1F)) {
            Text(
                text = stringResourceSafe(id = R.string.onramp_pay_with),
                style = TangemTheme.typography.body2,
                color = TangemTheme.colors3.text.secondary,
                modifier = Modifier.testTag(SelectProviderBottomSheetTestTags.PAYMENT_METHOD_TITLE),
            )
            Text(
                text = state.name,
                style = TangemTheme.typography.caption2,
                color = TangemTheme.colors3.text.primary,
                modifier = Modifier.testTag(SelectProviderBottomSheetTestTags.PAYMENT_METHOD_NAME),
            )
        }
        Icon(
            modifier = Modifier
                .size(24.dp)
                .testTag(SelectProviderBottomSheetTestTags.PAYMENT_METHOD_EXPAND_BUTTON),
            painter = painterResource(id = CoreUiR.drawable.ic_chevron_24),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
        )
    }
}

@Composable
private fun ProviderItem(state: ProviderListItemUM, modifier: Modifier = Modifier) {
    when (state) {
        is ProviderListItemUM.Available.Content -> AvailableProviderItem(
            modifier = modifier,
            state = state,
        )
        is ProviderListItemUM.Available.WithError -> {
            UnavailableProviderItem(
                modifier = modifier.clickable(onClick = state.onClick),
                imageUrl = state.imageUrl,
                providerName = state.name,
                subtitle = state.subtitle,
                isSelected = state.isSelected,
            )
        }
        is ProviderListItemUM.Unavailable -> UnavailableProviderItem(
            modifier = modifier,
            imageUrl = state.imageUrl,
            providerName = state.name,
            subtitle = state.subtitle,
            isSelected = false,
        )
    }
}

@Composable
private fun AvailableProviderItem(state: ProviderListItemUM.Available.Content, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .selectedBorder(isSelected = state.isSelected)
            .clickable(onClick = state.onClick)
            .padding(all = 12.dp)
            .testTag(SelectProviderBottomSheetTestTags.AVAILABLE_PROVIDER_ITEM),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SubcomposeAsyncImage(
            modifier = Modifier
                .size(size = 40.dp)
                .clip(TangemTheme.shapes.roundedCorners8)
                .testTag(SelectProviderBottomSheetTestTags.AVAILABLE_PROVIDER_NAME),
            model = ImageRequest.Builder(context = LocalContext.current)
                .data(state.imageUrl)
                .crossfade(enable = true)
                .allowHardware(false)
                .build(),
            loading = { RectangleShimmer(radius = 8.dp) },
            contentDescription = null,
        )
        Text(
            modifier = Modifier
                .weight(1F)
                .testTag(SelectProviderBottomSheetTestTags.TOKEN_AMOUNT),
            text = state.name,
            style = TangemTheme.typography.subtitle2,
            color = if (state.isSelected) TangemTheme.colors3.text.primary else TangemTheme.colors3.text.secondary,
        )
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = state.rate,
                style = TangemTheme.typography.body2,
                color = TangemTheme.colors3.text.primary,
            )
            when {
                state.isBestRate -> {
                    Text(
                        text = stringResourceSafe(R.string.express_provider_best_rate),
                        style = TangemTheme.typography.caption1,
                        color = TangemTheme.colors3.text.staticDark.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(TangemTheme.colors3.bg.accent.blue)
                            .padding(vertical = 1.dp, horizontal = 6.dp)
                            .testTag(SelectProviderBottomSheetTestTags.BEST_RATE_LABEL),
                    )
                }
                state.diffRate != null -> {
                    Text(
                        text = state.diffRate.resolveReference(),
                        style = TangemTheme.typography.caption2,
                        color = TangemTheme.colors3.text.accent.red,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
        }
    }
}

private const val UNAVAILABLE_ALPHA = 0.4F

@Composable
private fun UnavailableProviderItem(
    imageUrl: String,
    providerName: String,
    subtitle: TextReference,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .selectedBorder(isSelected = isSelected)
            .padding(all = 12.dp)
            .testTag(SelectProviderBottomSheetTestTags.UNAVAILABLE_PROVIDER_ITEM),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SubcomposeAsyncImage(
            modifier = Modifier
                .size(size = 40.dp)
                .clip(TangemTheme.shapes.roundedCorners8)
                .alpha(UNAVAILABLE_ALPHA),
            model = ImageRequest.Builder(context = LocalContext.current)
                .data(imageUrl)
                .crossfade(enable = true)
                .allowHardware(false)
                .build(),
            loading = { RectangleShimmer(radius = 8.dp) },
            contentDescription = null,
        )
        Column(modifier = Modifier.weight(1F)) {
            Text(
                text = providerName,
                style = TangemTheme.typography.subtitle2,
                color = TangemTheme.colors3.text.secondary,
                modifier = Modifier.testTag(SelectProviderBottomSheetTestTags.UNAVAILABLE_PROVIDER_NAME),
            )
            Text(
                text = subtitle.resolveReference(),
                style = TangemTheme.typography.caption2,
                color = TangemTheme.colors3.text.secondary,
                modifier = Modifier.testTag(SelectProviderBottomSheetTestTags.UNAVAILABLE_PROVIDER_SUBTITLE),
            )
        }
    }
}

@Composable
private fun OnrampMoreProviders() {
    Icon(
        painter = rememberVectorPainter(
            ImageVector.vectorResource(CoreUiR.drawable.ic_lightning_16),
        ),
        contentDescription = null,
        tint = TangemTheme.colors3.icon.secondary,
        modifier = Modifier
            .padding(top = 16.dp)
            .testTag(SelectProviderBottomSheetTestTags.MORE_PROVIDERS_ICON),
    )
    Text(
        text = stringResourceSafe(R.string.express_more_providers_soon),
        style = TangemTheme.typography.caption2,
        color = TangemTheme.colors3.icon.secondary,
        modifier = Modifier
            .padding(top = 4.dp, bottom = 24.dp)
            .padding(horizontal = 56.dp)
            .testTag(SelectProviderBottomSheetTestTags.MORE_PROVIDERS_TEXT),
        textAlign = TextAlign.Center,
    )
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SelectProviderBottomSheetContent_Preview(
    @PreviewParameter(SelectProviderBottomSheetContentPreviewProvider::class)
    data: SelectPaymentAndProviderUM,
) {
    TangemThemePreview {
        SelectProviderBottomSheetContent(data)
    }
}

private class SelectProviderBottomSheetContentPreviewProvider :
    PreviewParameterProvider<SelectPaymentAndProviderUM> {
    override val values: Sequence<SelectPaymentAndProviderUM>
        get() = sequenceOf(
            SelectProviderPreviewData.state,
        )
}
// endregion