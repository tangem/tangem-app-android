package com.tangem.features.tangempay.account

import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.domain.models.tangempay.TangemPayImage
import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_clock_20
import com.tangem.core.ui.res.generated.icons.ic_error_20
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.core.ui.res.generated.icons.ic_mail_20
import com.tangem.core.ui.res.generated.icons.ic_trash_bin_20
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.PaymentNetworkStatus
import com.tangem.domain.models.account.TangemPayTariffPlanState
import com.tangem.domain.models.account.VirtualAccountOnramp
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.features.tangempay.addFundsButton
import com.tangem.features.tangempay.awaitingDepositOrder
import com.tangem.features.tangempay.customerTariffPlan
import com.tangem.features.tangempay.recurringFee
import com.tangem.features.tangempay.tariffPlan
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.tangemPayCard
import com.tangem.features.tangempay.tariffPlanState
import com.tangem.features.tangempay.withdrawButton
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import kotlin.reflect.KClass

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayDetailsStateFactoryTest {

    private val intents: TangemPayDetailIntents = mockk(relaxed = true)

    private val activeUnfrozenCard = tangemPayCard()

    private val availableNetwork: PaymentNetworkStatus.Available = mockk(relaxed = true)

    private val notIssuedNetwork: PaymentNetworkStatus.NotIssued = mockk(relaxed = true)

    private val factory = TangemPayDetailsStateFactory(
        onBack = {},
        onOpenMenu = {},
        intents = intents,
        isColdWallet = true,
        isCardRemovalAnimated = false,
        isDsMenuEnabled = false,
    )

    private val dsMenuFactory = TangemPayDetailsStateFactory(
        onBack = {},
        onOpenMenu = {},
        intents = intents,
        isColdWallet = true,
        isCardRemovalAnimated = false,
        isDsMenuEnabled = true,
    )

    private val plasticOnItsWayFactory = TangemPayDetailsStateFactory(
        onBack = {},
        onOpenMenu = {},
        intents = intents,
        isColdWallet = true,
        isCardRemovalAnimated = false,
        isDsMenuEnabled = false,
        isPlasticOnItsWayEnabled = true,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(intents, availableNetwork, notIssuedNetwork)
    }

    @Test
    fun `GIVEN banking details being created WHEN getLoadedState THEN creating banner shown`() {
        // Arrange
        val status = loadedStatus(virtualAccount = VirtualAccountOnramp.Processing)

        // Act
        val banner = factory.getLoadedState(status).bankTransferOnrampBanner

        // Assert
        val state = requireNotNull(banner).state
        val iconEnd = state.iconEnd as TangemIconUM.Icon
        assertThat(state.copy(iconEnd = iconEnd.copy(tint = null))).isEqualTo(
            TangemMessageBanner.State(
                title = resourceReference(R.string.tangempay_bank_transfer_creating_title),
                shouldShowGlowRing = false,
                description = resourceReference(R.string.tangempay_bank_transfer_creating_description),
                iconEnd = TangemIconUM.Icon(imageVector = Icons.ic_clock_20),
            ),
        )
        assertThat(banner.onClose).isNull()
    }

    @Test
    fun `GIVEN banking details creation failed WHEN getLoadedState THEN closable failed banner shown`() {
        // Arrange
        val status = loadedStatus(virtualAccount = VirtualAccountOnramp.Failed)

        // Act
        val banner = factory.getLoadedState(status).bankTransferOnrampBanner

        // Assert
        val state = requireNotNull(banner).state
        val iconStart = state.iconStart as TangemIconUM.Icon
        assertThat(state.copy(iconStart = iconStart.copy(tint = null))).isEqualTo(
            TangemMessageBanner.State(
                title = resourceReference(R.string.tangempay_va_banner_failed_title),
                variant = TangemMessageBanner.Variant.Error,
                shouldShowGlowRing = false,
                description = resourceReference(R.string.tangempay_va_banner_failed_description),
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_error_20),
            ),
        )
        requireNotNull(banner.onClose).invoke()
        verify(exactly = 1) { intents.onBankTransferOnrampFailedBannerDismissed() }
    }

    @Test
    fun `GIVEN Loaded with flag WHEN getLoadedState THEN kycAdditionalInfoBanner is set`() {
        // Arrange
        val status = loadedStatus(isKycAdditionalInfoRequired = true)

        // Act
        val banner = factory.getLoadedState(status).kycAdditionalInfoBanner

        // Assert
        val state = requireNotNull(banner).state
        assertThat(state.title).isEqualTo(resourceReference(R.string.tangempay_kyc_additional_info_title))
        assertThat(banner.onClose).isNull()
    }

    @Test
    fun `GIVEN Loaded with flag while payment account issuing WHEN getLoadedState THEN kycAdditionalInfoBanner is null`() {
        // Arrange
        val status = loadedStatus(isKycAdditionalInfoRequired = true, isPaymentAccountIssuing = true)

        // Act
        val actual = factory.getLoadedState(status).kycAdditionalInfoBanner

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN Loaded without flag WHEN getLoadedState THEN kycAdditionalInfoBanner is null and other banners unchanged`() {
        // Arrange
        val withFlag = factory.getLoadedState(loadedStatus(isKycAdditionalInfoRequired = true))

        // Act
        val withoutFlag = factory.getLoadedState(loadedStatus(isKycAdditionalInfoRequired = false))

        // Assert
        assertThat(withoutFlag.kycAdditionalInfoBanner).isNull()
        assertThat(withoutFlag.messageBanner).isEqualTo(withFlag.messageBanner)
        assertThat(withoutFlag.bankTransferOnrampBanner).isEqualTo(withFlag.bankTransferOnrampBanner)
    }

    @ParameterizedTest
    @MethodSource("provideHiddenBankTransferOnrampBannerCases")
    fun `GIVEN no banking details creation WHEN getLoadedState THEN creating banner hidden`(
        case: HiddenBankTransferOnrampBannerCase,
    ) {
        // Arrange
        val status = loadedStatus(virtualAccount = case.virtualAccount)

        // Act
        val banner = factory.getLoadedState(status).bankTransferOnrampBanner

        // Assert
        assertThat(banner).isNull()
    }

    @Test
    fun `GIVEN any status WHEN building any state THEN top bar subtitle is Multinetwork`() {
        // Arrange
        val status = loadedStatus(statusSource = StatusSource.ACTUAL, statusError = null)
        val expected = resourceReference(R.string.tangempay_multinetwork)

        // Act
        val loadingSubtitle = factory.getLoadingState().topBarConfig.subtitle
        val loadedSubtitle = factory.getLoadedState(status).topBarConfig.subtitle

        // Assert
        assertThat(loadingSubtitle).isEqualTo(expected)
        assertThat(loadedSubtitle).isEqualTo(expected)
    }

    @ParameterizedTest
    @MethodSource("provideButtonStateCases")
    fun `GIVEN status source WHEN getLoadedState THEN action buttons gated by freshness but card tile only by error`(
        case: ButtonStateCase,
    ) {
        // Arrange
        val status = loadedStatus(statusSource = case.source, statusError = case.error)

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        val actionButtonsEnabled = state.balanceBlockState.actionButtons.map { it.isEnabled }
        assertThat(actionButtonsEnabled).containsExactly(case.expectedEnabled, case.expectedEnabled)
        assertThat(state.balanceBlockState.cardsBlockState?.isAddCardEnabled).isEqualTo(case.expectedEnabled)
        // The card tile is intentionally NOT source-gated: it stays clickable on stale data as long as
        // there is no error, so the user can still view the card details offline (which self-gate actions).
        assertThat(state.balanceBlockState.cardsBlockState?.cards?.single()?.isEnabled)
            .isEqualTo(case.expectedCardEnabled)
    }

    @Test
    fun `GIVEN actual status with only frozen card WHEN getLoadedState THEN action buttons enabled`() {
        // Arrange
        val frozenCard = activeUnfrozenCard.copy(frozenState = TangemPayCardFrozenState.Frozen)
        val status = loadedStatus(
            statusSource = StatusSource.ACTUAL,
            statusError = null,
            statusCards = listOf(frozenCard),
        )

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        assertThat(state.balanceBlockState.actionButtons.map { it.isEnabled }).containsExactly(true, true)
        assertThat(state.balanceBlockState.cardsBlockState?.isAddCardEnabled).isTrue()
    }

    @Test
    fun `GIVEN actual status with issuing card WHEN getLoadedState THEN add card disabled`() {
        // Arrange
        val issuingCard = activeUnfrozenCard.copy(state = TangemPayCardState.Issuing)
        val status = loadedStatus(
            statusSource = StatusSource.ACTUAL,
            statusError = null,
            statusCards = listOf(activeUnfrozenCard, issuingCard),
        )

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        assertThat(state.balanceBlockState.cardsBlockState?.isAddCardEnabled).isFalse()
    }

    @Test
    fun `GIVEN no cards and plan awaiting deposit WHEN getLoadedState THEN ghost card shown and add card disabled`() {
        // Arrange
        val status = loadedStatus(
            statusCards = emptyList(),
            statusTariffPlan = tariffPlanState(order = awaitingDepositOrder()),
        )

        val noOpClick = {}

        // Act
        val cardsBlockState = factory.getLoadedState(status).balanceBlockState.cardsBlockState

        // Assert
        assertThat(cardsBlockState?.cards?.map { it.copy(onClick = noOpClick) }).containsExactly(
            TangemPayDetailsBalanceBlockState.Card(
                id = "issuing_placeholder",
                lastDigits = "",
                imageUrl = null,
                cardType = TangemPayCardType.UNDEFINED,
                onClick = noOpClick,
                isEnabled = false,
                isFrozen = false,
                state = TangemPayCardUiState.InProgress,
            ),
        )
        assertThat(cardsBlockState?.isAddCardEnabled).isFalse()
    }

    @Test
    fun `GIVEN no cards and payment account issuing WHEN getLoadedState THEN ghost card, issuing banner and add card disabled`() {
        // Arrange
        val status = loadedStatus(
            statusCards = emptyList(),
            statusTariffPlan = tariffPlanState(),
            isPaymentAccountIssuing = true,
        )

        val noOpClick = {}

        // Act
        val cardsBlockState = factory.getLoadedState(status).balanceBlockState.cardsBlockState

        // Assert
        assertThat(cardsBlockState?.cards?.map { it.copy(onClick = noOpClick) }).containsExactly(
            TangemPayDetailsBalanceBlockState.Card(
                id = "issuing_placeholder",
                lastDigits = "",
                imageUrl = null,
                cardType = TangemPayCardType.UNDEFINED,
                onClick = noOpClick,
                isEnabled = false,
                isFrozen = false,
                state = TangemPayCardUiState.InProgress,
            ),
        )
        assertThat(cardsBlockState?.progressBanner).isEqualTo(CardsProgressBannerUM.Issuing)
        assertThat(cardsBlockState?.isAddCardEnabled).isFalse()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN card removal animation flag WHEN getLoadedState THEN cards block carries the flag`(
        isCardRemovalAnimated: Boolean,
    ) {
        // Arrange
        val animatedFactory = TangemPayDetailsStateFactory(
            onBack = {},
            onOpenMenu = {},
            intents = intents,
            isColdWallet = true,
            isCardRemovalAnimated = isCardRemovalAnimated,
            isDsMenuEnabled = false,
        )

        // Act
        val cardsBlockState = animatedFactory.getLoadedState(loadedStatus()).balanceBlockState.cardsBlockState

        // Assert
        assertThat(cardsBlockState?.isCardRemovalAnimated).isEqualTo(isCardRemovalAnimated)
    }

    @Test
    fun `GIVEN several cards WHEN getLoadedState THEN each tile is keyed by its card id`() {
        // Arrange
        val status = loadedStatus(
            statusCards = listOf(activeUnfrozenCard, tangemPayCard(id = "card_2", lastDigits = "5678")),
        )

        // Act
        val cards = factory.getLoadedState(status).balanceBlockState.cardsBlockState?.cards

        // Assert
        assertThat(cards?.map { it.id }).containsExactly(activeUnfrozenCard.id, "card_2").inOrder()
    }

    @Test
    fun `GIVEN no cards and no plan transition WHEN getLoadedState THEN no ghost card and add card enabled`() {
        // Arrange
        val status = loadedStatus(statusCards = emptyList(), statusTariffPlan = tariffPlanState())

        // Act
        val cardsBlockState = factory.getLoadedState(status).balanceBlockState.cardsBlockState

        // Assert
        assertThat(cardsBlockState?.cards).isEmpty()
        assertThat(cardsBlockState?.isAddCardEnabled).isTrue()
    }

    @Test
    fun `GIVEN active card and plan awaiting deposit WHEN getLoadedState THEN no ghost card and add card enabled`() {
        // Arrange
        val status = loadedStatus(
            statusCards = listOf(activeUnfrozenCard),
            statusTariffPlan = tariffPlanState(order = awaitingDepositOrder()),
        )

        // Act
        val cardsBlockState = factory.getLoadedState(status).balanceBlockState.cardsBlockState

        // Assert
        assertThat(cardsBlockState?.cards?.map { it.state }).containsExactly(TangemPayCardUiState.Active)
        assertThat(cardsBlockState?.isAddCardEnabled).isTrue()
    }

    @ParameterizedTest
    @MethodSource("provideBalanceCases")
    fun `GIVEN fresh status WHEN getLoadedState THEN withdraw gated by balance but add funds enabled`(
        case: BalanceCase,
    ) {
        // Arrange
        val status = loadedStatus(availableForWithdrawal = case.availableForWithdrawal)

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        assertThat(state.addFundsButton.isEnabled).isTrue()
        assertThat(state.withdrawButton.isEnabled).isEqualTo(case.expectedWithdrawEnabled)
    }

    @ParameterizedTest
    @MethodSource("provideAddFundsCases")
    fun `GIVEN networks WHEN getLoadedState THEN add funds gated by an available network`(case: AddFundsCase) {
        // Arrange
        val status = loadedStatus(
            statusBalance = balance(availableBalance = BigDecimal.TEN),
            statusNetworks = case.networks.map { isAvailable ->
                if (isAvailable) availableNetwork else notIssuedNetwork
            },
        )

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        assertThat(state.addFundsButton.isEnabled).isEqualTo(case.expectedAddFundsEnabled)
        assertThat(state.withdrawButton.isEnabled).isTrue()
    }

    @ParameterizedTest
    @MethodSource("provideWithdrawSourceCases")
    fun `GIVEN deposit address presence WHEN getLoadedState THEN withdraw follows the matching balance`(
        case: WithdrawSourceCase,
    ) {
        // Arrange
        val status = loadedStatus(
            availableForWithdrawal = case.availableForWithdrawal,
            statusBalance = balance(availableBalance = case.fiatBalance),
            statusNetworks = listOf(if (case.hasDepositAddress) availableNetwork else notIssuedNetwork),
        )

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        assertThat(state.withdrawButton.isEnabled).isEqualTo(case.expectedWithdrawEnabled)
    }

    @ParameterizedTest
    @MethodSource("deactivatedButtonCases")
    fun `GIVEN deactivated status WHEN getDeactivatedState THEN add funds gated by networks and withdraw by balance`(
        case: DeactivatedButtonsCase,
    ) {
        // Arrange
        val status = deactivatedStatus(
            availableForWithdrawal = case.availableForWithdrawal,
            statusBalance = balance(availableBalance = case.fiatBalance),
            statusNetworks = case.networks,
        )

        // Act
        val state = factory.getDeactivatedState(status)

        // Assert
        assertThat(state.addFundsButton.isEnabled).isEqualTo(case.expectedAddFundsEnabled)
        assertThat(state.withdrawButton.isEnabled).isEqualTo(case.expectedWithdrawEnabled)
    }

    @ParameterizedTest
    @MethodSource("deactivatedWithoutIssuedNetworkCases")
    fun `GIVEN deactivated without an issued network WHEN getDeactivatedState THEN add funds disabled`(
        case: NetworksCase,
    ) {
        // Arrange
        val status = deactivatedStatus(availableForWithdrawal = BigDecimal.ZERO, statusNetworks = case.networks)

        // Act
        val state = factory.getDeactivatedState(status)

        // Assert
        assertThat(state.addFundsButton.isEnabled).isFalse()
    }

    @Test
    fun `GIVEN plan transition in progress WHEN getLoadedState THEN current plan menu item stays clickable`() {
        // Arrange
        val planState = tariffPlanState(order = awaitingDepositOrder())
        val status = loadedStatus(statusTariffPlan = planState)

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        val currentPlanItem = state.topBarConfig.items.first()
        assertThat(currentPlanItem.title).isEqualTo(resourceReference(R.string.tangempay_current_plan_title))
        assertThat(currentPlanItem.isEnabled).isTrue()
        assertThat(currentPlanItem.subtitle).isEqualTo(resourceReference(R.string.tangempay_changing_plan))
        currentPlanItem.onClick()
        verify(exactly = 1) { intents.onClickCurrentPlan(planState) }
    }

    @Test
    fun `GIVEN no plan transition WHEN getLoadedState THEN current plan menu item shows plan name`() {
        // Arrange
        val planState = tariffPlanState()
        val status = loadedStatus(statusTariffPlan = planState)

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        val currentPlanItem = state.topBarConfig.items.first()
        assertThat(currentPlanItem.isEnabled).isTrue()
        assertThat(currentPlanItem.subtitle).isEqualTo(stringReference(planState.tariff.plan.name))
    }

    @Test
    fun `GIVEN ds menu enabled WHEN getLoadedState THEN menu has change plan and support`() {
        // Arrange
        val planState = tariffPlanState()

        // Act
        val menu = dsMenuFactory.getLoadedState(loadedStatus(statusTariffPlan = planState)).topBarConfig.menu

        // Assert
        assertThat(menu?.withoutClicks()).isEqualTo(
            menuOf(
                DS_CHANGE_PLAN_ITEM.copy(description = planMenuSubtitle(planState)),
                DS_SUPPORT_ITEM,
            ),
        )
    }

    @Test
    fun `GIVEN ds menu enabled and plan transition WHEN getLoadedState THEN change plan shows changing plan`() {
        // Arrange
        val planState = tariffPlanState(order = awaitingDepositOrder())

        // Act
        val menu = dsMenuFactory.getLoadedState(loadedStatus(statusTariffPlan = planState)).topBarConfig.menu

        // Assert
        assertThat(menu?.withoutClicks()).isEqualTo(
            menuOf(
                DS_CHANGE_PLAN_ITEM.copy(
                    description = resourceReference(R.string.tangempay_changing_plan),
                    iconStart = Icons.ic_arrow_refresh_20,
                ),
                DS_SUPPORT_ITEM,
            ),
        )
    }

    @Test
    fun `GIVEN ds menu enabled WHEN getDeactivatedState THEN remove account goes red in its own section`() {
        // Act
        val menu = dsMenuFactory.getDeactivatedState(deactivatedStatus(availableForWithdrawal = BigDecimal.ZERO))
            .topBarConfig.menu

        // Assert
        assertThat(menu?.withoutClicks()).isEqualTo(
            menuOf(
                DS_SUPPORT_ITEM,
                TangemMenu.UiState.Divider(),
                TangemMenu.UiState.Item(
                    label = resourceReference(R.string.tangempay_remove_account),
                    onClick = NO_OP_CLICK,
                    iconStart = Icons.ic_trash_bin_20,
                    variant = TangemMenu.ItemVariant.Error,
                ),
            ),
        )
    }

    @Test
    fun `GIVEN ds menu enabled WHEN loading THEN menu has only support`() {
        // Act
        val menu = dsMenuFactory.getLoadingState().topBarConfig.menu

        // Assert
        assertThat(menu?.withoutClicks()).isEqualTo(menuOf(DS_SUPPORT_ITEM))
    }

    @Test
    fun `GIVEN ds menu disabled WHEN building states THEN menu is absent`() {
        // Act
        val menus = listOf(
            factory.getLoadingState(),
            factory.getLoadedState(loadedStatus(statusTariffPlan = tariffPlanState())),
            factory.getDeactivatedState(deactivatedStatus(availableForWithdrawal = BigDecimal.ZERO)),
            factory.getCardIssueFailedState(cardIssueFailedStatus(planState = tariffPlanState()), false),
        ).map { it.topBarConfig.menu }

        // Assert
        assertThat(menus).containsExactly(null, null, null, null)
    }

    @Test
    fun `GIVEN ds menu enabled WHEN menu items clicked THEN matching intents called`() {
        // Arrange
        val planState = tariffPlanState()
        val loadedMenu = dsMenuFactory.getLoadedState(loadedStatus(statusTariffPlan = planState)).topBarConfig.menu
        val deactivatedMenu = dsMenuFactory
            .getDeactivatedState(deactivatedStatus(availableForWithdrawal = BigDecimal.ZERO))
            .topBarConfig.menu

        // Act
        (loadedMenu?.entries.orEmpty() + deactivatedMenu?.entries.orEmpty())
            .filterIsInstance<TangemMenu.UiState.Item>()
            .forEach { it.onClick() }

        // Assert
        verify(exactly = 1) { intents.onClickCurrentPlan(planState) }
        verify(exactly = 2) { intents.onContactSupportClicked() }
        verify(exactly = 1) { intents.onRemoveAccount() }
    }

    private fun planMenuSubtitle(plan: TangemPayTariffPlanState): TextReference =
        resourceReference(R.string.tangempay_plan_menu_subtitle, wrappedList(plan.tariff.plan.name))

    private fun menuOf(vararg entries: TangemMenu.UiState.Entry) = TangemMenu.UiState(entries = persistentListOf(*entries))

    private fun TangemMenu.UiState.withoutClicks(): TangemMenu.UiState = copy(
        entries = entries.map { if (it is TangemMenu.UiState.Item) it.copy(onClick = NO_OP_CLICK) else it }
            .toPersistentList(),
    )

    @Test
    fun `GIVEN card issue failed WHEN getCardIssueFailedState THEN error banner and add card element are shown`() {
        // Arrange
        val status = cardIssueFailedStatus(planState = tariffPlanState())

        // Act
        val state = factory.getCardIssueFailedState(status, isBannerDismissed = false)

        // Assert
        val banner = state.messageBanner
        assertThat(banner?.state?.title).isEqualTo(resourceReference(R.string.tangempay_failed_to_issue_card))
        assertThat(banner?.state?.variant).isEqualTo(TangemMessageBanner.Variant.Error)
        assertThat(banner?.state?.secondaryButton?.text)
            .isEqualTo(resourceReference(R.string.common_contact_support))
        banner?.onClose?.invoke()
        banner?.state?.secondaryButton?.onClick?.invoke()
        verify(exactly = 1) { intents.onCardIssueFailedBannerDismissed() }
        verify(exactly = 1) { intents.onCardIssueFailedSupportClick() }
        assertThat(state.balanceBlockState.cardsBlockState?.cards).isEmpty()
        assertThat(state.balanceBlockState.cardsBlockState?.isAddCardEnabled).isTrue()
        assertThat(state.addFundsButton.isEnabled).isFalse()
        assertThat(state.withdrawButton.isEnabled).isFalse()
    }

    @Test
    fun `GIVEN card issue failed WHEN getCardIssueFailedState THEN zero balance in the plan currency is shown`() {
        // Arrange
        val eurPlan = tariffPlanState(
            tariff = customerTariffPlan(plan = tariffPlan(fees = listOf(recurringFee(currency = "EUR")))),
        )
        val status = cardIssueFailedStatus(planState = eurPlan)

        // Act
        val balanceBlock = factory.getCardIssueFailedState(status, isBannerDismissed = false).balanceBlockState

        // Assert
        assertThat(balanceBlock).isInstanceOf(TangemPayDetailsBalanceBlockState.Content::class.java)
        val content = balanceBlock as TangemPayDetailsBalanceBlockState.Content
        assertThat(content.fiatBalance).isEqualTo(zeroBalanceText(currency = "EUR"))
    }

    @Test
    fun `GIVEN card issue failed without a plan WHEN getCardIssueFailedState THEN zero balance falls back to USD`() {
        // Arrange
        val status = cardIssueFailedStatus(planState = null)

        // Act
        val balanceBlock = factory.getCardIssueFailedState(status, isBannerDismissed = false).balanceBlockState

        // Assert
        assertThat((balanceBlock as TangemPayDetailsBalanceBlockState.Content).fiatBalance)
            .isEqualTo(zeroBalanceText(currency = "USD"))
    }

    private fun zeroBalanceText(currency: String) = getFiatBalanceText(
        PaymentAccountStatusValue.FiatBalance(availableBalance = BigDecimal.ZERO, currency = currency),
    )

    @Test
    fun `GIVEN card issue failed without issued networks WHEN getCardIssueFailedState THEN add funds is disabled`() {
        // Arrange
        val status = cardIssueFailedStatus(planState = tariffPlanState(), statusBalance = balance())

        // Act
        val state = factory.getCardIssueFailedState(status, isBannerDismissed = false)

        // Assert
        assertThat(state.addFundsButton.isEnabled).isFalse()
        assertThat(state.withdrawButton.isEnabled).isFalse()
    }

    @Test
    fun `GIVEN card issue failed with an issued network and no balance WHEN getCardIssueFailedState THEN add funds is enabled`() {
        // Arrange
        val status = cardIssueFailedStatus(
            planState = tariffPlanState(),
            statusBalance = null,
            statusNetworks = listOf(availableNetwork),
        )

        // Act
        val state = factory.getCardIssueFailedState(status, isBannerDismissed = false)

        // Assert
        assertThat(state.addFundsButton.isEnabled).isTrue()
    }

    @Test
    fun `GIVEN dismissed banner WHEN getCardIssueFailedState THEN the banner is hidden`() {
        // Arrange
        val status = cardIssueFailedStatus(planState = tariffPlanState())

        // Act
        val state = factory.getCardIssueFailedState(status, isBannerDismissed = true)

        // Assert
        assertThat(state.messageBanner).isNull()
    }

    @Test
    fun `GIVEN card issue failed with a plan WHEN getCardIssueFailedState THEN current plan menu item is present`() {
        // Arrange
        val planState = tariffPlanState()
        val status = cardIssueFailedStatus(planState = planState)

        // Act
        val state = factory.getCardIssueFailedState(status, isBannerDismissed = false)

        // Assert
        val currentPlanItem = state.topBarConfig.items.first()
        assertThat(currentPlanItem.title).isEqualTo(resourceReference(R.string.tangempay_current_plan_title))
        currentPlanItem.onClick()
        verify(exactly = 1) { intents.onClickCurrentPlan(planState) }
    }

    @Test
    fun `GIVEN card issue failed WHEN add card clicked THEN the standard add card flow is requested`() {
        // Arrange
        val planState = tariffPlanState()
        val state = factory.getCardIssueFailedState(
            status = cardIssueFailedStatus(planState = planState),
            isBannerDismissed = false,
        )

        // Act
        state.balanceBlockState.cardsBlockState?.onAddCardClick?.invoke()

        // Assert
        verify(exactly = 1) { intents.onAddCardClick(planState) }
    }

    @Test
    fun `GIVEN card issue failed without a plan WHEN getCardIssueFailedState THEN current plan item is absent`() {
        // Arrange
        val status = cardIssueFailedStatus(planState = null)

        // Act
        val state = factory.getCardIssueFailedState(status, isBannerDismissed = false)

        // Assert
        assertThat(state.topBarConfig.items.map { it.title })
            .doesNotContain(resourceReference(R.string.tangempay_current_plan_title))
    }

    @ParameterizedTest
    @MethodSource("actionButtonsConfigCases")
    fun `GIVEN enabled flags WHEN getActionButtonsConfig THEN buttons follow the flags`(case: ActionButtonsConfigCase) {
        // Act
        val buttons = factory.getActionButtonsConfig(
            isAddFundsEnabled = case.isAddFundsEnabled,
            isWithdrawEnabled = case.isWithdrawEnabled,
        )

        // Assert
        assertThat(buttons.addFundsButton.isEnabled).isEqualTo(case.isAddFundsEnabled)
        assertThat(buttons.withdrawButton.isEnabled).isEqualTo(case.isWithdrawEnabled)
    }

    @Test
    fun `GIVEN loaded status without balance WHEN getLoadedState THEN balance block is Error with cards kept`() {
        // Arrange
        val status = loadedStatus(statusBalance = null)

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        assertThat(state.balanceBlockState).isInstanceOf(TangemPayDetailsBalanceBlockState.Error::class.java)
        assertThat(state.balanceBlockState.actionButtons.map { it.isEnabled }).containsExactly(false, false)
        assertThat(state.balanceBlockState.cardsBlockState?.cards).hasSize(1)
    }

    @Test
    fun `GIVEN deactivated status without balance WHEN getDeactivatedState THEN balance block is Error`() {
        // Arrange
        val status = deactivatedStatus(availableForWithdrawal = BigDecimal.ZERO, statusBalance = null)

        // Act
        val state = factory.getDeactivatedState(status)

        // Assert
        assertThat(state.balanceBlockState).isInstanceOf(TangemPayDetailsBalanceBlockState.Error::class.java)
        assertThat(state.balanceBlockState.actionButtons.map { it.isEnabled }).containsExactly(false, false)
    }

    @ParameterizedTest
    @MethodSource("provideInactiveBadgeCases")
    fun `GIVEN loaded status WHEN getLoadedState THEN inactive badge follows the top up banner`(case: InactiveBadgeCase) {
        // Arrange
        val status = loadedStatus(
            statusTariffPlan = case.tariffPlan,
            statusError = case.error,
            statusBalance = case.balance,
        )

        // Act
        val balanceBlock = factory.getLoadedState(status).balanceBlockState

        // Assert
        val isInactive = when (balanceBlock) {
            is TangemPayDetailsBalanceBlockState.Content -> balanceBlock.isInactive
            is TangemPayDetailsBalanceBlockState.Error -> balanceBlock.isInactive
            is TangemPayDetailsBalanceBlockState.Loading -> false
        }
        assertThat(isInactive).isEqualTo(case.isInactive)
    }

    private fun provideInactiveBadgeCases() = listOf(
        InactiveBadgeCase(
            name = "awaiting deposit with balance",
            tariffPlan = tariffPlanState(order = awaitingDepositOrder()),
            error = null,
            balance = balance(),
            isInactive = true,
        ),
        InactiveBadgeCase(
            name = "awaiting deposit without balance",
            tariffPlan = tariffPlanState(order = awaitingDepositOrder()),
            error = null,
            balance = null,
            isInactive = true,
        ),
        InactiveBadgeCase(
            name = "awaiting deposit hidden by error banner",
            tariffPlan = tariffPlanState(order = awaitingDepositOrder()),
            error = PaymentAccountStatusValue.Error.Unavailable,
            balance = balance(),
            isInactive = false,
        ),
        InactiveBadgeCase(
            name = "awaiting deposit without recurring fee",
            tariffPlan = tariffPlanState(order = awaitingDepositOrder(toPlan = tariffPlan(fees = emptyList()))),
            error = null,
            balance = balance(),
            isInactive = false,
        ),
        InactiveBadgeCase(
            name = "no plan transition without balance",
            tariffPlan = tariffPlanState(),
            error = null,
            balance = null,
            isInactive = false,
        ),
    )

    @ParameterizedTest
    @MethodSource("provideProgressBannerCases")
    fun `GIVEN card states WHEN getLoadedState THEN progress banner resolved`(case: ProgressBannerCase) {
        // Arrange
        val status = loadedStatus(statusCards = case.cards)

        // Act
        val state = factory.getLoadedState(status)

        // Assert
        val banner = state.balanceBlockState.cardsBlockState?.progressBanner
        if (case.expectedBanner == null) {
            assertThat(banner).isNull()
        } else {
            assertThat(banner).isInstanceOf(case.expectedBanner.java)
        }
    }

    @Test
    fun `GIVEN exactly one delivering card WHEN banner activate clicked THEN opens activation for that card`() {
        // Arrange
        val status = loadedStatus(
            statusCards = listOf(
                activeUnfrozenCard,
                tangemPayCard(id = "plastic", state = TangemPayCardState.Delivering),
            ),
        )

        // Act
        val banner = factory.getLoadedState(status).balanceBlockState.cardsBlockState?.progressBanner
        (banner as CardsProgressBannerUM.Delivering).onActivateClick!!.invoke()

        // Assert
        verify(exactly = 1) { intents.onActivateCardClick("plastic") }
        verify(exactly = 0) { intents.onCardClick(any()) }
    }

    @Test
    fun `GIVEN a single delivering placeholder WHEN state built THEN the banner has no activation action`() {
        // Arrange
        val status = loadedStatus(
            statusCards = listOf(
                activeUnfrozenCard,
                tangemPayCard(id = "order_1", state = TangemPayCardState.Delivering, isPlaceholder = true),
            ),
        )

        // Act
        val banner = factory.getLoadedState(status).balanceBlockState.cardsBlockState?.progressBanner

        // Assert
        val delivering = banner as CardsProgressBannerUM.Delivering
        assertThat(delivering.onActivateClick).isNull()
        assertThat(delivering.isGotCardButton).isFalse()
    }

    @Test
    fun `GIVEN plastic on its way enabled and single delivering placeholder WHEN getLoadedState THEN banner is PlasticIssuing`() {
        // Arrange
        val status = loadedStatus(
            statusCards = listOf(
                activeUnfrozenCard,
                tangemPayCard(id = "order_1", state = TangemPayCardState.Delivering, isPlaceholder = true),
            ),
        )

        // Act
        val banner = plasticOnItsWayFactory.getLoadedState(status).balanceBlockState.cardsBlockState?.progressBanner

        // Assert
        assertThat(banner).isEqualTo(CardsProgressBannerUM.PlasticIssuing)
    }

    @Test
    fun `GIVEN plastic on its way enabled and single issued delivering card WHEN banner clicked THEN got card button opens activation`() {
        // Arrange
        val status = loadedStatus(
            statusCards = listOf(activeUnfrozenCard, deliveringCard(id = "plastic")),
        )

        // Act
        val banner = plasticOnItsWayFactory.getLoadedState(status).balanceBlockState.cardsBlockState?.progressBanner
        val delivering = banner as CardsProgressBannerUM.Delivering
        delivering.onActivateClick!!.invoke()

        // Assert
        assertThat(delivering.isGotCardButton).isTrue()
        verify(exactly = 1) { intents.onActivateCardClick("plastic") }
    }

    @Test
    fun `GIVEN plastic on its way enabled and placeholder plus issued card delivering WHEN getLoadedState THEN banner is DeliveringMultiple`() {
        // Arrange
        val status = loadedStatus(
            statusCards = listOf(
                tangemPayCard(id = "order_1", state = TangemPayCardState.Delivering, isPlaceholder = true),
                deliveringCard(id = "plastic"),
            ),
        )

        // Act
        val banner = plasticOnItsWayFactory.getLoadedState(status).balanceBlockState.cardsBlockState?.progressBanner

        // Assert
        assertThat(banner).isEqualTo(CardsProgressBannerUM.DeliveringMultiple)
    }

    @ParameterizedTest
    @MethodSource("provideCardTileCases")
    fun `GIVEN card state WHEN getLoadedState THEN tile hides card identity until activation`(case: CardTileCase) {
        // Arrange
        val status = loadedStatus(statusCards = listOf(case.card))

        // Act
        val tile = factory.getLoadedState(status).balanceBlockState.cardsBlockState?.cards?.single()

        // Assert
        assertThat(tile?.lastDigits).isEqualTo(case.expectedLastDigits)
        assertThat(tile?.imageUrl).isEqualTo(case.expectedImageUrl)
        assertThat(tile?.isFrozen).isEqualTo(case.expectedFrozen)
        assertThat(tile?.state).isEqualTo(case.expectedUiState)
    }

    internal data class ProgressBannerCase(
        val name: String,
        val cards: List<TangemPayCard>,
        val expectedBanner: KClass<out CardsProgressBannerUM>?,
    ) {
        override fun toString(): String = name
    }

    internal data class CardTileCase(
        val name: String,
        val card: TangemPayCard,
        val expectedLastDigits: String,
        val expectedImageUrl: String?,
        val expectedFrozen: Boolean,
        val expectedUiState: TangemPayCardUiState,
    ) {
        override fun toString(): String = name
    }

    private fun loadedStatus(
        statusSource: StatusSource = StatusSource.ACTUAL,
        statusError: PaymentAccountStatusValue.Error? = null,
        statusCards: List<TangemPayCard> = listOf(activeUnfrozenCard),
        availableForWithdrawal: BigDecimal = BigDecimal.TEN,
        statusTariffPlan: TangemPayTariffPlanState? = null,
        statusBalance: PaymentAccountStatusValue.Balance? = balance(),
        statusNetworks: List<PaymentNetworkStatus> = listOf(availableNetwork),
        virtualAccount: VirtualAccountOnramp? = null,
        isKycAdditionalInfoRequired: Boolean = false,
        isPaymentAccountIssuing: Boolean = false,
    ): PaymentAccountStatusValue.Loaded = mockk(relaxed = true) {
        every { this@mockk.virtualAccount } returns virtualAccount
        every { this@mockk.isKycAdditionalInfoRequired } returns isKycAdditionalInfoRequired
        every { this@mockk.isPaymentAccountIssuing } returns isPaymentAccountIssuing
        every { source } returns statusSource
        every { error } returns statusError
        every { cards } returns statusCards
        every { balance } returns statusBalance
        every { tariffPlan } returns statusTariffPlan
        every { networks } returns statusNetworks
        every { this@mockk.availableForWithdrawal } returns availableForWithdrawal
    }

    private fun deactivatedStatus(
        availableForWithdrawal: BigDecimal,
        statusBalance: PaymentAccountStatusValue.Balance? = balance(),
        statusNetworks: List<PaymentNetworkStatus> = listOf(availableNetwork),
    ): PaymentAccountStatusValue.Deactivated =
        mockk(relaxed = true) {
            every { source } returns StatusSource.ACTUAL
            every { balance } returns statusBalance
            every { networks } returns statusNetworks
            every { this@mockk.availableForWithdrawal } returns availableForWithdrawal
        }

    private fun cardIssueFailedStatus(
        planState: TangemPayTariffPlanState?,
        statusBalance: PaymentAccountStatusValue.Balance? = null,
        statusNetworks: List<PaymentNetworkStatus> = emptyList(),
    ): PaymentAccountStatusValue.Error.CardIssueFailed = PaymentAccountStatusValue.Error.CardIssueFailed(
        customerId = "cust_1",
        tariffPlan = planState,
        balance = statusBalance,
        networks = statusNetworks,
    )

    private fun balance(availableBalance: BigDecimal = BigDecimal.ZERO) = PaymentAccountStatusValue.Balance(
        fiatBalance = PaymentAccountStatusValue.FiatBalance(
            availableBalance = availableBalance,
            currency = "USD",
        ),
    )

    private fun deactivatedButtonCases() = listOf(
        DeactivatedButtonsCase(
            name = "no deposit address, positive fiat balance -> only withdraw enabled",
            availableForWithdrawal = BigDecimal.ZERO,
            fiatBalance = BigDecimal.TEN,
            networks = emptyList(),
            expectedAddFundsEnabled = false,
            expectedWithdrawEnabled = true,
        ),
        DeactivatedButtonsCase(
            name = "issued network, positive withdrawable amount -> both enabled",
            availableForWithdrawal = BigDecimal.TEN,
            fiatBalance = BigDecimal.ZERO,
            networks = listOf(availableNetwork),
            expectedAddFundsEnabled = true,
            expectedWithdrawEnabled = true,
        ),
        DeactivatedButtonsCase(
            name = "issued network, zero withdrawable amount -> withdraw disabled",
            availableForWithdrawal = BigDecimal.ZERO,
            fiatBalance = BigDecimal.ZERO,
            networks = listOf(availableNetwork),
            expectedAddFundsEnabled = true,
            expectedWithdrawEnabled = false,
        ),
    )

    private fun deactivatedWithoutIssuedNetworkCases() = listOf(
        NetworksCase(name = "only a not issued network", networks = listOf(notIssuedNetwork)),
        NetworksCase(name = "no networks", networks = emptyList()),
    )

    private fun actionButtonsConfigCases() = listOf(
        ActionButtonsConfigCase(isAddFundsEnabled = true, isWithdrawEnabled = false),
        ActionButtonsConfigCase(isAddFundsEnabled = true, isWithdrawEnabled = true),
    )

    internal data class InactiveBadgeCase(
        val name: String,
        val tariffPlan: TangemPayTariffPlanState,
        val error: PaymentAccountStatusValue.Error?,
        val balance: PaymentAccountStatusValue.Balance?,
        val isInactive: Boolean,
    ) {
        override fun toString(): String = name
    }

    internal data class DeactivatedButtonsCase(
        val name: String,
        val availableForWithdrawal: BigDecimal,
        val fiatBalance: BigDecimal,
        val networks: List<PaymentNetworkStatus>,
        val expectedAddFundsEnabled: Boolean,
        val expectedWithdrawEnabled: Boolean,
    ) {
        override fun toString(): String = name
    }

    internal data class NetworksCase(val name: String, val networks: List<PaymentNetworkStatus>) {
        override fun toString(): String = name
    }

    internal data class ActionButtonsConfigCase(val isAddFundsEnabled: Boolean, val isWithdrawEnabled: Boolean)

    internal data class ButtonStateCase(
        val source: StatusSource,
        val error: PaymentAccountStatusValue.Error?,
        val expectedEnabled: Boolean,
        val expectedCardEnabled: Boolean,
    )

    internal data class BalanceCase(
        val availableForWithdrawal: BigDecimal,
        val expectedWithdrawEnabled: Boolean,
    )

    internal data class AddFundsCase(
        val name: String,
        val networks: List<Boolean>,
        val expectedAddFundsEnabled: Boolean,
    ) {
        override fun toString(): String = name
    }

    internal data class WithdrawSourceCase(
        val name: String,
        val hasDepositAddress: Boolean,
        val availableForWithdrawal: BigDecimal,
        val fiatBalance: BigDecimal,
        val expectedWithdrawEnabled: Boolean,
    ) {
        override fun toString(): String = name
    }

    data class HiddenBankTransferOnrampBannerCase(val virtualAccount: VirtualAccountOnramp?)

    private companion object {
        val NO_OP_CLICK: () -> Unit = {}

        val DS_CHANGE_PLAN_ITEM = TangemMenu.UiState.Item(
            label = resourceReference(R.string.tangempay_current_plan_change),
            onClick = NO_OP_CLICK,
            iconStart = Icons.ic_info_20,
        )

        val DS_SUPPORT_ITEM = TangemMenu.UiState.Item(
            label = resourceReference(R.string.tangempay_pay_support),
            onClick = NO_OP_CLICK,
            iconStart = Icons.ic_mail_20,
        )

        @JvmStatic
        fun provideHiddenBankTransferOnrampBannerCases() = listOf(
            HiddenBankTransferOnrampBannerCase(virtualAccount = VirtualAccountOnramp.Eligible),
            HiddenBankTransferOnrampBannerCase(
                virtualAccount = VirtualAccountOnramp.Available(productInstanceId = "pi_account"),
            ),
            HiddenBankTransferOnrampBannerCase(virtualAccount = null),
        )

        @JvmStatic
        fun provideAddFundsCases() = listOf(
            AddFundsCase(
                name = "an issued network among others -> enabled",
                networks = listOf(false, true),
                expectedAddFundsEnabled = true,
            ),
            AddFundsCase(
                name = "no issued network -> disabled",
                networks = listOf(false),
                expectedAddFundsEnabled = false,
            ),
            AddFundsCase(
                name = "no networks at all -> disabled",
                networks = emptyList(),
                expectedAddFundsEnabled = false,
            ),
            AddFundsCase(
                name = "single issued network -> enabled",
                networks = listOf(true),
                expectedAddFundsEnabled = true,
            ),
        )

        @JvmStatic
        fun provideWithdrawSourceCases() = listOf(
            WithdrawSourceCase(
                name = "deposit address, withdrawable amount -> enabled",
                hasDepositAddress = true,
                availableForWithdrawal = BigDecimal.TEN,
                fiatBalance = BigDecimal.TEN,
                expectedWithdrawEnabled = true,
            ),
            WithdrawSourceCase(
                name = "deposit address, nothing withdrawable despite fiat balance -> disabled",
                hasDepositAddress = true,
                availableForWithdrawal = BigDecimal.ZERO,
                fiatBalance = BigDecimal.TEN,
                expectedWithdrawEnabled = false,
            ),
            WithdrawSourceCase(
                name = "no deposit address, positive fiat balance -> enabled",
                hasDepositAddress = false,
                availableForWithdrawal = BigDecimal.ZERO,
                fiatBalance = BigDecimal.TEN,
                expectedWithdrawEnabled = true,
            ),
            WithdrawSourceCase(
                name = "no deposit address, zero fiat balance -> disabled",
                hasDepositAddress = false,
                availableForWithdrawal = BigDecimal.ZERO,
                fiatBalance = BigDecimal.ZERO,
                expectedWithdrawEnabled = false,
            ),
            WithdrawSourceCase(
                name = "no deposit address, negative fiat balance -> disabled",
                hasDepositAddress = false,
                availableForWithdrawal = BigDecimal.ZERO,
                fiatBalance = BigDecimal("-1"),
                expectedWithdrawEnabled = false,
            ),
        )

        @JvmStatic
        fun provideBalanceCases() = listOf(
            BalanceCase(availableForWithdrawal = BigDecimal.ZERO, expectedWithdrawEnabled = false),
            BalanceCase(availableForWithdrawal = BigDecimal.TEN, expectedWithdrawEnabled = true),
            BalanceCase(availableForWithdrawal = BigDecimal("-1"), expectedWithdrawEnabled = false),
        )

        @JvmStatic
        fun provideButtonStateCases() = listOf(
            // Fresh data from the network -> actions allowed, card tile clickable.
            ButtonStateCase(
                source = StatusSource.ACTUAL,
                error = null,
                expectedEnabled = true,
                expectedCardEnabled = true,
            ),
            // Cache restored from disk before a refresh confirms it -> actions blocked, card tile clickable.
            ButtonStateCase(
                source = StatusSource.CACHE,
                error = null,
                expectedEnabled = false,
                expectedCardEnabled = true,
            ),
            // Internet unavailable, only cache left ([REDACTED_TASK_KEY] case 1) -> actions blocked, card tile clickable.
            ButtonStateCase(
                source = StatusSource.ONLY_CACHE,
                error = null,
                expectedEnabled = false,
                expectedCardEnabled = true,
            ),
            // Expired refresh token, only cache left ([REDACTED_TASK_KEY] case 2) -> everything blocked by the error.
            ButtonStateCase(
                source = StatusSource.ONLY_CACHE,
                error = PaymentAccountStatusValue.Error.NotSynced,
                expectedEnabled = false,
                expectedCardEnabled = false,
            ),
            // Transient error overlaid on actual data -> everything blocked by the error.
            ButtonStateCase(
                source = StatusSource.ACTUAL,
                error = PaymentAccountStatusValue.Error.Unavailable,
                expectedEnabled = false,
                expectedCardEnabled = false,
            ),
        )

        @JvmStatic
        fun provideProgressBannerCases() = listOf(
            ProgressBannerCase(
                name = "no delivering card -> no banner",
                cards = listOf(tangemPayCard()),
                expectedBanner = null,
            ),
            ProgressBannerCase(
                name = "exactly one delivering card -> delivering banner",
                cards = listOf(tangemPayCard(), deliveringCard(id = "plastic")),
                expectedBanner = CardsProgressBannerUM.Delivering::class,
            ),
            ProgressBannerCase(
                name = "only a delivering card -> delivering banner",
                cards = listOf(deliveringCard(id = "plastic")),
                expectedBanner = CardsProgressBannerUM.Delivering::class,
            ),
            ProgressBannerCase(
                name = "two delivering cards -> multiple delivering banner",
                cards = listOf(deliveringCard(id = "plastic_1"), deliveringCard(id = "plastic_2")),
                expectedBanner = CardsProgressBannerUM.DeliveringMultiple::class,
            ),
            ProgressBannerCase(
                name = "reissuing card wins over delivering",
                cards = listOf(
                    tangemPayCard(id = "virtual", state = TangemPayCardState.Reissuing),
                    deliveringCard(id = "plastic"),
                ),
                expectedBanner = CardsProgressBannerUM.Reissuing::class,
            ),
            ProgressBannerCase(
                name = "issuing card wins over delivering",
                cards = listOf(
                    tangemPayCard(id = "virtual", state = TangemPayCardState.Issuing),
                    deliveringCard(id = "plastic"),
                ),
                expectedBanner = CardsProgressBannerUM.Issuing::class,
            ),
        )

        @JvmStatic
        fun provideCardTileCases() = listOf(
            CardTileCase(
                name = "active card -> digits and artwork shown",
                card = tangemPayCard(images = listOf(thumbnail())),
                expectedLastDigits = "1234",
                expectedImageUrl = THUMBNAIL_URL,
                expectedFrozen = false,
                expectedUiState = TangemPayCardUiState.Active,
            ),
            CardTileCase(
                name = "frozen active card -> digits, artwork and snowflake shown",
                card = tangemPayCard(
                    frozenState = TangemPayCardFrozenState.Frozen,
                    images = listOf(thumbnail()),
                ),
                expectedLastDigits = "1234",
                expectedImageUrl = THUMBNAIL_URL,
                expectedFrozen = true,
                expectedUiState = TangemPayCardUiState.Active,
            ),
            CardTileCase(
                name = "delivering card -> blank placeholder despite backend reporting it frozen",
                card = tangemPayCard(
                    state = TangemPayCardState.Delivering,
                    frozenState = TangemPayCardFrozenState.Frozen,
                    images = listOf(thumbnail()),
                ),
                expectedLastDigits = "",
                expectedImageUrl = null,
                expectedFrozen = false,
                expectedUiState = TangemPayCardUiState.InProgress,
            ),
        )

        private const val THUMBNAIL_URL = "https://tangem.com/card_thumb.png"

        private fun thumbnail() = TangemPayImage(
            type = "THUMBNAIL",
            url = THUMBNAIL_URL,
        )

        private fun deliveringCard(id: String) = tangemPayCard(id = id, state = TangemPayCardState.Delivering)
    }
}