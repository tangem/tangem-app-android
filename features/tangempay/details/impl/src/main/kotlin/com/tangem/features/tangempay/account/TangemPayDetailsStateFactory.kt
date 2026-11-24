package com.tangem.features.tangempay.account

import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds.image.TangemIconUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.formatStyled
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_24
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_24
import com.tangem.core.ui.res.generated.icons.ic_trash_bin_20
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.TangemPayTariffPlanState
import com.tangem.domain.models.account.VirtualAccountOnramp
import com.tangem.domain.models.account.feeCurrencyOrDefault
import com.tangem.domain.models.account.isAwaitingDeposit
import com.tangem.domain.models.account.isPlanTransitioningState
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.domain.models.tangempay.isAwaitingActivation
import com.tangem.domain.models.tangempay.isFrozen
import com.tangem.domain.models.tangempay.thumbnailUrl
import com.tangem.domain.tangempay.utils.isKycAdditionalInfoActionRequired
import com.tangem.features.tangempay.common.PayMenuItems
import com.tangem.features.tangempay.common.TangemPayDropDownItemUM
import com.tangem.features.tangempay.common.canAddFunds
import com.tangem.features.tangempay.common.hasWithdrawableAmount
import com.tangem.features.tangempay.common.isFresh
import com.tangem.features.tangempay.details.impl.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import java.math.BigDecimal
import java.util.Currency
import com.tangem.core.ui.R as CoreUiR

@Suppress("LongParameterList", "LargeClass")
internal class TangemPayDetailsStateFactory(
    private val onBack: () -> Unit,
    private val onOpenMenu: () -> Unit,
    private val intents: TangemPayDetailIntents,
    isColdWallet: Boolean,
    private val isCardRemovalAnimated: Boolean,
    private val isDsMenuEnabled: Boolean,
    private val isPlasticOnItsWayEnabled: Boolean = false,
) {
    private val notificationFactory = TangemPayDetailsNotificationFactory(
        intents = intents,
        isColdWallet = isColdWallet,
    )

    private val subtitle = resourceReference(R.string.tangempay_multinetwork)

    fun getLoadingState(): TangemPayDetailsUM {
        return TangemPayDetailsUM(
            topBarConfig = TangemPayDetailsTopBarConfig(
                onBackClick = onBack,
                onOpenMenu = onOpenMenu,
                items = getTopBarMenuItems(tariffPlan = null),
                subtitle = subtitle,
                menu = getTopBarMenu(tariffPlan = null),
            ),
            pullToRefreshConfig = PullToRefreshConfig(
                isRefreshing = false,
                onRefresh = intents::onRefreshSwipe,
            ),
            balanceBlockState = TangemPayDetailsBalanceBlockState.Loading(
                actionButtons = persistentListOf(),
                cardsBlockState = TangemPayDetailsBalanceBlockState.CardsBlockState(
                    cards = persistentListOf(),
                    onAddCardClick = {},
                    isAddCardEnabled = false,
                ),
            ),
            isBalanceHidden = false,
            messageBanner = null,
            cashbackBlockState = null,
        )
    }

    fun getLoadedState(status: PaymentAccountStatusValue.Loaded): TangemPayDetailsUM {
        val balance = status.balance
        val hasWithdrawableBalance = status.hasWithdrawableAmount
        val canAddFunds = status.canAddFunds
        val errorNotification = notificationFactory.createErrorConfig(status.error)
        val tiersNotification = notificationFactory.createTiersConfig(status.tariffPlan)
        val tiersNotificationType = status.tariffPlan?.let { plan -> TangemPayTiersBannerType.fromPlan(plan) }
        val isTopUpBannerShown = errorNotification == null && tiersNotification != null &&
            tiersNotificationType == TangemPayTiersBannerType.TopUpForTierUpgrade

        return TangemPayDetailsUM(
            topBarConfig = TangemPayDetailsTopBarConfig(
                onBackClick = onBack,
                onOpenMenu = onOpenMenu,
                items = getTopBarMenuItems(tariffPlan = status.tariffPlan),
                subtitle = subtitle,
                menu = getTopBarMenu(tariffPlan = status.tariffPlan),
            ),
            pullToRefreshConfig = PullToRefreshConfig(
                isRefreshing = false,
                onRefresh = intents::onRefreshSwipe,
            ),
            balanceBlockState = getBalanceBlockState(
                fiatBalance = balance?.fiatBalance,
                cardsBlockState = getCardsBlockState(status, tiersNotificationType),
                isMuted = !status.isFresh,
                isAddFundsEnabled = status.isFresh && canAddFunds,
                isWithdrawEnabled = status.isFresh && hasWithdrawableBalance,
                isInactive = isTopUpBannerShown,
            ),
            isBalanceHidden = false,
            messageBanner = (errorNotification ?: tiersNotification)?.let(::MessageBannerUM),
            cashbackBlockState = null,
            bankTransferOnrampBanner = createBankTransferOnrampBanner(status.virtualAccount),
            kycAdditionalInfoBanner = MessageBannerUM(notificationFactory.createKycAdditionalInfoBannerState())
                .takeIf { status.isKycAdditionalInfoActionRequired },
        )
    }

    private fun getCardsBlockState(
        status: PaymentAccountStatusValue.Loaded,
        tiersNotificationType: TangemPayTiersBannerType?,
    ): TangemPayDetailsBalanceBlockState.CardsBlockState {
        val hasIssuingCard = status.cards.any { it.state == TangemPayCardState.Issuing }

        val isFirstCardIssuing = status.cards.isEmpty() &&
            (status.isPaymentAccountIssuing || status.tariffPlan?.isAwaitingDeposit == true)

        val issueCardNotification = status.cards.resolveProgressBanner()
            ?: CardsProgressBannerUM.Issuing.takeIf { isFirstCardIssuing }

        return TangemPayDetailsBalanceBlockState.CardsBlockState(
            cards = status.cards
                .map { cardItem ->
                    val isAwaitingActivation = cardItem.state.isAwaitingActivation
                    TangemPayDetailsBalanceBlockState.Card(
                        id = cardItem.id,
                        lastDigits = if (isAwaitingActivation) "" else cardItem.lastDigits,
                        imageUrl = if (isAwaitingActivation) null else cardItem.thumbnailUrl,
                        cardType = cardItem.cardType,
                        onClick = { intents.onCardClick(cardItem.id) },
                        isEnabled = status.error == null,
                        isFrozen = cardItem.isFrozen && !isAwaitingActivation,
                        state = cardItem.state.toUiState(),
                    )
                }
                .ifEmpty { listOfNotNull(issuingPlaceholderCard().takeIf { isFirstCardIssuing }) }
                .toImmutableList(),
            onAddCardClick = { intents.onAddCardClick(status.tariffPlan) },
            isAddCardEnabled = status.isFresh && !hasIssuingCard && !isFirstCardIssuing,
            progressBanner = issueCardNotification.takeIf { type ->
                tiersNotificationType != TangemPayTiersBannerType.TopUpForTierUpgrade ||
                    type != CardsProgressBannerUM.Issuing
            },
            isCardRemovalAnimated = isCardRemovalAnimated,
        )
    }

    private fun createBankTransferOnrampBanner(virtualAccount: VirtualAccountOnramp?): MessageBannerUM? {
        return when (virtualAccount) {
            VirtualAccountOnramp.Processing -> MessageBannerUM(
                state = notificationFactory.createBankTransferOnrampCreatingBannerState(),
            )
            VirtualAccountOnramp.Failed -> MessageBannerUM(
                state = notificationFactory.createBankTransferOnrampFailedBannerState(),
                onClose = intents::onBankTransferOnrampFailedBannerDismissed,
            )
            VirtualAccountOnramp.Eligible,
            is VirtualAccountOnramp.Available,
            null,
            -> null
        }
    }

    /**
     * Balance block for an account-bearing status. A `null` [fiatBalance] means the account is operational but
     * its balances are unavailable: render the placeholder [TangemPayDetailsBalanceBlockState.Error] instead of
     * a fabricated zero and keep the money actions out of reach.
     */
    private fun getBalanceBlockState(
        fiatBalance: PaymentAccountStatusValue.FiatBalance?,
        cardsBlockState: TangemPayDetailsBalanceBlockState.CardsBlockState?,
        isMuted: Boolean,
        isAddFundsEnabled: Boolean,
        isWithdrawEnabled: Boolean,
        isInactive: Boolean,
    ): TangemPayDetailsBalanceBlockState {
        if (fiatBalance == null) {
            return TangemPayDetailsBalanceBlockState.Error(
                actionButtons = getActionButtonsConfig(isAddFundsEnabled = false, isWithdrawEnabled = false),
                cardsBlockState = cardsBlockState,
                isInactive = isInactive,
            )
        }
        return TangemPayDetailsBalanceBlockState.Content(
            isBalanceFlickering = false,
            fiatBalance = getFiatBalanceText(fiatBalance),
            isMuted = isMuted,
            isNegative = fiatBalance.availableBalance.signum() < 0,
            isInactive = isInactive,
            actionButtons = getActionButtonsConfig(
                isAddFundsEnabled = isAddFundsEnabled,
                isWithdrawEnabled = isWithdrawEnabled,
            ),
            cardsBlockState = cardsBlockState,
        )
    }

    private fun List<TangemPayCard>.resolveProgressBanner(): CardsProgressBannerUM? {
        val deliveringCards = filter { it.state == TangemPayCardState.Delivering }
        return when {
            any { it.state == TangemPayCardState.Reissuing } -> CardsProgressBannerUM.Reissuing
            any { it.state == TangemPayCardState.Issuing } -> CardsProgressBannerUM.Issuing
            any { it.state == TangemPayCardState.Activating } -> CardsProgressBannerUM.Activating
            deliveringCards.size == 1 -> {
                val card = deliveringCards.first()
                if (isPlasticOnItsWayEnabled && card.isPlaceholder) {
                    CardsProgressBannerUM.PlasticIssuing
                } else {
                    CardsProgressBannerUM.Delivering(
                        onActivateClick = { intents.onActivateCardClick(card.id) }.takeUnless { card.isPlaceholder },
                        isGotCardButton = isPlasticOnItsWayEnabled,
                    )
                }
            }
            deliveringCards.size > 1 -> CardsProgressBannerUM.DeliveringMultiple
            else -> null
        }
    }

    fun getDeactivatedState(status: PaymentAccountStatusValue.Deactivated): TangemPayDetailsUM {
        val balance = status.balance
        val hasWithdrawableBalance = status.hasWithdrawableAmount
        val accountDeactivatedBanner = notificationFactory.createAccountDeactivatedBannerState()
        val fiatBalance = balance?.fiatBalance
        return TangemPayDetailsUM(
            topBarConfig = TangemPayDetailsTopBarConfig(
                onBackClick = onBack,
                onOpenMenu = onOpenMenu,
                items = getDeactivatedMenuItems(),
                subtitle = subtitle,
                menu = getDeactivatedMenu(),
            ),
            pullToRefreshConfig = PullToRefreshConfig(
                isRefreshing = false,
                onRefresh = intents::onRefreshSwipe,
            ),
            balanceBlockState = getBalanceBlockState(
                fiatBalance = fiatBalance,
                cardsBlockState = null,
                isMuted = status.source != StatusSource.ACTUAL,
                isAddFundsEnabled = status.canAddFunds,
                isWithdrawEnabled = hasWithdrawableBalance,
                isInactive = false,
            ),
            isBalanceHidden = false,
            messageBanner = MessageBannerUM(state = accountDeactivatedBanner),
            cashbackBlockState = null,
        )
    }

    fun getCardIssueFailedState(
        status: PaymentAccountStatusValue.Error.CardIssueFailed,
        isBannerDismissed: Boolean,
    ): TangemPayDetailsUM {
        val tariffPlan = status.tariffPlan
        val fiatBalance = status.balance?.fiatBalance ?: zeroBalanceOf(tariffPlan)
        return TangemPayDetailsUM(
            topBarConfig = TangemPayDetailsTopBarConfig(
                onBackClick = onBack,
                onOpenMenu = onOpenMenu,
                items = getTopBarMenuItems(tariffPlan = tariffPlan),
                subtitle = subtitle,
                menu = getTopBarMenu(tariffPlan = tariffPlan),
            ),
            pullToRefreshConfig = PullToRefreshConfig(
                isRefreshing = false,
                onRefresh = intents::onRefreshSwipe,
            ),
            balanceBlockState = TangemPayDetailsBalanceBlockState.Content(
                actionButtons = getActionButtonsConfig(
                    isAddFundsEnabled = status.canAddFunds,
                    isWithdrawEnabled = false,
                ),
                cardsBlockState = TangemPayDetailsBalanceBlockState.CardsBlockState(
                    cards = persistentListOf(),
                    onAddCardClick = { intents.onAddCardClick(tariffPlan) },
                    isAddCardEnabled = true,
                ),
                fiatBalance = getFiatBalanceText(fiatBalance),
                isNegative = fiatBalance.availableBalance.signum() < 0,
                isInactive = false,
                isBalanceFlickering = false,
            ),
            isBalanceHidden = false,
            messageBanner = MessageBannerUM(
                state = notificationFactory.createCardIssueFailedBannerState(),
                onClose = intents::onCardIssueFailedBannerDismissed,
            ).takeUnless { isBannerDismissed },
            cashbackBlockState = null,
        )
    }

    private fun issuingPlaceholderCard() = TangemPayDetailsBalanceBlockState.Card(
        id = ISSUING_PLACEHOLDER_CARD_ID,
        lastDigits = "",
        imageUrl = null,
        cardType = TangemPayCardType.UNDEFINED,
        onClick = {},
        isEnabled = false,
        isFrozen = false,
        state = TangemPayCardUiState.InProgress,
    )

    private fun zeroBalanceOf(tariffPlan: TangemPayTariffPlanState?) = PaymentAccountStatusValue.FiatBalance(
        availableBalance = BigDecimal.ZERO,
        currency = tariffPlan?.tariff?.plan?.feeCurrencyOrDefault(FALLBACK_FIAT_CURRENCY)
            ?: FALLBACK_FIAT_CURRENCY,
    )

    private fun getTopBarMenu(tariffPlan: TangemPayTariffPlanState?): TangemMenu.UiState? {
        if (!isDsMenuEnabled) return null
        return TangemMenu.UiState(
            entries = listOfNotNull(
                tariffPlan?.let { plan -> PayMenuItems.currentPlan(plan) { intents.onClickCurrentPlan(plan) } },
                PayMenuItems.support(intents::onContactSupportClicked),
            ).toPersistentList(),
        )
    }

    private fun getDeactivatedMenu(): TangemMenu.UiState? {
        if (!isDsMenuEnabled) return null
        return TangemMenu.UiState(
            entries = persistentListOf(
                PayMenuItems.support(intents::onContactSupportClicked),
                TangemMenu.UiState.Divider(),
                TangemMenu.UiState.Item(
                    label = resourceReference(R.string.tangempay_remove_account),
                    onClick = intents::onRemoveAccount,
                    iconStart = Icons.ic_trash_bin_20,
                    variant = TangemMenu.ItemVariant.Error,
                ),
            ),
        )
    }

    private fun getDeactivatedMenuItems(): ImmutableList<TangemPayDropDownItemUM> {
        return buildList {
            add(
                TangemPayDropDownItemUM(
                    title = resourceReference(R.string.tangempay_pay_support),
                    onClick = intents::onContactSupportClicked,
                    icon = TangemIconUM.Icon(
                        iconRes = R.drawable.ic_mail_20,
                        tintReference = { TangemTheme.colors3.icon.primary },
                    ),
                ),
            )
            add(
                TangemPayDropDownItemUM(
                    title = resourceReference(R.string.tangempay_remove_account),
                    onClick = intents::onRemoveAccount,
                    icon = TangemIconUM.Icon(
                        iconRes = CoreUiR.drawable.ic_trash_24,
                        tintReference = { TangemTheme.colors3.icon.status.error },
                    ),
                    titleColor = { TangemTheme.colors3.text.status.error },
                ),
            )
        }.toImmutableList()
    }

    private fun getTopBarMenuItems(tariffPlan: TangemPayTariffPlanState?): ImmutableList<TangemPayDropDownItemUM> {
        return buildList {
            if (tariffPlan != null) {
                val isPlanChanging = tariffPlan.isPlanTransitioningState
                val iconRes = if (isPlanChanging) {
                    CoreUiR.drawable.ic_arrow_refresh_20
                } else {
                    CoreUiR.drawable.ic_information_24
                }
                add(
                    TangemPayDropDownItemUM(
                        title = resourceReference(R.string.tangempay_current_plan_title),
                        onClick = { intents.onClickCurrentPlan(tariffPlan) },
                        icon = TangemIconUM.Icon(
                            iconRes = iconRes,
                            tintReference = { TangemTheme.colors3.icon.primary },
                        ),
                        iconRes = iconRes,
                        subtitle = if (isPlanChanging) {
                            resourceReference(R.string.tangempay_changing_plan)
                        } else {
                            stringReference(tariffPlan.tariff.plan.name)
                        },
                    ),
                )
            }
            add(
                TangemPayDropDownItemUM(
                    title = resourceReference(R.string.tangempay_pay_support),
                    onClick = intents::onContactSupportClicked,
                    icon = TangemIconUM.Icon(
                        iconRes = R.drawable.ic_mail_20,
                        tintReference = { TangemTheme.colors3.icon.primary },
                    ),
                ),
            )
        }.toImmutableList()
    }

    fun getActionButtonsConfig(
        isAddFundsEnabled: Boolean,
        isWithdrawEnabled: Boolean,
    ): ImmutableList<TangemPayActionButtonUM> {
        return persistentListOf(
            TangemPayActionButtonUM(
                action = TangemPayAction.AddFunds,
                text = resourceReference(id = R.string.tangempay_card_details_add_funds),
                icon = TangemIconUM.Icon(imageVector = Icons.ic_arrow_down_24),
                onClick = intents::onClickAddFunds,
                isEnabled = isAddFundsEnabled,
            ),
            TangemPayActionButtonUM(
                action = TangemPayAction.Withdraw,
                text = resourceReference(id = R.string.tangempay_card_details_withdraw),
                icon = TangemIconUM.Icon(imageVector = Icons.ic_arrow_up_24),
                onClick = intents::onClickWithdraw,
                isEnabled = isWithdrawEnabled,
            ),
        )
    }

    private companion object {
        const val FALLBACK_FIAT_CURRENCY = "USD"
        const val ISSUING_PLACEHOLDER_CARD_ID = "issuing_placeholder"
    }
}

internal fun getFiatBalanceText(fiatBalance: PaymentAccountStatusValue.FiatBalance): TextReference {
    val currency = Currency.getInstance(fiatBalance.currency)
    return fiatBalance.availableBalance.formatStyled {
        fiat(
            fiatCurrencyCode = currency.currencyCode,
            fiatCurrencySymbol = currency.symbol,
            spanStyleReference = { TangemTheme.typography3.heading.medium.toSpanStyle() },
        )
    }
}