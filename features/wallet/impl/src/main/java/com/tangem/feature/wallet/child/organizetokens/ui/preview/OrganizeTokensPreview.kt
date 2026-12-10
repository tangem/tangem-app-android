package com.tangem.feature.wallet.child.organizetokens.ui.preview

import androidx.compose.ui.text.SpanStyle
import com.tangem.core.ui.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds.row.header.TangemHeaderRowUM
import com.tangem.core.ui.ds.row.internal.TangemRowTailUM
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.tokenicon.TangemTokenIcon
import com.tangem.core.ui.ds2.tokenrow.TangemTokenRow
import com.tangem.core.ui.event.consumedEvent
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.styledStringReference
import com.tangem.core.ui.res.TangemColorPalette
import com.tangem.core.ui.res.TangemTheme
import com.tangem.feature.wallet.child.organizetokens.entity.OrganizeRowItemUM
import com.tangem.feature.wallet.child.organizetokens.entity.OrganizeTokensUM
import com.tangem.feature.wallet.child.organizetokens.entity.RoundingModeUM
import kotlinx.collections.immutable.toPersistentList
import java.util.UUID
import com.tangem.core.res.R as CoreResR

internal object OrganizeTokensPreview {

    private const val networksSize = 10
    private const val tokensSize = 3

    private val draggableToken = TangemTokenRowUM.Actionable(
        id = UUID.randomUUID().toString(),
        headIconUM = TangemIconUM.Currency(
            CurrencyIconState.TokenIcon(
                url = null,
                topBadgeIconResId = R.drawable.img_polygon_22,
                fallbackTint = TangemColorPalette.Black,
                fallbackBackground = TangemColorPalette.Meadow,
                isGrayscale = false,
                shouldShowCustomBadge = false,
            ),
        ),
        titleUM = TangemTokenRowUM.TitleUM.Content(stringReference(value = "Polygon")),
        subtitleUM = TangemTokenRowUM.SubtitleUM.Empty,
        topEndContentUM = TangemTokenRowUM.EndContentUM.Content(
            text = stringReference("$ 42,900.13"),
        ),
        bottomEndContentUM = TangemTokenRowUM.EndContentUM.Content(
            text = stringReference("733,71097 POL"),
        ),
        tailUM = TangemRowTailUM.Draggable(R.drawable.ic_group_drop_24),
        onItemClick = null,
        onItemLongClick = null,
    )

    private val draggableTokenState = TangemTokenRow.State.Organize(
        id = draggableToken.id,
        icon = TangemTokenIcon.UiState.Token(
            TangemTokenIcon.State(url = null, topIcon = R.drawable.img_polygon_22),
        ),
        title = stringReference(value = "Polygon"),
        ticker = stringReference(value = "POL"),
        fiatBalance = stringReference(value = "$ 42,900.13"),
    )

    private val tokenList = List(networksSize) { it }
        .flatMap { index ->
            val lastNetworkIndex = networksSize - 1
            val lastTokenIndex = tokensSize - 1
            val networkNumber = index + 1

            val group = OrganizeRowItemUM.Network(
                headerRowUM = TangemHeaderRowUM(
                    id = networkNumber.toString(),
                    title = stringReference(value = "$networkNumber"),
                ),
                roundingModeUM = when (index) {
                    0 -> RoundingModeUM.Top()
                    lastNetworkIndex -> RoundingModeUM.Bottom()
                    else -> RoundingModeUM.None
                },
                accountId = "account_$networkNumber",
            )

            val tokens: MutableList<OrganizeRowItemUM.Token> = mutableListOf()
            repeat(times = tokensSize) { i ->
                val tokenNumber = i + 1
                val tokenId = "${group.id}_token_$tokenNumber"
                tokens.add(
                    OrganizeRowItemUM.Token(
                        tokenRowUM = draggableToken.copy(
                            id = tokenId,
                            titleUM = TangemTokenRowUM.TitleUM.Content(
                                text = combinedReference(
                                    stringReference(value = "Token $tokenNumber"),
                                    stringReference(value = " "),
                                    styledStringReference(
                                        value = "TKN$tokenNumber",
                                        spanStyleReference = {
                                            SpanStyle(color = TangemTheme.colors3.text.secondary)
                                        },
                                    ),
                                ),
                            ),
                        ),
                        tokenRowState = draggableTokenState.copy(
                            id = tokenId,
                            title = stringReference(value = "Token $tokenNumber"),
                            ticker = stringReference(value = "TKN$tokenNumber"),
                        ),
                        groupId = group.id,
                        accountId = "account_$networkNumber",
                        roundingModeUM = when {
                            i == lastTokenIndex && index == lastNetworkIndex -> RoundingModeUM.Bottom()
                            else -> RoundingModeUM.None
                        },
                    ),
                )
            }

            val divider = OrganizeRowItemUM.Placeholder(
                id = "divider_$networkNumber",
                accountId = "account_$networkNumber",
            )

            buildList {
                add(group)
                addAll(tokens)
                if (index != lastNetworkIndex) {
                    add(divider)
                }
            }
        }
        .toPersistentList()

    val defaultState by lazy {
        OrganizeTokensUM(
            tokenList = tokenList,
            organizeMenuUM = OrganizeTokensUM.OrganizeMenuUM(
                onSortClick = {},
                onGroupClick = {},
            ),
            cancelButton = TangemButtonUM(
                text = resourceReference(CoreResR.string.common_cancel),
                onClick = {},
                variant = TangemButton.Variant.Secondary,
            ),
            applyButton = TangemButtonUM(
                text = resourceReference(CoreResR.string.common_apply),
                onClick = {},
                variant = TangemButton.Variant.Primary,
            ),
            scrollListToTop = consumedEvent(),
            isAccountsMode = true,
            isBalanceHidden = true,
            isGrouped = false,
        )
    }
}