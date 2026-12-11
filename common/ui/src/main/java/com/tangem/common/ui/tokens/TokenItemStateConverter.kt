package com.tangem.common.ui.tokens

import com.tangem.common.getTotalCryptoAmount
import com.tangem.common.getTotalFiatAmount
import com.tangem.core.ui.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.components.icons.IconTint
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.components.marketprice.utils.PriceChangeConverter
import com.tangem.core.ui.components.token.state.TokenItemState
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.yieldSupplyKey
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import com.tangem.core.res.R as CoreResR

/**
 * Token item state converter from [CryptoCurrencyStatus] to [TokenItemState]
 *
 * @property appCurrency           app currency
 * @property earnBadgeProvider     earn badge of a currency; any status but [TangemBadge.Status.Neutral] marks an
 * active earning
 * @property titleStateProvider    title state provider
 * @property subtitleStateProvider subtitle state provider
 * @property onItemClick           callback is invoked when item is clicked
 * @property onItemLongClick       callback is invoked when item is long clicked
 */
class TokenItemStateConverter(
    private val appCurrency: AppCurrency,
    private val yieldModuleApyMap: Map<String, BigDecimal> = emptyMap(),
    private val earnBadgeProvider: (CryptoCurrency.ID) -> TangemBadgeUM? = { null },
    private val promoCryptoCurrencyStatus: CryptoCurrencyStatus? = null,
    private val iconStateProvider: (CryptoCurrencyStatus) -> CurrencyIconState = {
        CryptoCurrencyToIconStateConverter().convert(it)
    },
    private val onYieldPromoCloseClick: (() -> Unit)? = null,
    private val onYieldPromoShown: ((cryptoCurrency: CryptoCurrency) -> Unit)? = null,
    private val onYieldPromoClicked: ((cryptoCurrencyStatus: CryptoCurrencyStatus, apy: String) -> Unit)? = null,
    private val titleStateProvider: (CryptoCurrencyStatus) -> TokenItemState.TitleState = { currencyStatus ->
        createTitleState(currencyStatus = currencyStatus, earnBadgeProvider = earnBadgeProvider)
    },
    private val subtitleStateProvider: (CryptoCurrencyStatus) -> TokenItemState.SubtitleState? = {
        createSubtitleState(it, appCurrency)
    },
    private val subtitle2StateProvider: (CryptoCurrencyStatus) -> TokenItemState.Subtitle2State? = {
        createSubtitle2State(status = it)
    },
    private val fiatAmountStateProvider: (CryptoCurrencyStatus) -> TokenItemState.FiatAmountState? = {
        createFiatAmountState(status = it, appCurrency = appCurrency)
    },
    private val promoBannerProvider: (CryptoCurrencyStatus) -> TokenItemState.PromoBannerState = { status ->
        createPromoBannerState(
            status = status,
            yieldModuleApyMap = yieldModuleApyMap,
            promoCryptoCurrencyStatus = promoCryptoCurrencyStatus,
            onYieldPromoCloseClick = onYieldPromoCloseClick,
            onYieldPromoShown = onYieldPromoShown,
            onYieldPromoClicked = onYieldPromoClicked,
        )
    },
    private val onItemClick: ((TokenItemState, CryptoCurrencyStatus) -> Unit)? = null,
    private val onItemLongClick: ((TokenItemState, CryptoCurrencyStatus) -> Unit)? = null,
) : Converter<CryptoCurrencyStatus, TokenItemState> {

    override fun convert(value: CryptoCurrencyStatus): TokenItemState {
        return when (value.value) {
            is CryptoCurrencyStatus.Loading -> value.mapToLoadingState()
            is CryptoCurrencyStatus.Loaded,
            is CryptoCurrencyStatus.Custom,
            is CryptoCurrencyStatus.NoQuote,
            is CryptoCurrencyStatus.NoAccount,
            -> value.mapToTokenItemState()
            is CryptoCurrencyStatus.MissedDerivation -> value.mapToNoAddressTokenItemState()
            is CryptoCurrencyStatus.Unreachable,
            is CryptoCurrencyStatus.NoAmount,
            -> value.mapToUnreachableTokenItemState()
        }
    }

    private fun CryptoCurrencyStatus.mapToLoadingState(): TokenItemState.Loading {
        return TokenItemState.Loading(
            id = currency.id.value,
            iconState = iconStateProvider(this),
            titleState = titleStateProvider(this) as TokenItemState.TitleState.Content,
            subtitleState = requireNotNull(subtitleStateProvider(this)),
        )
    }

    private fun CryptoCurrencyStatus.mapToTokenItemState(): TokenItemState.Content {
        return TokenItemState.Content(
            id = currency.id.value,
            iconState = iconStateProvider(this),
            titleState = titleStateProvider(this),
            subtitleState = requireNotNull(subtitleStateProvider(this)),
            fiatAmountState = requireNotNull(fiatAmountStateProvider(this)),
            subtitle2State = requireNotNull(subtitle2StateProvider(this)),
            promoBannerState = promoBannerProvider(this),
            onItemClick = onItemClick?.let { onItemClick ->
                { onItemClick(it, this) }
            },
            onItemLongClick = onItemLongClick?.let { onItemLongClick ->
                { onItemLongClick(it, this) }
            },
        )
    }

    private fun CryptoCurrencyStatus.mapToUnreachableTokenItemState(): TokenItemState.Unreachable {
        return TokenItemState.Unreachable(
            id = currency.id.value,
            iconState = iconStateProvider(this),
            titleState = titleStateProvider(this),
            subtitleState = subtitleStateProvider(this),
            onItemClick = onItemClick?.let { onItemClick ->
                { onItemClick(it, this) }
            },
            onItemLongClick = onItemLongClick?.let { onItemLongClick ->
                { onItemLongClick(it, this) }
            },
        )
    }

    private fun CryptoCurrencyStatus.mapToNoAddressTokenItemState(): TokenItemState.NoAddress {
        return TokenItemState.NoAddress(
            id = currency.id.value,
            iconState = iconStateProvider(this),
            titleState = titleStateProvider(this),
            subtitleState = subtitleStateProvider(this),
            onItemLongClick = onItemLongClick?.let { onItemLongClick ->
                { onItemLongClick(it, this) }
            },
        )
    }

    companion object {
        private fun createTitleState(
            currencyStatus: CryptoCurrencyStatus,
            earnBadgeProvider: (CryptoCurrency.ID) -> TangemBadgeUM?,
        ): TokenItemState.TitleState {
            return when (val value = currencyStatus.value) {
                is CryptoCurrencyStatus.Loading,
                is CryptoCurrencyStatus.MissedDerivation,
                is CryptoCurrencyStatus.Unreachable,
                is CryptoCurrencyStatus.NoAmount,
                -> {
                    TokenItemState.TitleState.Content(text = stringReference(currencyStatus.currency.name))
                }
                is CryptoCurrencyStatus.Loaded,
                is CryptoCurrencyStatus.Custom,
                is CryptoCurrencyStatus.NoQuote,
                is CryptoCurrencyStatus.NoAccount,
                -> {
                    val earnBadge = earnBadgeProvider(currencyStatus.currency.id)
                    TokenItemState.TitleState.Content(
                        text = stringReference(currencyStatus.currency.name),
                        hasPending = value.hasCurrentNetworkTransactions,
                        earnApy = earnBadge?.text,
                        isEarnApyActive = earnBadge != null && earnBadge.status != TangemBadge.Status.Neutral,
                    )
                }
            }
        }

        private fun createSubtitleState(
            currencyStatus: CryptoCurrencyStatus,
            appCurrency: AppCurrency,
        ): TokenItemState.SubtitleState? {
            return when (currencyStatus.value) {
                is CryptoCurrencyStatus.Loading -> TokenItemState.SubtitleState.Loading
                is CryptoCurrencyStatus.Loaded,
                is CryptoCurrencyStatus.Custom,
                is CryptoCurrencyStatus.NoQuote,
                is CryptoCurrencyStatus.NoAccount,
                -> currencyStatus.getCryptoPriceState(appCurrency)
                is CryptoCurrencyStatus.MissedDerivation,
                is CryptoCurrencyStatus.Unreachable,
                is CryptoCurrencyStatus.NoAmount,
                -> null
            }
        }

        private fun createSubtitle2State(status: CryptoCurrencyStatus): TokenItemState.Subtitle2State? {
            return when (status.value) {
                is CryptoCurrencyStatus.Loaded,
                is CryptoCurrencyStatus.Custom,
                is CryptoCurrencyStatus.NoQuote,
                is CryptoCurrencyStatus.NoAccount,
                -> {
                    TokenItemState.Subtitle2State.TextContent(
                        text = status.getTotalCryptoAmount().format {
                            crypto(status.currency)
                        },
                        isFlickering = status.value.isFlickering(),
                    )
                }
                is CryptoCurrencyStatus.Loading,
                is CryptoCurrencyStatus.MissedDerivation,
                is CryptoCurrencyStatus.Unreachable,
                is CryptoCurrencyStatus.NoAmount,
                -> null
            }
        }

        private fun createFiatAmountState(
            status: CryptoCurrencyStatus,
            appCurrency: AppCurrency,
        ): TokenItemState.FiatAmountState? {
            return when (status.value) {
                is CryptoCurrencyStatus.Loaded,
                is CryptoCurrencyStatus.Custom,
                is CryptoCurrencyStatus.NoQuote,
                is CryptoCurrencyStatus.NoAccount,
                -> {
                    TokenItemState.FiatAmountState.Content(
                        text = status.getTotalFiatAmount().format {
                            fiat(
                                fiatCurrencyCode = appCurrency.code,
                                fiatCurrencySymbol = appCurrency.symbol,
                            )
                        },
                        isFlickering = status.value.isFlickering(),
                        icons = buildList {
                            if (status.value.yieldSupply?.isActive == true &&
                                status.value.yieldSupply?.isAllowedToSpend == false
                            ) {
                                add(
                                    TokenItemState.FiatAmountState.Content.IconUM(
                                        iconRes = R.drawable.ic_alert_triangle_20,
                                        tint = IconTint.Warning,
                                    ),
                                )
                            }
                            if (status.value.sources.total == StatusSource.ONLY_CACHE) {
                                add(
                                    TokenItemState.FiatAmountState.Content.IconUM(
                                        iconRes = R.drawable.ic_error_sync_24,
                                    ),
                                )
                            }
                        }.toImmutableList(),
                    )
                }
                is CryptoCurrencyStatus.Unreachable,
                is CryptoCurrencyStatus.NoAmount,
                is CryptoCurrencyStatus.MissedDerivation,
                is CryptoCurrencyStatus.Loading,
                -> null
            }
        }

        @Suppress("LongParameterList")
        private fun createPromoBannerState(
            status: CryptoCurrencyStatus,
            yieldModuleApyMap: Map<String, BigDecimal>,
            promoCryptoCurrencyStatus: CryptoCurrencyStatus?,
            onYieldPromoCloseClick: (() -> Unit)?,
            onYieldPromoShown: ((cryptoCurrency: CryptoCurrency) -> Unit)?,
            onYieldPromoClicked: ((cryptoCurrencyStatus: CryptoCurrencyStatus, apy: String) -> Unit)?,
        ): TokenItemState.PromoBannerState {
            val token = status.currency as? CryptoCurrency.Token ?: return TokenItemState.PromoBannerState.Empty
            if (status.value !is CryptoCurrencyStatus.Loaded) {
                return TokenItemState.PromoBannerState.Empty
            }
            if (promoCryptoCurrencyStatus == null || status.currency.id != promoCryptoCurrencyStatus.currency.id) {
                return TokenItemState.PromoBannerState.Empty
            }
            val yieldSupplyApy = yieldModuleApyMap.entries.firstOrNull { (key, _) ->
                key.equals(
                    other = token.yieldSupplyKey(),
                    ignoreCase = BlockchainUtils.isCaseInsensitiveContractAddress(token.network.rawId),
                )
            }?.value ?: return TokenItemState.PromoBannerState.Empty

            return TokenItemState.PromoBannerState.Content(
                title = resourceReference(
                    CoreResR.string.yield_module_main_screen_promo_banner_message,
                    wrappedList(yieldSupplyApy),
                ),
                onPromoBannerClick = {
                    onYieldPromoClicked?.invoke(status, yieldSupplyApy.toString())
                },
                onCloseClick = {
                    onYieldPromoCloseClick?.invoke()
                },
                onPromoShown = {
                    onYieldPromoShown?.invoke(status.currency)
                },
            )
        }

        private fun CryptoCurrencyStatus.getCryptoPriceState(appCurrency: AppCurrency): TokenItemState.SubtitleState {
            val fiatRate = value.fiatRate
            val priceChange = value.priceChange

            return if (fiatRate != null && priceChange != null) {
                TokenItemState.SubtitleState.CryptoPriceContent(
                    price = fiatRate.getFormattedCryptoPrice(appCurrency),
                    priceChangePercent = priceChange.format { percent() },
                    type = priceChange.getPriceChangeType(),
                    isFlickering = value.isFlickering(),
                )
            } else {
                TokenItemState.SubtitleState.Unknown
            }
        }

        private fun BigDecimal.getFormattedCryptoPrice(appCurrency: AppCurrency): String {
            return format {
                fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol)
            }
        }

        private fun BigDecimal.getPriceChangeType(): PriceChangeType {
            return PriceChangeConverter.fromBigDecimal(value = this)
        }

        fun CryptoCurrencyStatus.Value.isFlickering(): Boolean = sources.total == StatusSource.CACHE
    }
}