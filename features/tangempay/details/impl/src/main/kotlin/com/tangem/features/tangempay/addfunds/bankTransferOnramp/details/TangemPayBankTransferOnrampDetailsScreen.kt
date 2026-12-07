package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.ds2.tabnavigation.TangemTabNavigation
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_copy_24
import com.tangem.core.ui.res.generated.icons.ic_share_android_24
import com.tangem.core.ui.test.VirtualAccountRequisitesBottomSheetTestTags
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.DailyDepositLimitUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.ProcessingTimeUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.RequisiteUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.Status
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayOnrampFees
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayOnrampFeesUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayRowValueText
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.isEmpty
import com.tangem.features.tangempay.common.MoonpayEurDisclaimer
import com.tangem.features.tangempay.common.TangemPayReloadContent
import com.tangem.features.tangempay.details.impl.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

private val CardRadius = 24.dp
private val CardShape = RoundedCornerShape(CardRadius)
private val RequisitesSkeletonHeight = 210.dp
private val FeesSkeletonHeight = 88.dp
private const val STATUS_FADE_DURATION_MS = 300

@Composable
internal fun TangemPayBankTransferOnrampDetailsScreen(
    state: TangemPayBankTransferOnrampDetailsScreenUM,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TangemTheme.colors3.bg.primary),
    ) {
        TangemTopNavigation(
            title = resourceReference(R.string.tangempay_va_account_details),
            contentAlign = TangemTopNavigation.ContentAlign.Center,
            blurBackground = false,
            onClose = state.onCloseClick,
        )
        AnimatedContent(
            targetState = state.status,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                fadeIn(tween(STATUS_FADE_DURATION_MS)) togetherWith fadeOut(tween(STATUS_FADE_DURATION_MS))
            },
            contentKey = { status -> status::class },
            label = "BankDetailsStatus",
        ) { status ->
            when (status) {
                Status.Loading -> LoadingContent()
                is Status.Error -> ErrorContent(onRetryClick = status.onRetryClick)
                Status.Loaded -> LoadedContent(state = state)
            }
        }
        TangemFooter {
            TangemButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(VirtualAccountRequisitesBottomSheetTestTags.SHARE_BUTTON),
                size = TangemButton.Size.X12,
                text = resourceReference(R.string.common_share),
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_share_android_24),
                isEnabled = state.status == Status.Loaded,
                onClick = state.onShareClick,
            )
        }
    }
}

@Composable
private fun LoadedContent(state: TangemPayBankTransferOnrampDetailsScreenUM, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        if (state.tabs.isNotEmpty()) {
            TangemTabNavigation(tabs = state.tabs, modifier = Modifier.padding(vertical = 8.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            RequisitesCard(requisites = state.requisites)
            state.requisitesNotes.forEach { note -> SectionCaption(text = note) }
            if (!state.fees.isEmpty) {
                FeesSection(fees = state.fees, isSwiftWarningShown = state.isSwiftWarningShown)
            }
            if (state.minimumDeposit != null || state.dailyDepositLimit != null) {
                LimitationsBlock(
                    title = state.limitsTitle,
                    minimumDeposit = state.minimumDeposit,
                    dailyDepositLimit = state.dailyDepositLimit,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            state.processingTime?.let { processingTime ->
                SingleValueBlock(
                    caption = resourceReference(R.string.tangempay_bank_transfer_details_processing_time),
                    title = processingTime.rail,
                    value = processingTime.value,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            state.exchangeRate?.let { exchangeRate ->
                SingleValueBlock(
                    caption = resourceReference(R.string.tangempay_bank_transfer_details_conversions),
                    title = resourceReference(R.string.tangempay_bank_transfer_details_exchange_rate),
                    value = exchangeRate,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            if (state.isMoonpayDisclaimerShown) {
                MoonpayEurDisclaimer(
                    onLinkClick = state.onDisclaimerLinkClick,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun LoadingContent(modifier: Modifier = Modifier) {
    ProvideTangemShimmer {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            TangemShimmer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(RequisitesSkeletonHeight),
                radius = CardRadius,
            )
            TangemShimmer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FeesSkeletonHeight),
                radius = CardRadius,
            )
        }
    }
}

@Composable
private fun ErrorContent(onRetryClick: () -> Unit, modifier: Modifier = Modifier) {
    TangemPayReloadContent(
        message = resourceReference(R.string.tangempay_va_banking_details_error_title),
        onReloadClick = onRetryClick,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 64.dp),
    )
}

@Composable
private fun FeesSection(fees: TangemPayOnrampFeesUM, isSwiftWarningShown: Boolean) {
    SectionCaption(
        text = resourceReference(R.string.tangempay_bank_transfer_details_fee_header),
        modifier = Modifier.padding(top = 24.dp),
    )
    TangemPayOnrampFees(fees = fees)
    if (isSwiftWarningShown && fees !is TangemPayOnrampFeesUM.Error) {
        SectionCaption(text = resourceReference(R.string.tangempay_bank_transfer_swift_warning))
    }
}

@Composable
private fun RequisitesCard(requisites: ImmutableList<RequisiteUM>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(TangemTheme.colors3.bg.secondary),
    ) {
        requisites.forEachIndexed { index, row ->
            RequisiteRow(row = row, divider = index != requisites.lastIndex)
        }
    }
}

@Composable
private fun RequisiteRow(row: RequisiteUM, divider: Boolean) {
    TangemRow(
        divider = divider,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        titleSlot = {
            TangemRowText(text = row.title, role = TangemRowTextRole.Subtitle)
        },
        subtitleSlot = {
            TangemRowText(
                modifier = Modifier.testTag(VirtualAccountRequisitesBottomSheetTestTags.value(row.key)),
                text = stringReference(row.value),
                role = TangemRowTextRole.Title,
                maxLines = Int.MAX_VALUE,
            )
        },
        endSlot = {
            TangemButton(
                modifier = Modifier
                    .offset(x = 8.dp)
                    .testTag(VirtualAccountRequisitesBottomSheetTestTags.copyButton(row.key)),
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_copy_24),
                onClick = row.onCopyClick,
                size = TangemButton.Size.X9,
                variant = TangemButton.Variant.Ghost,
                contentDescription = row.title.resolveReference(),
            )
        },
    )
}

@Composable
private fun LimitationsBlock(
    title: TextReference,
    minimumDeposit: TextReference?,
    dailyDepositLimit: DailyDepositLimitUM?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionCaption(text = title)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(TangemTheme.colors3.bg.secondary),
        ) {
            minimumDeposit?.let { value -> MinimumDeposit(value = value, divider = dailyDepositLimit != null) }
            dailyDepositLimit?.let { limit -> DailyDepositLimit(limit = limit) }
        }
    }
}

@Composable
private fun SingleValueBlock(
    caption: TextReference,
    title: TextReference,
    value: TextReference,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionCaption(text = caption)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(TangemTheme.colors3.bg.secondary),
        ) {
            ValueRow(title = title, value = value, divider = false, contentLead = TangemRowContentLead.End)
        }
    }
}

@Composable
private fun MinimumDeposit(value: TextReference, divider: Boolean) {
    ValueRow(
        title = resourceReference(R.string.tangempay_bank_transfer_details_minimum_deposit),
        value = value,
        divider = divider,
        titleModifier = Modifier.testTag(VirtualAccountRequisitesBottomSheetTestTags.MINIMUM_DEPOSIT_TITLE),
        valueModifier = Modifier.testTag(VirtualAccountRequisitesBottomSheetTestTags.MINIMUM_DEPOSIT_VALUE),
    )
}

@Composable
private fun DailyDepositLimit(limit: DailyDepositLimitUM) {
    ValueRow(
        title = resourceReference(R.string.tangempay_bank_transfer_details_daily_deposits),
        value = limit.value,
        divider = limit.hint != null,
        titleModifier = Modifier.testTag(VirtualAccountRequisitesBottomSheetTestTags.DEPOSIT_LIMIT_TITLE),
    )
    limit.hint?.let { hint ->
        LimitHint(
            text = hint,
            modifier = Modifier.testTag(VirtualAccountRequisitesBottomSheetTestTags.DEPOSIT_LIMIT_SUBTITLE),
        )
    }
}

@Composable
private fun LimitHint(text: TextReference, modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        text = text.resolveReference(),
        style = TangemTheme.typography3.caption.medium,
        color = TangemTheme.colors3.text.secondary,
    )
}

@Composable
private fun ValueRow(
    title: TextReference,
    value: TextReference,
    divider: Boolean,
    titleModifier: Modifier = Modifier,
    valueModifier: Modifier = Modifier,
    contentLead: TangemRowContentLead = TangemRowContentLead.Equal,
) {
    TangemRow(
        divider = divider,
        contentLead = contentLead,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        titleSlot = {
            TangemRowText(
                modifier = titleModifier,
                text = title,
                role = TangemRowTextRole.Title,
                maxLines = Int.MAX_VALUE,
            )
        },
        valueSlot = { TangemPayRowValueText(text = value.resolveReference(), modifier = valueModifier) },
    )
}

@Composable
private fun SectionCaption(text: TextReference, modifier: Modifier = Modifier) {
    Text(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        text = text.resolveReference(),
        style = TangemTheme.typography3.caption.medium,
        color = TangemTheme.colors3.text.secondary,
    )
}

@Preview(showBackground = true, widthDp = 402, heightDp = 1435)
@Preview(showBackground = true, widthDp = 402, heightDp = 1435, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TangemPayBankTransferOnrampDetailsScreenPreview(
    @PreviewParameter(BankTransferOnrampDetailsPreviewProvider::class)
    state: TangemPayBankTransferOnrampDetailsScreenUM,
) {
    TangemThemePreviewRedesign {
        TangemPayBankTransferOnrampDetailsScreen(state = state)
    }
}

private class BankTransferOnrampDetailsPreviewProvider :
    CollectionPreviewParameterProvider<TangemPayBankTransferOnrampDetailsScreenUM>(
        collection = listOf(
            previewState(
                fees = TangemPayOnrampFeesUM.Content(
                    rows = persistentListOf(
                        previewFee(type = "FEDWIRE_ONRAMP", title = "FedWire"),
                        previewFee(type = "ACH_ONRAMP", title = "ACH"),
                    ),
                ),
                dailyDepositLimit = DailyDepositLimitUM(
                    value = stringReference("$10,000"),
                    hint = stringReference("If you want to deposit more than $10,000 – contact support"),
                ),
            ),
            previewState(fees = TangemPayOnrampFeesUM.Loading),
            previewState(fees = TangemPayOnrampFeesUM.Error(onRetryClick = {})),
            previewState(
                fees = TangemPayOnrampFeesUM.Content(rows = persistentListOf(previewFee(type = "ACH", title = "ACH"))),
                minimumDeposit = stringReference("$2"),
                tabs = previewTabs(selectedId = "USD"),
            ),
            previewSpeiState(),
            previewSepaState(),
            previewState(fees = TangemPayOnrampFeesUM.Loading, status = Status.Loading),
            previewState(fees = TangemPayOnrampFeesUM.Loading, status = Status.Error(onRetryClick = {})),
        ),
    )

private fun previewState(
    fees: TangemPayOnrampFeesUM,
    minimumDeposit: TextReference? = null,
    dailyDepositLimit: DailyDepositLimitUM? = null,
    tabs: ImmutableList<TangemTabItemUM> = persistentListOf(),
    status: Status = Status.Loaded,
) = TangemPayBankTransferOnrampDetailsScreenUM(
    status = status,
    requisites = persistentListOf(
        previewRequisite(key = "Account number", value = "0000000000000"),
        previewRequisite(key = "Routing number", value = "000000000"),
        previewRequisite(key = "Beneficiary name", value = "RAIN PAYMENTS INC"),
        previewRequisite(key = "Beneficiary address", value = "123 Finance St, New York, NY 10001, US"),
        previewRequisite(key = "Bank name", value = "SSB Bank"),
        previewRequisite(key = "Bank address", value = "8700 Perry Highway, Pittsburgh, PA 15237, US"),
    ),
    requisitesNotes = persistentListOf(),
    fees = fees,
    isSwiftWarningShown = true,
    limitsTitle = resourceReference(R.string.tangempay_bank_transfer_details_limitations),
    minimumDeposit = minimumDeposit,
    dailyDepositLimit = dailyDepositLimit,
    processingTime = null,
    exchangeRate = null,
    isMoonpayDisclaimerShown = false,
    onDisclaimerLinkClick = {},
    tabs = tabs,
    onShareClick = {},
    onCloseClick = {},
)

private fun previewSepaState() = TangemPayBankTransferOnrampDetailsScreenUM(
    status = Status.Loaded,
    tabs = persistentListOf(),
    requisites = persistentListOf(
        previewRequisite(key = "Beneficiary name", value = "Ivan Ivanov"),
        previewRequisite(key = "IBAN", value = "DE89 3704 0044 0532 0130 00", copyValue = "DE89370400440532013000"),
        previewRequisite(key = "BIC/SWIFT code", value = "COBADEFFXXX"),
        previewRequisite(key = "Bank name", value = "Commerzbank"),
        previewRequisite(key = "Bank address", value = "Kaiserplatz, 60311 Frankfurt am Main, DE"),
    ),
    requisitesNotes = persistentListOf(
        resourceReference(R.string.tangempay_bank_transfer_details_first_party_notice),
    ),
    fees = TangemPayOnrampFeesUM.Content(
        rows = persistentListOf(
            previewFee(type = "BANKING_FEE", title = "Banking fee", value = "€1"),
            previewFee(type = "TRANSACTION_FEE", title = "Transaction fee", value = "0%"),
        ),
    ),
    isSwiftWarningShown = false,
    limitsTitle = resourceReference(R.string.tangempay_bank_transfer_details_limits),
    minimumDeposit = stringReference("€2"),
    dailyDepositLimit = null,
    processingTime = ProcessingTimeUM(
        rail = stringReference("SEPA"),
        value = resourceReference(R.string.tangempay_bank_transfer_details_processing_time_sepa),
    ),
    exchangeRate = stringReference("1 EURC = 1 EUR"),
    isMoonpayDisclaimerShown = true,
    onDisclaimerLinkClick = {},
    onShareClick = {},
    onCloseClick = {},
)

private fun previewSpeiState() = TangemPayBankTransferOnrampDetailsScreenUM(
    status = Status.Loaded,
    tabs = previewTabs(selectedId = "MXN"),
    requisites = persistentListOf(previewRequisite(key = "CLABE", value = "646180157000000004")),
    requisitesNotes = persistentListOf(),
    fees = TangemPayOnrampFeesUM.Content(
        rows = persistentListOf(
            TangemPayOnrampFeesUM.FeeRow(type = "SPEI", title = stringReference("SPEI"), value = "MX$10 + 1%"),
            TangemPayOnrampFeesUM.FeeRow(
                type = "EXCHANGE_RATE",
                title = stringReference("Exchange rate"),
                value = "1 USD ≈ 18.54 MXN",
            ),
        ),
        notes = persistentListOf(
            stringReference("Received MXN will be converted to USD"),
            stringReference("Indicative rate. A deposit is credited at the rate on the day it arrives"),
        ),
    ),
    isSwiftWarningShown = false,
    limitsTitle = resourceReference(R.string.tangempay_bank_transfer_details_limitations),
    minimumDeposit = stringReference("MX$38"),
    dailyDepositLimit = null,
    processingTime = null,
    exchangeRate = null,
    isMoonpayDisclaimerShown = false,
    onDisclaimerLinkClick = {},
    onShareClick = {},
    onCloseClick = {},
)

private fun previewTabs(selectedId: String) = persistentListOf<TangemTabItemUM>(
    TangemTabItemUM.Content(id = "USD", label = stringReference("USD"), isSelected = selectedId == "USD", onClick = {}),
    TangemTabItemUM.Content(id = "MXN", label = stringReference("MXN"), isSelected = selectedId == "MXN", onClick = {}),
)

private fun previewFee(type: String, title: String, value: String = "$0") = TangemPayOnrampFeesUM.FeeRow(
    type = type,
    title = stringReference(title),
    value = value,
)

private fun previewRequisite(key: String, value: String, copyValue: String = value) = RequisiteUM(
    key = key,
    title = stringReference(key),
    value = value,
    copyValue = copyValue,
    onCopyClick = {},
)