package com.tangem.features.foryou.impl.model.converter

import com.tangem.blockchainsdk.compatibility.getTokenIdIfL2Network
import com.tangem.core.ui.ds.badge.TangemBadgeColor
import com.tangem.core.ui.ds.badge.TangemBadgeSize
import com.tangem.core.ui.ds.badge.TangemBadgeType
import com.tangem.core.ui.ds.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.common.getTotalFiatAmount
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.model.AccountCryptoCurrencyStatus
import com.tangem.domain.markets.CoinIndicators
import com.tangem.domain.markets.SentimentOutlook
import com.tangem.domain.markets.hasEnoughIndicatorsForOutlook
import com.tangem.domain.markets.sentimentOutlook
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.impl.entity.ForYouEarnOpportunitiesType
import com.tangem.utils.extensions.isZero
import com.tangem.utils.extensions.orZero
import java.math.BigDecimal
import java.math.RoundingMode

/** Number of suggested top-earn tokens shown in the earn-opportunities block. */
internal const val FOR_YOU_TOP_EARN_TOKENS_COUNT = 5

/**
 * Batch size for the top-earn-tokens request. Only the first batch is ever fetched (the section shows
 * at most [FOR_YOU_TOP_EARN_TOKENS_COUNT] rows), but it is requested larger so that filtering out
 * already-active tokens still leaves enough candidates to fill the list.
 */
internal const val TOP_EARN_TOKENS_BATCH_SIZE = 30

/** Id of the portfolio review's collapsed-assets row, shared by the converter and the model. */
internal const val FOR_YOU_OTHER_ROW_ID = "for_you_other_assets"

/** Number of top assets the portfolio review lists individually; the rest go to the "Other" row. */
internal const val FOR_YOU_TOP_HOLDINGS_COUNT = 10

/**
 * Ranks the portfolio's assets by their summed fiat balance, descending. Assets we positively know are
 * empty (a resolved, priced zero fiat balance) are dropped; currencies whose fiat we couldn't determine
 * (unreachable / no-address / no-quote / still-loading) are kept so they can be rendered with the
 * appropriate treatment instead of hiding a token the user actually holds.
 *
 * Each asset is the list of its holdings (across networks and accounts) paired with their summed balance.
 */
internal fun List<AccountCryptoCurrencyStatus>.rankForYouAssets():
    List<Pair<List<AccountCryptoCurrencyStatus>, BigDecimal>> {
    return filterNot { it.status.getTotalFiatAmount()?.isZero() == true }
        .groupBy { it.status.forYouGroupKey() }
        .map { (_, networks) -> networks to networks.sumOf { it.status.getTotalFiatAmount().orZero() } }
        .sortedByDescending { (_, assetBalance) -> assetBalance }
}

/** Whether every holding has a resolved zero fiat balance — the portfolio review then shows its empty state. */
internal fun List<AccountCryptoCurrencyStatus>.hasOnlyZeroBalances(): Boolean =
    all { it.status.getTotalFiatAmount()?.isZero() == true }

/**
 * Uppercase symbols of the assets the portfolio review lists individually (its rows with an outlook badge):
 * the top holdings, or — for a portfolio with only zero balances — the first assets of its empty state.
 */
internal fun List<AccountCryptoCurrencyStatus>.displayedAssetSymbols(): Set<String> {
    val displayedAssets = if (hasOnlyZeroBalances()) {
        groupBy { it.status.forYouGroupKey() }.values.take(FOR_YOU_TOP_EARN_TOKENS_COUNT)
    } else {
        rankForYouAssets().take(FOR_YOU_TOP_HOLDINGS_COUNT).map { (holdings, _) -> holdings }
    }
    return displayedAssets.flatMapTo(
        sortedSetOf(),
    ) { holdings -> holdings.map { it.status.currency.symbol.uppercase() } }
}

/**
 * Cross-network grouping key for the portfolio review: the same asset on different networks (e.g. USDC
 * on Solana and Ethereum) shares its `rawCurrencyId`, so they group under a single item. Custom tokens
 * have no raw id and fall back to their unique currency id, staying in their own group.
 */
internal fun CryptoCurrencyStatus.forYouGroupKey(): String =
    getTokenIdIfL2Network(currency.id.rawCurrencyId?.value ?: currency.id.value)

/**
 * Matching key between a portfolio currency and a top-earn suggestion: the same asset
 * (`rawCurrencyId`, falling back to the unique id for custom tokens) on the same network.
 */
internal fun CryptoCurrency.forYouEarnAssetKey(): Pair<String, String> =
    (id.rawCurrencyId?.value ?: id.value) to network.rawId

/**
 * Computes this fiat amount as a share of [totalFiatBalance]. Returns `null` when the share cannot be
 * computed (no amount, or a zero total / amount).
 *
 * The scale is pinned to [SHARE_SCALE] rather than inherited from the fiat amount (which is what a
 * two-argument `divide` would do): the donut's slice weights come from here, and their summed rounding
 * error decides whether an all-in portfolio reads as a closed ring or grows a phantom grey gap.
 */
internal fun BigDecimal?.toForYouPercent(totalFiatBalance: BigDecimal): BigDecimal? {
    if (this == null || totalFiatBalance.isZero() || isZero()) return null
    return divide(totalFiatBalance, SHARE_SCALE, RoundingMode.HALF_UP)
}

/**
 * Scale of a portfolio share, bounded from both sides.
 *
 * From above: over the ten donut slices the summed rounding drift stays orders of magnitude under the angle
 * at which `DonutChart` stops calling its ring closed, so a portfolio whose assets are all shown individually
 * never reserves a grey gap it has no balance for.
 *
 * From below: the share must keep its sign well past the point where the display gives up on it, or a dust
 * holding would quantise to an exact zero here and render as `0.00%` instead of the `<0.01%` a positive share
 * earns from `percent(canBeLower = true)`.
 */
private const val SHARE_SCALE = 8

/**
 * Builds the sentiment badge of an asset row from the asset's [coinIndicators] for the selected
 * [timeframe]. The badge is the [SentimentOutlook] resolved by [sentimentOutlook] — the same aggregate
 * the token summary headline shows, neutral dead-band included — so the row badge always agrees with
 * that screen's overall outlook rather than with the bare sign of the score. Returns `null` (no badge)
 * when there is no data for the asset at all, and when the asset has data but nothing interpretable in
 * it — see [CoinIndicators.shouldHideBadge].
 */
internal fun forYouSentimentBadge(
    coinIndicators: CoinIndicators?,
    timeframe: CoinIndicators.Reading.Timeframe,
    isOutlookStatesEnabled: Boolean,
): TangemBadgeUM? {
    if (coinIndicators == null || coinIndicators.shouldHideBadge()) return null
    if (isOutlookStatesEnabled && !coinIndicators.hasEnoughIndicatorsForOutlook(timeframe)) return null

    val (text, color) = when (coinIndicators.sentimentOutlook(timeframe)) {
        SentimentOutlook.POSITIVE -> resourceReference(R.string.common_positive) to TangemBadgeColor.Green
        SentimentOutlook.NEGATIVE -> resourceReference(R.string.common_negative) to TangemBadgeColor.Red
        SentimentOutlook.NEUTRAL -> resourceReference(R.string.common_neutral) to TangemBadgeColor.Blue
    }

    return TangemBadgeUM(
        text = text,
        size = TangemBadgeSize.X4,
        type = TangemBadgeType.Tinted,
        color = color,
    )
}

/**
 * Ids of the accounts the portfolio selector can actually offer: the crypto-portfolio ones.
 *
 * A wallet's statuses also carry `Payment` / `MoneyAccount` / `Prediction` / `Joint` accounts, and the selector
 * renders no row for those. Seeding the selection with an id that has no row would strand it there forever —
 * nothing could ever uncheck it, so the selection could never become empty and the Apply button could never
 * disable.
 */
internal fun Map<UserWalletId, AccountStatusList>.availableAccountIds(): Set<AccountId> = values
    .flatMap { statusList ->
        statusList.accountStatuses.filterIsInstance<AccountStatus.Personal>().map { it.accountId }
    }
    .toSet()

/**
 * Earn rate resolved for a portfolio currency.
 *
 * @property isActive whether the user already earns on the token (active yield supply or stake)
 * @property apy rate as a fraction (0.05 = 5%)
 * @property potentialRewards projected yearly reward in fiat (`fiatAmount * apy`), `null` when unknown
 * @property type which earn product the rate belongs to; passed to the click callback so the model
 * can open the matching earn screen
 */
internal data class EarnApyInfo(
    val isActive: Boolean,
    val apy: BigDecimal?,
    val potentialRewards: BigDecimal?,
    val type: ForYouEarnOpportunitiesType,
)

/**
 * Earn-eligible currencies of one account with their resolved rates.
 *
 * @property userWalletId the wallet that owns [account]; the For You selection can span several wallets,
 * so it is carried per account to route token clicks to the right wallet
 * @property accountPotentialReward sum of [EarnApyInfo.potentialRewards] over [earnCurrencies];
 * accounts are ordered by it, descending
 */
internal data class EarnOpportunities(
    val userWalletId: UserWalletId,
    val account: Account.CryptoPortfolio,
    val earnCurrencies: Map<CryptoCurrencyStatus, EarnApyInfo>,
    val accountPotentialReward: BigDecimal,
)