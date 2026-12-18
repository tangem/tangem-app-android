package com.tangem.features.send.feeselector.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.ui.amountScreen.utils.getFiatString
import com.tangem.core.res.R
import com.tangem.core.ui.components.TextShimmer
import com.tangem.core.ui.components.atoms.text.EllipsisText
import com.tangem.core.ui.components.audits.AuditLabel
import com.tangem.core.ui.components.audits.AuditLabelUM
import com.tangem.core.ui.components.tooltip.TangemTooltip
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.extensions.annotatedReference
import com.tangem.core.ui.extensions.conditionalCompose
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.format.bigdecimal.BigDecimalFormatConstants.EMPTY_BALANCE_SIGN
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fee
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_chevron_double_vertical_20
import com.tangem.core.ui.test.FeeSelectorBlockTestTags
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.features.send.api.subcomponents.feeSelector.entity.*
import com.tangem.features.send.api.subcomponents.feeSelector.params.FeeSelectorParams
import com.tangem.utils.extensions.isSingleItem
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal
import com.tangem.core.ui.R as CoreUiR

private const val READ_MORE_TAG = "READ_MORE"

@Composable
internal fun FeeSelectorBlockContent(
    state: FeeSelectorUM,
    onReadMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    appearance: FeeSelectorParams.BlockAppearance = FeeSelectorParams.BlockAppearance.Default,
) {
    if (state is FeeSelectorUM.Error && state.isHidden) {
        return
    }
    val isIconRow = appearance == FeeSelectorParams.BlockAppearance.IconRow
    if (appearance == FeeSelectorParams.BlockAppearance.Row || isIconRow) {
        FeeSelectorRowContent(
            state = state,
            isInHostCard = isIconRow,
            modifier = modifier,
        )
        return
    }
    val isPlain = appearance == FeeSelectorParams.BlockAppearance.Plain

    Row(
        modifier = modifier
            .conditionalCompose(!isPlain) { Modifier.background(TangemTheme.colors3.bg.secondary) }
            .padding(12.dp)
            .testTag(FeeSelectorBlockTestTags.SELECTOR_BLOCK),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isPlain) {
            Icon(
                modifier = Modifier
                    .size(24.dp)
                    .testTag(FeeSelectorBlockTestTags.ICON),
                painter = painterResource(CoreUiR.drawable.ic_fee_new_24),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.accent.blue,
            )
        }
        FeeSelectorDescription(state = state, onReadMoreClick = onReadMoreClick, isPlain = isPlain)
    }
}

@Composable
private fun FeeSelectorDescription(
    state: FeeSelectorUM,
    onReadMoreClick: () -> Unit,
    isPlain: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        FeeSelectorStaticPart(
            modifier = Modifier.weight(1f),
            onReadMoreClick = onReadMoreClick,
            isPlain = isPlain,
        )
        when (state) {
            is FeeSelectorUM.Content -> FeeContent(state)
            is FeeSelectorUM.Loading -> FeeLoading()
            is FeeSelectorUM.Error -> FeeError(state)
        }
    }
}

@Composable
private fun FeeSelectorStaticPart(onReadMoreClick: () -> Unit, isPlain: Boolean, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            modifier = Modifier
                .conditionalCompose(!isPlain) { Modifier.padding(start = 4.dp) }
                .weight(1f, fill = false)
                .testTag(FeeSelectorBlockTestTags.TITLE),
            text = stringResourceSafe(R.string.common_network_fee_title),
            style = if (isPlain) TangemTheme.typography3.body.medium else TangemTheme.typography.body1,
            color = TangemTheme.colors3.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val linkText = stringResourceSafe(R.string.common_read_more)
        val fullString = stringResourceSafe(R.string.common_fee_selector_footer, linkText)
        val linkTextPosition = fullString.length - linkText.length
        val defaultStyle = TangemTheme.colors3.text.inverse.primary
        val linkStyle = TangemTheme.colors3.text.accent.blue
        val annotatedString = remember(defaultStyle, linkStyle) {
            buildAnnotatedString {
                withStyle(SpanStyle(defaultStyle)) {
                    append(fullString.substring(0, linkTextPosition))
                }
                withLink(
                    link = LinkAnnotation.Clickable(
                        tag = READ_MORE_TAG,
                        linkInteractionListener = { onReadMoreClick() },
                    ),
                    block = {
                        withStyle(SpanStyle(linkStyle)) {
                            append(fullString.substring(linkTextPosition, fullString.length))
                        }
                    },
                )
            }
        }
        TangemTooltip(
            text = annotatedReference(annotatedString),
            modifier = Modifier
                .padding(start = 6.dp)
                .size(16.dp)
                .clip(CircleShape),
            content = { contentModifier ->
                Icon(
                    modifier = contentModifier
                        .size(16.dp)
                        .testTag(FeeSelectorBlockTestTags.TOOLTIP_ICON),
                    painter = painterResource(id = CoreUiR.drawable.ic_token_info_24),
                    contentDescription = null,
                    tint = TangemTheme.colors3.icon.secondary,
                )
            },
        )
    }
}

@Composable
private fun RowScope.FeeError(state: FeeSelectorUM.Error) {
    val warning = state.error.warningText()
    if (warning != null) {
        Text(
            // A warning sentence must wrap next to the title instead of squeezing it out of the row.
            modifier = Modifier.weight(1f),
            text = warning,
            color = TangemTheme.colors3.text.accent.red,
            style = TangemTheme.typography.body2,
            textAlign = TextAlign.End,
        )
    } else {
        Text(
            text = EMPTY_BALANCE_SIGN,
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography.body2,
        )
    }
}

@Composable
private fun GetFeeError.warningText(): String? = when (this) {
    is GetFeeError.GaslessError.NotEnoughFunds,
    is GetFeeError.GaslessError.TronAllowanceTooHigh,
    -> {
        stringResourceSafe(R.string.gasless_not_enough_funds_to_cover_token_fee)
    }
    is GetFeeError.GaslessError.TronActivationRateLimited -> if (isPerWallet) {
        stringResourceSafe(R.string.gasless_tron_activation_attempts_limit)
    } else {
        stringResourceSafe(R.string.gasless_tron_activation_try_again_later)
    }
    else -> null
}

@Composable
private fun FeeLoading() {
    TextShimmer(
        radius = 3.dp,
        style = TangemTheme.typography.body1,
        modifier = Modifier
            .width(width = 90.dp)
            .testTag(FeeSelectorBlockTestTags.FEE_LOADING),
    )
}

@Composable
private fun FeeContent(state: FeeSelectorUM.Content, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        AuditLabel(
            state = AuditLabelUM(
                text = stringReference(state.selectedFeeItem.fee.amount.currencySymbol),
                type = AuditLabelUM.Type.General,
            ),
        )

        EllipsisText(
            text = state.feeAmountText(),
            style = TangemTheme.typography.body1,
            color = TangemTheme.colors3.text.secondary,
            textAlign = TextAlign.End,
            modifier = Modifier
                .padding(start = 4.dp)
                .testTag(FeeSelectorBlockTestTags.FEE_AMOUNT),
        )

        if (state.isFeeSelectable) {
            Icon(
                modifier = Modifier
                    .size(width = 18.dp, height = 24.dp)
                    .testTag(FeeSelectorBlockTestTags.SELECT_FEE_ICON),
                painter = painterResource(id = CoreUiR.drawable.ic_select_18_24),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.secondary,
            )
        }
    }
}

internal val FeeSelectorRowShape = RoundedCornerShape(24.dp)

internal val FeeSelectorUM.Content.isFeeSelectable: Boolean
    get() = !feeItems.isSingleItem() ||
        feeExtraInfo.transactionFeeExtended != null ||
        feeExtraInfo.sponsoredFee.isAvailable

private fun FeeSelectorUM.Content.feeAmountText(): String {
    val fiatRate = feeFiatRateUM
    val fee = selectedFeeItem.fee.amount
    return if (feeExtraInfo.isFeeConvertibleToFiat && fiatRate != null) {
        getFiatString(
            value = fee.value,
            rate = fiatRate.rate,
            appCurrency = fiatRate.appCurrency,
            approximate = feeExtraInfo.isFeeApproximate,
        )
    } else {
        fee.value.format {
            crypto(symbol = fee.currencySymbol, decimals = fee.decimals).fee(canBeLower = feeExtraInfo.isFeeApproximate)
        }
    }
}

@Composable
private fun FeeSelectorRowContent(state: FeeSelectorUM, isInHostCard: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .conditionalCompose(!isInHostCard) {
                Modifier.background(color = TangemTheme.colors3.bg.secondary, shape = FeeSelectorRowShape)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(FeeSelectorBlockTestTags.SELECTOR_BLOCK),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isInHostCard) {
            Icon(
                modifier = Modifier
                    .size(24.dp)
                    .testTag(FeeSelectorBlockTestTags.ICON),
                painter = painterResource(CoreUiR.drawable.ic_fee_new_24),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.accent.blue,
            )
        }
        Text(
            text = stringResourceSafe(R.string.common_network_fee_title),
            style = TangemTheme.typography3.body.medium,
            color = TangemTheme.colors3.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .conditionalCompose(isInHostCard) { Modifier.padding(start = 4.dp) }
                .testTag(FeeSelectorBlockTestTags.TITLE),
        )
        when (state) {
            is FeeSelectorUM.Content -> FeeRowValue(state)
            is FeeSelectorUM.Loading -> FeeLoading()
            is FeeSelectorUM.Error -> FeeError(state)
        }
    }
}

@Composable
private fun FeeRowValue(state: FeeSelectorUM.Content) {
    TangemBadge(text = stringReference(state.selectedFeeItem.fee.amount.currencySymbol), size = TangemBadge.Size.X4)
    Text(
        text = state.feeAmountText(),
        style = TangemTheme.typography3.body.medium,
        color = TangemTheme.colors3.text.secondary,
        maxLines = 1,
        modifier = Modifier.testTag(FeeSelectorBlockTestTags.FEE_AMOUNT),
    )
    if (state.isFeeSelectable) {
        Icon(
            imageVector = Icons.ic_chevron_double_vertical_20,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
            modifier = Modifier.testTag(FeeSelectorBlockTestTags.SELECT_FEE_ICON),
        )
    }
}

@Preview(showBackground = true, device = Devices.PIXEL_7_PRO)
@Preview(showBackground = true, device = Devices.PIXEL_7_PRO, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeeSelectorBlockContent_Row_Preview(@PreviewParameter(FeeSelectorUMProvider::class) state: FeeSelectorUM) {
    TangemThemePreviewRedesign {
        FeeSelectorBlockContent(
            modifier = Modifier.fillMaxWidth(),
            state = state,
            onReadMoreClick = {},
            appearance = FeeSelectorParams.BlockAppearance.Row,
        )
    }
}

@Preview(showBackground = true, device = Devices.PIXEL_7_PRO)
@Preview(showBackground = true, device = Devices.PIXEL_7_PRO, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeeSelectorBlockContent_IconRow_Preview(
    @PreviewParameter(FeeSelectorUMProvider::class) state: FeeSelectorUM,
) {
    TangemThemePreviewRedesign {
        FeeSelectorBlockContent(
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.secondary),
            state = state,
            onReadMoreClick = {},
            appearance = FeeSelectorParams.BlockAppearance.IconRow,
        )
    }
}

@Preview(showBackground = true, device = Devices.PIXEL_7_PRO)
@Preview(showBackground = true, device = Devices.PIXEL_7_PRO, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeeSelectorBlockContent_Preview(@PreviewParameter(FeeSelectorUMProvider::class) state: FeeSelectorUM) {
    TangemThemePreview {
        FeeSelectorBlockContent(
            modifier = Modifier.fillMaxWidth(),
            state = state,
            onReadMoreClick = {},
        )
    }
}

@Preview(showBackground = true, device = Devices.PIXEL_7_PRO)
@Preview(showBackground = true, device = Devices.PIXEL_7_PRO, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeeSelectorBlockContent_Plain_Preview(
    @PreviewParameter(FeeSelectorUMProvider::class) state: FeeSelectorUM,
) {
    TangemThemePreviewRedesign {
        FeeSelectorBlockContent(
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary),
            state = state,
            onReadMoreClick = {},
            appearance = FeeSelectorParams.BlockAppearance.Plain,
        )
    }
}

private class FeeSelectorUMProvider : PreviewParameterProvider<FeeSelectorUM> {
    private val maxFeeItem
        get() = FeeItem.Market(
            fee = Fee.Common(amount = Amount(value = BigDecimal("100000000"), blockchain = Blockchain.Hedera)),
        )
    private val lowFeeItem
        get() = FeeItem.Market(
            Fee.Common(
                amount = Amount(
                    value = BigDecimal("0.0002876"),
                    blockchain = Blockchain.Ethereum,
                ),
            ),
        )

    val cryptoCurrencyStatus
        get() = CryptoCurrencyStatus(
            currency = CryptoCurrency.Coin(
                id = CryptoCurrency.ID.fromValue("coin⟨BITCOIN⟩bitcoin"),
                network = Network(
                    id = Network.ID(
                        value = "bitcoin",
                        derivationPath = Network.DerivationPath.None,
                    ),
                    name = "Bitcoin",
                    currencySymbol = "BTC",
                    derivationPath = Network.DerivationPath.None,
                    isTestnet = false,
                    standardType = Network.StandardType.Unspecified("bitcoin"),
                    hasFiatFeeRate = false,
                    canHandleTokens = false,
                    transactionExtrasType = Network.TransactionExtrasType.NONE,
                    nameResolvingType = Network.NameResolvingType.NONE,
                ),
                name = "Bitcoin",
                symbol = "BTC",
                decimals = 8,
                iconUrl = "https://s3.eu-central-1.amazonaws.com/tangem.api/coins/medium/bitcoin.png",
                isCustom = false,
            ),
            value = CryptoCurrencyStatus.Loading,
        )

    override val values: Sequence<FeeSelectorUM> = sequenceOf(
        FeeSelectorUM.Content(
            isPrimaryButtonEnabled = true,
            feeItems = persistentListOf(lowFeeItem),
            selectedFeeItem = lowFeeItem,
            feeExtraInfo = FeeExtraInfo(
                isFeeApproximate = false,
                isFeeConvertibleToFiat = true,
                isTronToken = false,
                feeCryptoCurrencyStatus = cryptoCurrencyStatus,
            ),
            feeNonce = FeeNonce.None,
            feeFiatRateUM = FeeFiatRateUM(
                rate = BigDecimal("2500"),
                appCurrency = AppCurrency.Default,
            ),
            fees = TransactionFee.Single(lowFeeItem.fee),
        ),
        FeeSelectorUM.Content(
            isPrimaryButtonEnabled = false,
            feeItems = persistentListOf(lowFeeItem, maxFeeItem),
            selectedFeeItem = maxFeeItem,
            feeExtraInfo = FeeExtraInfo(
                isFeeApproximate = false,
                isFeeConvertibleToFiat = true,
                isTronToken = false,
                feeCryptoCurrencyStatus = cryptoCurrencyStatus,
            ),
            feeNonce = FeeNonce.None,
            feeFiatRateUM = FeeFiatRateUM(
                rate = BigDecimal("2500000000000"),
                appCurrency = AppCurrency.Default,
            ),
            fees = TransactionFee.Single(maxFeeItem.fee),
        ),
        FeeSelectorUM.Error(GetFeeError.UnknownError),
        FeeSelectorUM.Loading,
    )
}