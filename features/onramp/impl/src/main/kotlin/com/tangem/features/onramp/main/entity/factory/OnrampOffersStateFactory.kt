package com.tangem.features.onramp.main.entity.factory

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.marketing.models.MarketingBanner
import com.tangem.domain.onramp.model.*
import com.tangem.features.onramp.impl.R
import com.tangem.features.onramp.main.entity.*
import com.tangem.utils.Provider
import kotlinx.collections.immutable.toPersistentList

internal class OnrampOffersStateFactory(
    private val currentStateProvider: Provider<OnrampMainComponentUM>,
    private val onrampIntents: OnrampIntents,
) {

    fun getOffersState(offers: List<OnrampOffersBlock>): OnrampMainComponentUM {
        return when (val currentState = currentStateProvider.invoke()) {
            is OnrampMainComponentUM.InitialLoading -> currentState
            is OnrampMainComponentUM.Content -> {
                if (currentState.offersBlockState is OnrampOffersBlockUM.Loading) {
                    return currentState
                }
                currentState.copy(
                    offersBlockState = mapOnrampOffersBlockToUM(offersBlocks = offers),
                )
            }
        }
    }

    private fun mapOnrampOffersBlockToUM(offersBlocks: List<OnrampOffersBlock>): OnrampOffersBlockUM {
        val allOffersUM = mutableListOf<OnrampOfferUM>()
        offersBlocks.map { block ->
            block.offers.forEach { offer ->
                when (val currentQuote = offer.quote) {
                    is OnrampQuote.AmountError,
                    is OnrampQuote.Error,
                    -> Unit
                    is OnrampQuote.Data -> if (currentQuote.isRestricted) {
                        allOffersUM.add(
                            createRestrictedOfferUM(quote = currentQuote, category = block.category),
                        )
                    } else {
                        val advantages = mapOfferAdvantagesDTOtoUM(offer.advantages)
                        val category = mapOfferCategoryDTOtoUM(block.category)
                        allOffersUM.add(
                            OnrampOfferUM(
                                category = category,
                                advantages = advantages,
                                paymentMethod = currentQuote.paymentMethod,
                                providerId = currentQuote.provider.id,
                                providerName = currentQuote.provider.info.name,
                                providerImageUrl = currentQuote.provider.info.imageLarge,
                                rate = currentQuote.toAmount.value.format {
                                    crypto(
                                        symbol = currentQuote.toAmount.symbol,
                                        decimals = currentQuote.toAmount.decimals,
                                    )
                                },
                                diff = null, // on main screen diff should not be shown
                                recommendedSlot = offer.recommendedSlot?.toUM(),
                                processingTime = OnrampProcessingTime.fromMaxDuration(currentQuote.maxDurationSeconds),
                                onBuyClicked = {
                                    onrampIntents.onBuyClick(
                                        quote = OnrampProviderWithQuote.Data(
                                            provider = offer.quote.provider,
                                            paymentMethod = currentQuote.paymentMethod,
                                            toAmount = currentQuote.toAmount,
                                            fromAmount = currentQuote.fromAmount,
                                        ),
                                        onrampOfferAdvantagesUM = advantages,
                                        categoryUM = category,
                                    )
                                },
                            ),
                        )
                    }
                }
            }
        }

        if (allOffersUM.isEmpty()) return OnrampOffersBlockUM.Empty

        val allOffersButton = OnrampAllOffersButtonConfig(
            title = TextReference.Res(R.string.onramp_all_offers_button_title),
            onClick = { onrampIntents.openProviders() },
        )

        return OnrampOffersBlockUM.Content(
            recentOffer = allOffersUM.firstOrNull { it.category == OnrampOfferCategoryUM.RecentlyUsed },
            recommended = allOffersUM.filter { it.category == OnrampOfferCategoryUM.Recommended }.toPersistentList(),
            onrampAllOffersButtonConfig = allOffersButton.takeIf { offersBlocks.any { block -> block.hasMoreOffers } },
            allOffersButtonIfOfferHidden = allOffersButton,
        )
    }

    /** No Recommended slot: a banner replaces only a purchasable best or fastest offer, never a restricted one. */
    private fun createRestrictedOfferUM(quote: OnrampQuote.Data, category: OnrampOfferCategory): OnrampOfferUM {
        return OnrampOfferUM(
            category = mapOfferCategoryDTOtoUM(category),
            advantages = OnrampOfferAdvantagesUM.Restricted,
            paymentMethod = quote.paymentMethod,
            providerId = quote.provider.id,
            providerName = quote.provider.info.name,
            providerImageUrl = quote.provider.info.imageLarge,
            rate = quote.toAmount.value.format {
                crypto(
                    symbol = quote.toAmount.symbol,
                    decimals = quote.toAmount.decimals,
                )
            },
            diff = null,
            onBuyClicked = {},
            processingTime = OnrampProcessingTime.fromMaxDuration(quote.maxDurationSeconds),
        )
    }

    private fun mapOfferCategoryDTOtoUM(category: OnrampOfferCategory): OnrampOfferCategoryUM {
        return when (category) {
            OnrampOfferCategory.Recent -> OnrampOfferCategoryUM.RecentlyUsed
            OnrampOfferCategory.Recommended -> OnrampOfferCategoryUM.Recommended
        }
    }

    private fun mapOfferAdvantagesDTOtoUM(advantages: OnrampOfferAdvantages): OnrampOfferAdvantagesUM {
        return when (advantages) {
            OnrampOfferAdvantages.Default -> OnrampOfferAdvantagesUM.Default
            OnrampOfferAdvantages.BestRate -> OnrampOfferAdvantagesUM.BestRate
            OnrampOfferAdvantages.Fastest -> OnrampOfferAdvantagesUM.Fastest
            OnrampOfferAdvantages.GreatRate -> OnrampOfferAdvantagesUM.GreatRate
        }
    }

    private fun OnrampRecommendedSlot.toUM(): MarketingBanner.RecommendedSlot = when (this) {
        OnrampRecommendedSlot.BEST -> MarketingBanner.RecommendedSlot.BEST
        OnrampRecommendedSlot.FASTEST -> MarketingBanner.RecommendedSlot.FASTEST
    }
}