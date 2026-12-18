package com.tangem.core.ui.components.transactions

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.account.AccountIconSize
import com.tangem.core.ui.components.account.PaymentAccountIcon
import com.tangem.core.ui.components.atoms.text.EllipsisText
import com.tangem.core.ui.components.atoms.text.TextEllipsis
import com.tangem.core.ui.components.currency.icon.CurrencyIcon
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.icons.identicon.IdentIcon
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.ContentSubtitle
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.components.transactions.state.asImageVector
import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.core.ui.ds.image.TangemDeviceIcon
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_20
import com.tangem.core.ui.res.generated.icons.ic_arrow_swap_horizontal_20
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.core.ui.res.generated.icons.ic_card_20
import com.tangem.core.ui.res.generated.icons.ic_cross_20
import com.tangem.core.ui.test.TransactionHistoryItemTestTags
import com.tangem.core.ui.R as CoreUiR

@Composable
fun TransactionItem(state: TransactionItemUM, isBalanceHidden: Boolean, modifier: Modifier = Modifier) {
    when (state) {
        is TransactionItemUM.Content -> ContentItem(
            state = state,
            isBalanceHidden = isBalanceHidden,
            modifier = modifier,
        )
        is TransactionItemUM.Pill -> TransactionStatusPill(
            state = state,
            isBalanceHidden = isBalanceHidden,
            modifier = modifier,
        )
    }
}

@Composable
private fun ContentItem(state: TransactionItemUM.Content, isBalanceHidden: Boolean, modifier: Modifier = Modifier) {
    Box(modifier = modifier.testTag(TransactionHistoryItemTestTags.ITEM)) {
        TangemTransactionRow(
            icon = state.icon.asImageVector(),
            title = state.title,
            status = state.status.toRowStatus(),
            modifier = Modifier.testTag(TransactionHistoryItemTestTags.STATUS_PREFIX + state.status.testTagSuffix),
            subtitle = state.subtitle
                .takeIf { it.isShown }
                ?.let { subtitle -> { SubtitleText(subtitle = subtitle, status = state.status) } },
            amount = state.amount?.let { amount ->
                stringReference(if (state.status is Status.Failed) amount.stripLeadingSign() else amount)
            },
            caption = stringReference(state.currencySymbol),
            statusMessage = state.warning,
            isBalanceHidden = isBalanceHidden,
            onClick = state.onClick,
        )
    }
}

/** An empty plain subtitle drops the second line, so the title is not pushed off-centre by a blank caption. */
internal val ContentSubtitle.isShown: Boolean
    get() = this != ContentSubtitle.Plain(TextReference.EMPTY)

private fun Status.toRowStatus(): TangemTransactionRow.Status = when (this) {
    is Status.Confirmed -> TangemTransactionRow.Status.Finished
    is Status.Unconfirmed -> TangemTransactionRow.Status.Progress
    is Status.Failed -> TangemTransactionRow.Status.Failed
    is Status.PendingSignature -> TangemTransactionRow.Status.Pending
}

private val Status.testTagSuffix: String
    get() = when (this) {
        is Status.Confirmed -> "CONFIRMED"
        is Status.PendingSignature -> "PENDING_SIGNATURE"
        is Status.Unconfirmed -> "UNCONFIRMED"
        is Status.Failed -> "FAILED"
    }

// region Subtitle

@Composable
private fun SubtitleText(subtitle: ContentSubtitle, status: Status, modifier: Modifier = Modifier) {
    val textStyle = TangemTheme.typography3.caption.medium
    val secondary = TangemTheme.colors3.text.secondary
    when (subtitle) {
        is ContentSubtitle.Plain -> Text(
            text = subtitle.text.resolveReference(),
            color = secondary,
            style = textStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
        is ContentSubtitle.PlainAddress -> PlainAddressText(subtitle = subtitle, modifier = modifier)
        is ContentSubtitle.ExternalAddress -> InlineAddressSubtitle(
            template = stringResourceSafe(subtitle.direction.templateResId(), subtitle.rawAddress),
            address = subtitle.rawAddress,
            color = secondary,
            textStyle = TangemTheme.typography3.caption.medium,
            modifier = modifier,
        ) {
            IdentIcon(
                address = subtitle.rawAddress,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
            )
        }
        is ContentSubtitle.OwnAccount -> OwnAccountSubtitle(subtitle = subtitle, status = status, modifier = modifier)
        is ContentSubtitle.OwnPaymentAccount -> InlineImageSubtitle(
            template = stringResourceSafe(
                subtitle.direction.templateResId(),
                subtitle.accountName.resolveReference(),
            ),
            color = secondary,
            textStyle = TangemTheme.typography3.caption.medium,
            modifier = modifier,
        ) {
            PaymentAccountIcon(size = AccountIconSize.ExtraSmall)
        }
        is ContentSubtitle.OwnWallet -> OwnWalletSubtitle(subtitle = subtitle, modifier = modifier)
        is ContentSubtitle.Contact -> ContactSubtitle(subtitle = subtitle, status = status, modifier = modifier)
        is ContentSubtitle.Asset -> AssetSubtitle(subtitle = subtitle, status = status, modifier = modifier)
        is ContentSubtitle.FeeFor -> FeeForSubtitle(subtitle = subtitle, modifier = modifier)
        is ContentSubtitle.Provider -> ProviderSubtitle(subtitle = subtitle, modifier = modifier)
    }
}

/**
 * Express counterparty subtitle: "to:/from: {tokenIcon} {SYMBOL}" and, when the leg named a counterparty, its tail —
 * "in {owner}" for one of the user's own portfolios, "for {recipient}" / "from {sender}" for a foreign one, which the
 * leg paid out to rather than settled in. The whole phrasing (direction prefix, connector and word order) lives in
 * string resources: an own portfolio nests its owner tail (`token_details_toolbar_title_token_in_account` /
 * `…_in_wallet`) into the direction template, a foreign counterparty takes a template carrying both the direction and
 * the connector ([foreignTemplateResId]). Both icons are inline placeholders in a single ellipsizable [Text]; account
 * / payment / contact put the icon before the name, wallet the name before the device icon — as the resources already
 * encode. A raw address follows that text as its own middle-shortened [EllipsisText], which an end-cut line would
 * leave unreadable.
 */
@Composable
private fun AssetSubtitle(subtitle: ContentSubtitle.Asset, status: Status, modifier: Modifier = Modifier) {
    val secondary = TangemTheme.colors3.text.secondary

    val owner = subtitle.owner
    val ownerName = owner.resolveName()
    val template = subtitle.resolveTemplate(ownerName)
    val textStyle = TangemTheme.typography3.caption.medium

    // Icons in the order their %image% markers appear in the composed template: token first, then the owner (if any).
    val icons = buildList<@Composable () -> Unit> {
        add {
            subtitle.icon?.let { iconState ->
                CurrencyIcon(
                    state = iconState,
                    shouldDisplayNetwork = false,
                    withFixedSize = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (owner != null) add { AssetOwnerIcon(owner = owner, isFailed = status is Status.Failed) }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        InlineImagesText(
            template = template,
            icons = icons,
            color = secondary,
            textStyle = textStyle,
        )
        (owner as? ContentSubtitle.AssetOwner.Address)?.let { address ->
            // The cap belongs on a wrapper — see InlineAddressSubtitle, where the same layout is spelled out.
            Box(
                modifier = Modifier
                    .weight(weight = 1f, fill = false)
                    .widthIn(max = HISTORY_ROW_ADDRESS_MAX_WIDTH),
            ) {
                EllipsisText(
                    text = address.rawAddress,
                    color = secondary,
                    style = textStyle,
                    ellipsis = TextEllipsis.Middle,
                )
            }
        }
    }
}

/** The counterparty name an [ContentSubtitle.Asset] tail reads as; `null` when it is drawn as an address instead. */
@Composable
private fun ContentSubtitle.AssetOwner?.resolveName(): String? = when (this) {
    is ContentSubtitle.AssetOwner.Account -> name.resolveReference()
    is ContentSubtitle.AssetOwner.PaymentAccount -> name.resolveReference()
    is ContentSubtitle.AssetOwner.Wallet -> name
    is ContentSubtitle.AssetOwner.Contact -> name
    is ContentSubtitle.AssetOwner.Address, null -> null
}

/**
 * The composed, pre-formatted template of an [ContentSubtitle.Asset] subtitle — see [AssetSubtitle] for how the two
 * resource shapes differ. The foreign templates carry no `%image%` markers of their own, so each argument arrives as
 * "marker + value" and the resource keeps owning the wording and the order of the two.
 */
@Composable
private fun ContentSubtitle.Asset.resolveTemplate(ownerName: String?): String = when (owner) {
    null -> stringResourceSafe(direction.templateResId(), symbol)
    is ContentSubtitle.AssetOwner.Wallet -> stringResourceSafe(
        direction.templateResId(),
        stringResourceSafe(R.string.token_details_toolbar_title_token_in_wallet, symbol, owner.name),
    )
    is ContentSubtitle.AssetOwner.Account, is ContentSubtitle.AssetOwner.PaymentAccount -> stringResourceSafe(
        direction.templateResId(),
        stringResourceSafe(R.string.token_details_toolbar_title_token_in_account, symbol, ownerName.orEmpty()),
    )
    is ContentSubtitle.AssetOwner.Contact -> stringResourceSafe(
        direction.foreignTemplateResId(),
        "$INLINE_IMAGE_PLACEHOLDER $symbol",
        "$INLINE_IMAGE_PLACEHOLDER ${owner.name}",
    )
    // The address itself is drawn after the text, so its argument is the identicon marker alone.
    is ContentSubtitle.AssetOwner.Address -> stringResourceSafe(
        direction.foreignTemplateResId(),
        "$INLINE_IMAGE_PLACEHOLDER $symbol",
        INLINE_IMAGE_PLACEHOLDER,
    )
}

@Composable
private fun FeeForSubtitle(subtitle: ContentSubtitle.FeeFor, modifier: Modifier = Modifier) {
    val secondary = TangemTheme.colors3.text.secondary
    val template = stringResourceSafe(R.string.transaction_history_fee_sending_asset, subtitle.symbol)
    val icon = subtitle.icon

    InlineImagesText(
        // An asset with no avatar drops the marker with it: a kept marker still lays out its placeholder, leaving a
        // blank gap before the ticker.
        template = if (icon == null) template.withoutInlineImage() else template,
        icons = if (icon == null) {
            emptyList()
        } else {
            listOf {
                CurrencyIcon(
                    state = icon,
                    shouldDisplayNetwork = false,
                    withFixedSize = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
        color = secondary,
        textStyle = TangemTheme.typography3.caption.medium,
        modifier = modifier,
    )
}

/** Drops the inline-image marker together with the space the template puts next to it. */
private fun String.withoutInlineImage(): String = replace("$INLINE_IMAGE_PLACEHOLDER ", "")
    .replace(" $INLINE_IMAGE_PLACEHOLDER", "")
    .replace(INLINE_IMAGE_PLACEHOLDER, "")

@Composable
private fun ProviderSubtitle(subtitle: ContentSubtitle.Provider, modifier: Modifier = Modifier) {
    InlineImageSubtitle(
        template = stringResourceSafe(subtitle.direction.templateResId(), subtitle.name.resolveReference()),
        color = TangemTheme.colors3.text.secondary,
        textStyle = TangemTheme.typography3.caption.medium,
        modifier = modifier,
    ) {
        // Full-color provider avatar (its own colors) — clipped to a circle, no tint, unlike OwnAccount.
        Image(
            painter = painterResource(subtitle.iconResId),
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape),
        )
    }
}

@Composable
private fun AssetOwnerIcon(owner: ContentSubtitle.AssetOwner?, isFailed: Boolean) {
    when (owner) {
        is ContentSubtitle.AssetOwner.Account -> PortfolioAvatar(
            avatar = owner.avatar,
            shape = ACCOUNT_AVATAR_SHAPE,
            isFailed = isFailed,
        )
        is ContentSubtitle.AssetOwner.PaymentAccount -> PaymentAccountIcon(size = AccountIconSize.ExtraSmall)
        is ContentSubtitle.AssetOwner.Wallet -> TangemDeviceIcon(
            state = owner.deviceIconUM,
            modifier = Modifier.fillMaxSize(),
        )
        is ContentSubtitle.AssetOwner.Contact -> PortfolioAvatar(
            avatar = owner.avatar,
            shape = CircleShape,
            isFailed = isFailed,
        )
        is ContentSubtitle.AssetOwner.Address -> IdentIcon(
            address = owner.rawAddress,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape),
        )
        null -> Unit
    }
}

@Composable
private fun PlainAddressText(subtitle: ContentSubtitle.PlainAddress, modifier: Modifier = Modifier) {
    val full = subtitle.text.resolveReference()
    val secondary = TangemTheme.colors3.text.secondary
    val textStyle = TangemTheme.typography3.caption.medium
    val addressStart = full.lastIndexOf(subtitle.address)
    if (addressStart < 0) {
        Text(
            text = full,
            color = secondary,
            style = textStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
        return
    }
    // Split rather than span-styled, so the address alone shrinks to the width the surrounding literals leave it.
    val prefix = full.take(addressStart).trim()
    val suffix = full.drop(addressStart + subtitle.address.length).trim()
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (prefix.isNotEmpty()) {
            Text(text = prefix, color = secondary, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            modifier = Modifier
                .weight(weight = 1f, fill = false)
                .widthIn(max = HISTORY_ROW_ADDRESS_MAX_WIDTH),
        ) {
            EllipsisText(
                text = subtitle.address,
                color = secondary,
                style = textStyle,
                ellipsis = TextEllipsis.Middle,
            )
        }
        if (suffix.isNotEmpty()) {
            Text(text = suffix, color = secondary, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Own-account counterparty subtitle: "to/from: {avatar} {account name}", with the avatar drawn as a 16dp rounded
 * square — the shape accounts carry everywhere else in the app, unlike the circle of a contact.
 */
@Composable
private fun OwnAccountSubtitle(subtitle: ContentSubtitle.OwnAccount, status: Status, modifier: Modifier = Modifier) {
    val isFailed = status is Status.Failed
    InlineImageSubtitle(
        template = stringResourceSafe(subtitle.direction.templateResId(), subtitle.accountName.resolveReference()),
        color = TangemTheme.colors3.text.secondary,
        textStyle = TangemTheme.typography3.caption.medium,
        modifier = modifier,
    ) {
        PortfolioAvatar(avatar = subtitle.avatar, shape = ACCOUNT_AVATAR_SHAPE, isFailed = isFailed)
    }
}

/**
 * Address-book counterparty subtitle: "to: {avatar} {contact name}", with the avatar drawn as a 16dp circle — the shape
 * contacts carry everywhere else in the app, unlike the rounded square of an own account.
 */
@Composable
private fun ContactSubtitle(subtitle: ContentSubtitle.Contact, status: Status, modifier: Modifier = Modifier) {
    val isFailed = status is Status.Failed
    InlineImageSubtitle(
        template = stringResourceSafe(subtitle.direction.templateResId(), subtitle.contactName),
        color = TangemTheme.colors3.text.secondary,
        textStyle = TangemTheme.typography3.caption.medium,
        modifier = modifier,
    ) {
        PortfolioAvatar(avatar = subtitle.avatar, shape = CircleShape, isFailed = isFailed)
    }
}

/**
 * The inline portfolio avatar every counterparty subtitle that names an account or a contact draws: the monogram of a
 * `Letter` icon, the picked drawable otherwise, over the icon's own color. Only [shape] tells the two callers apart —
 * a circle for a contact, [ACCOUNT_AVATAR_SHAPE] for an account — and a failed row greys the fill out. Neither
 * applies to a full-color [Image][ContentSubtitle.PortfolioAvatar.Image], which is drawn as is in any row.
 *
 * A [Monogram][ContentSubtitle.PortfolioAvatar.Monogram] resolves its letter here rather than in the converter: an
 * account name may be a string resource, so its first character depends on the composition's locale.
 */
@Composable
private fun PortfolioAvatar(avatar: ContentSubtitle.PortfolioAvatar, shape: Shape, isFailed: Boolean) {
    when (avatar) {
        is ContentSubtitle.PortfolioAvatar.Monogram -> FilledAvatar(
            color = avatar.color,
            shape = shape,
            isFailed = isFailed,
        ) {
            Text(
                text = avatar.name.resolveReference().take(n = 1).uppercase(),
                color = TangemTheme.colors3.text.staticDark.primary,
                style = TangemTheme.typography2.captionMedium11,
            )
        }
        is ContentSubtitle.PortfolioAvatar.Resource -> FilledAvatar(
            color = avatar.color,
            shape = shape,
            isFailed = isFailed,
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(id = avatar.resId),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.staticDark.primary,
                modifier = Modifier.size(10.dp),
            )
        }
        is ContentSubtitle.PortfolioAvatar.Image -> Image(
            painter = painterResource(avatar.resId),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun FilledAvatar(color: Color, shape: Shape, isFailed: Boolean, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(if (isFailed) TangemTheme.colors3.bg.disabled else color),
    ) {
        content()
    }
}

/**
 * Own-wallet counterparty subtitle: "to:/from: {wallet name}" followed by the wallet's device icon. Unlike the
 * address/account/asset rows (icon before the value via [InlineImageSubtitle]), the wallet renders name-first with a
 * trailing icon, so a plain [Row] is used — the name ellipsizes within the available width while the icon stays visible
 * (an inline trailing icon would be truncated by the ellipsis instead).
 */
@Composable
private fun OwnWalletSubtitle(subtitle: ContentSubtitle.OwnWallet, modifier: Modifier = Modifier) {
    val text = stringResourceSafe(subtitle.direction.plainTemplateResId(), subtitle.walletName)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = text,
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.caption.medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(weight = 1f, fill = false),
        )
        TangemDeviceIcon(
            state = subtitle.deviceIconUM,
            modifier = Modifier.size(16.dp),
        )
    }
}

internal fun ContentSubtitle.Direction.templateResId(): Int = when (this) {
    ContentSubtitle.Direction.TO -> R.string.transaction_history_to_inline_address
    ContentSubtitle.Direction.FROM -> R.string.transaction_history_from_inline_address
}

/**
 * Direction template of an asset subtitle whose counterparty is foreign — a recipient the leg paid out to, not a
 * portfolio it settled in: "to: {asset} for {recipient}" outgoing, "from: {asset} from {sender}" incoming.
 */
private fun ContentSubtitle.Direction.foreignTemplateResId(): Int = when (this) {
    ContentSubtitle.Direction.TO -> R.string.transaction_history_transaction_to_for_address
    ContentSubtitle.Direction.FROM -> R.string.transaction_history_transaction_from_from_address
}

private fun ContentSubtitle.Direction.plainTemplateResId(): Int = when (this) {
    ContentSubtitle.Direction.TO -> R.string.transaction_history_transaction_to_address
    ContentSubtitle.Direction.FROM -> R.string.transaction_history_transaction_from_address
}

// endregion

// region Amount

private fun String.stripLeadingSign(): String = when {
    startsWith('+') || startsWith('-') || startsWith('−') -> drop(1).trim()
    else -> this
}

// endregion

// region Preview

@Suppress("LongParameterList")
private fun previewContent(
    txHash: String,
    icon: TxIcon,
    status: Status,
    title: String,
    subtitle: String,
    amount: String,
    currencySymbol: String = "USDT",
): TransactionItemUM.Content = TransactionItemUM.Content(
    txHash = txHash,
    amount = amount,
    currencySymbol = currencySymbol,
    status = status,
    onClick = {},
    icon = icon,
    title = stringReference(title),
    subtitle = ContentSubtitle.Plain(stringReference(subtitle)),
)

@Composable
private fun PreviewColumn(items: List<TransactionItemUM>) {
    Column(
        modifier = Modifier
            .background(TangemTheme.colors3.bg.primary)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { TransactionItem(state = it, isBalanceHidden = false) }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_Receive() {
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                previewContent(
                    txHash = "rcv-c",
                    icon = TxIcon.Vector(Icons.ic_arrow_down_20),
                    status = Status.Confirmed,
                    title = "Received",
                    subtitle = "from: 33BdfS...ga2B",
                    amount = "+350.00",
                ),
                previewContent(
                    txHash = "rcv-u",
                    icon = TxIcon.Vector(Icons.ic_arrow_down_20),
                    status = Status.Unconfirmed,
                    title = "Receiving",
                    subtitle = "from: 33BdfS...ga2B",
                    amount = "+350.00",
                ),
                previewContent(
                    txHash = "rcv-f",
                    icon = TxIcon.Vector(Icons.ic_cross_20),
                    status = Status.Failed,
                    title = "Receiving failed",
                    subtitle = "from: 33BdfS...ga2B",
                    amount = "350.00",
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_Send() {
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                previewContent(
                    txHash = "snd-c",
                    icon = TxIcon.Vector(Icons.ic_arrow_up_20),
                    status = Status.Confirmed,
                    title = "Sent",
                    subtitle = "to: 33BdfS...ga2B",
                    amount = "-350.31",
                ),
                previewContent(
                    txHash = "snd-u",
                    icon = TxIcon.Vector(Icons.ic_arrow_up_20),
                    status = Status.Unconfirmed,
                    title = "Sending",
                    subtitle = "to: 33BdfS...ga2B",
                    amount = "+350.31",
                ),
                previewContent(
                    txHash = "snd-f",
                    icon = TxIcon.Vector(Icons.ic_cross_20),
                    status = Status.Failed,
                    title = "Sending failed",
                    subtitle = "to: 33BdfS...ga2B",
                    amount = "350.31",
                ),
            ),
        )
    }
}

@Suppress("MagicNumber")
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_Send_Contact() {
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                TransactionItemUM.Content(
                    txHash = "snd-contact",
                    amount = "-350.31",
                    currencySymbol = "USDT",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_up_20),
                    title = stringReference("Sent"),
                    subtitle = ContentSubtitle.Contact(
                        direction = ContentSubtitle.Direction.TO,
                        contactName = "Binance",
                        avatar = ContentSubtitle.PortfolioAvatar.Monogram(
                            name = stringReference("Binance"),
                            color = Color(0xFF007FFF),
                        ),
                    ),
                ),
                TransactionItemUM.Content(
                    txHash = "snd-contact-icon",
                    amount = "-350.31",
                    currencySymbol = "USDT",
                    status = Status.Failed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_cross_20),
                    title = stringReference("Sending failed"),
                    subtitle = ContentSubtitle.Contact(
                        direction = ContentSubtitle.Direction.TO,
                        contactName = "Mom",
                        avatar = ContentSubtitle.PortfolioAvatar.Resource(
                            resId = CoreUiR.drawable.ic_user_24,
                            color = Color(0xFF32CB77),
                        ),
                    ),
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_MoneyAccount() {
    val eurAccountName = stringReference("EUR account")
    val eurAccountAvatar = ContentSubtitle.PortfolioAvatar.Image(resId = CoreUiR.drawable.img_flag_eu_40)
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                TransactionItemUM.Content(
                    txHash = "money-swap",
                    amount = "-0.05",
                    currencySymbol = "ETH",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    title = stringReference("Swapped"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.TO,
                        symbol = "EURC",
                        icon = CurrencyIconState.CoinIcon(
                            url = null,
                            fallbackResId = CoreUiR.drawable.ic_custom_token_44,
                            isGrayscale = false,
                            shouldShowCustomBadge = false,
                        ),
                        owner = ContentSubtitle.AssetOwner.Account(name = eurAccountName, avatar = eurAccountAvatar),
                    ),
                ),
                TransactionItemUM.Content(
                    txHash = "money-transfer-failed",
                    amount = "-350.31",
                    currencySymbol = "EURC",
                    status = Status.Failed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_cross_20),
                    title = stringReference("Transfer failed"),
                    subtitle = ContentSubtitle.OwnAccount(
                        direction = ContentSubtitle.Direction.TO,
                        accountName = eurAccountName,
                        avatar = eurAccountAvatar,
                    ),
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_PendingSignature() {
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                previewContent(
                    txHash = "snd-pending",
                    icon = TxIcon.Vector(Icons.ic_arrow_up_20),
                    status = Status.PendingSignature,
                    title = "Send",
                    subtitle = "to: 33BdfS...ga2B",
                    amount = "-0.3212",
                    currencySymbol = "ETH",
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_YieldWithdraw() {
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                TransactionItemUM.Content(
                    txHash = "wd-u",
                    amount = "+350.31",
                    currencySymbol = "USDT",
                    status = Status.Unconfirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_down_20),
                    title = stringReference("Withdrawing"),
                    subtitle = ContentSubtitle.Provider(
                        direction = ContentSubtitle.Direction.FROM,
                        name = stringReference("Aave"),
                        iconResId = CoreUiR.drawable.img_aave_22,
                    ),
                ),
                TransactionItemUM.Content(
                    txHash = "wd-c",
                    amount = "+350.31",
                    currencySymbol = "USDT",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_down_20),
                    title = stringReference("Withdrawn"),
                    subtitle = ContentSubtitle.Provider(
                        direction = ContentSubtitle.Direction.FROM,
                        name = stringReference("Aave"),
                        iconResId = CoreUiR.drawable.img_aave_22,
                    ),
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_Swap() {
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                previewContent(
                    txHash = "swp-c",
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    status = Status.Confirmed,
                    title = "Swapped",
                    subtitle = "to: POL",
                    amount = "+350.00",
                ),
                previewContent(
                    txHash = "swp-u",
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    status = Status.Unconfirmed,
                    title = "Swapping",
                    subtitle = "to: POL",
                    amount = "+350.00",
                ),
                previewContent(
                    txHash = "swp-f",
                    icon = TxIcon.Vector(Icons.ic_cross_20),
                    status = Status.Failed,
                    title = "Swapping failed",
                    subtitle = "to: POL",
                    amount = "350.00",
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_Express() {
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                TransactionItemUM.Content(
                    txHash = "exp-swap-u",
                    amount = "-390.00",
                    currencySymbol = "USDT",
                    status = Status.Unconfirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    title = stringReference("Swapping"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.TO,
                        symbol = "POL",
                        icon = CurrencyIconState.CoinIcon(
                            url = null,
                            fallbackResId = CoreUiR.drawable.ic_custom_token_44,
                            isGrayscale = false,
                            shouldShowCustomBadge = false,
                        ),
                    ),
                    warning = stringReference("KYC verification required by provider"),
                ),
                TransactionItemUM.Content(
                    txHash = "exp-onramp-c",
                    amount = "+0.006339",
                    currencySymbol = "BTC",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_card_20),
                    title = stringReference("Topped up"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.FROM,
                        symbol = "SEK",
                        icon = null,
                    ),
                ),
                TransactionItemUM.Content(
                    txHash = "exp-onramp-f",
                    amount = "0.006339",
                    currencySymbol = "BTC",
                    status = Status.Failed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_card_20),
                    title = stringReference("Top up failed"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.FROM,
                        symbol = "SEK",
                        icon = null,
                    ),
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_Express_Owner() {
    val tokenIcon = CurrencyIconState.CoinIcon(
        url = null,
        fallbackResId = CoreUiR.drawable.ic_custom_token_44,
        isGrayscale = false,
        shouldShowCustomBadge = false,
    )
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                // Cross-account swap: "to: {token} POL in {accountIcon} Family".
                TransactionItemUM.Content(
                    txHash = "exp-swap-account",
                    amount = "-390.00",
                    currencySymbol = "USDT",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    title = stringReference("Swapped"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.TO,
                        symbol = "POL",
                        icon = tokenIcon,
                        owner = ContentSubtitle.AssetOwner.Account(
                            name = stringReference("Family"),
                            avatar = ContentSubtitle.PortfolioAvatar.Monogram(
                                name = stringReference("Family"),
                                color = Color(0xFF0099FF),
                            ),
                        ),
                    ),
                ),
                // Cross-wallet swap: "from: {token} ETH in My Wallet {deviceIcon}".
                TransactionItemUM.Content(
                    txHash = "exp-swap-wallet",
                    amount = "+0.006339",
                    currencySymbol = "BTC",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    title = stringReference("Swapped"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.FROM,
                        symbol = "ETH",
                        icon = tokenIcon,
                        owner = ContentSubtitle.AssetOwner.Wallet(
                            name = "My Wallet",
                            deviceIconUM = DeviceIconUM.Card(mainColor = Color(0xFF1E1E1E), secondColor = null),
                        ),
                    ),
                ),
            ),
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TransactionItem_Express_Foreign_Owner() {
    val tokenIcon = CurrencyIconState.CoinIcon(
        url = null,
        fallbackResId = CoreUiR.drawable.ic_custom_token_44,
        isGrayscale = false,
        shouldShowCustomBadge = false,
    )
    TangemThemePreviewRedesign {
        PreviewColumn(
            items = listOf(
                // Send-and-swap to a saved contact: "to: {token} POL for {avatar} Dan".
                TransactionItemUM.Content(
                    txHash = "exp-swap-contact",
                    amount = "-390.00",
                    currencySymbol = "USDT",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    title = stringReference("Swapped"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.TO,
                        symbol = "POL",
                        icon = tokenIcon,
                        owner = ContentSubtitle.AssetOwner.Contact(
                            name = "Dan",
                            avatar = ContentSubtitle.PortfolioAvatar.Monogram(
                                name = stringReference("Dan"),
                                color = Color(0xFF0099FF),
                            ),
                        ),
                    ),
                ),
                // Swap received from an address in no address book: "from: {token} ETH from {identicon} 33Bd…21412B".
                TransactionItemUM.Content(
                    txHash = "exp-swap-address",
                    amount = "+0.006339",
                    currencySymbol = "BTC",
                    status = Status.Confirmed,
                    onClick = {},
                    icon = TxIcon.Vector(Icons.ic_arrow_swap_horizontal_20),
                    title = stringReference("Swapped"),
                    subtitle = ContentSubtitle.Asset(
                        direction = ContentSubtitle.Direction.FROM,
                        symbol = "ETH",
                        icon = tokenIcon,
                        owner = ContentSubtitle.AssetOwner.Address(
                            rawAddress = "33BdzQp2p2oHyC1cEZga21412BqMkvcwEx",
                        ),
                    ),
                ),
            ),
        )
    }
}

// endregion

/** Accounts carry a rounded square wherever their avatar is drawn; only a contact's avatar is a circle. */
private val ACCOUNT_AVATAR_SHAPE = RoundedCornerShape(size = 4.dp)