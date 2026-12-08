package com.tangem.features.tangempay.di

import com.tangem.features.tangempay.account.DefaultTangemPayDetailsContainerComponent
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.DefaultTangemPayBankTransferOnrampDetailsComponent
import com.tangem.features.tangempay.addfunds.va.bank.DefaultTangemPayBankingDetailsErrorComponent
import com.tangem.features.tangempay.campaign.DefaultTangemPayCampaignIssueCardComponent
import com.tangem.features.tangempay.card.details.CardDetailsEventListener
import com.tangem.features.tangempay.card.details.DefaultCardDetailsEventListener
import com.tangem.features.tangempay.cashback.api.TangemPayCashbackComponent
import com.tangem.features.tangempay.cashback.impl.DefaultTangemPayCashbackComponent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayBankTransferOnrampDetailsComponent
import com.tangem.features.tangempay.components.TangemPayBankingDetailsErrorComponent
import com.tangem.features.tangempay.components.TangemPayCampaignIssueCardComponent
import com.tangem.features.tangempay.components.TangemPayDetailsContainerComponent
import com.tangem.features.tangempay.components.TangemPayPendingWithdrawalsComponent
import com.tangem.features.tangempay.components.TangemPaySelectPlanComponent
import com.tangem.features.tangempay.components.TangemPayTransactionBottomSheetComponent
import com.tangem.features.tangempay.components.TangemPayWithdrawHubComponent
import com.tangem.features.tangempay.orderCard.api.TangemPayOrderCardComponent
import com.tangem.features.tangempay.orderCard.impl.DefaultTangemPayOrderCardComponent
import com.tangem.features.tangempay.support.DefaultPaySupportAddressComponent
import com.tangem.features.tangempay.tiers.select.DefaultTangemPaySelectPlanComponent
import com.tangem.features.tangempay.txhistory.details.TangemPayTxHistoryDetailsComponent
import com.tangem.features.tangempay.withdraw.hub.DefaultTangemPayWithdrawHubComponent
import com.tangem.features.tangempay.withdraw.pending.DefaultTangemPayPendingWithdrawalsComponent
import com.tangem.utils.annotations.RemoveWithToggle
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface TangemPayDetailsFeatureModule {

    @Binds
    @Singleton
    fun bindTangemPayDetailsContainerComponentFactory(
        factory: DefaultTangemPayDetailsContainerComponent.Factory,
    ): TangemPayDetailsContainerComponent.Factory

    @Binds
    @Singleton
    fun bindCardDetailsEventListener(impl: DefaultCardDetailsEventListener): CardDetailsEventListener

    @Binds
    @Singleton
    fun bindTangemPayTransactionBottomSheetComponentFactory(
        factory: TangemPayTxHistoryDetailsComponent.Factory,
    ): TangemPayTransactionBottomSheetComponent.Factory

    @Binds
    @Singleton
    fun bindTangemPayCashbackComponentFactory(
        factory: DefaultTangemPayCashbackComponent.Factory,
    ): TangemPayCashbackComponent.Factory

    @Binds
    @Singleton
    fun bindTangemPayOrderCardComponentFactory(
        factory: DefaultTangemPayOrderCardComponent.Factory,
    ): TangemPayOrderCardComponent.Factory

    @Binds
    @Singleton
    fun bindTangemPayCampaignIssueCardComponentFactory(
        factory: DefaultTangemPayCampaignIssueCardComponent.Factory,
    ): TangemPayCampaignIssueCardComponent.Factory

    @Binds
    @Singleton
    fun bindTangemPaySelectPlanComponentFactory(
        factory: DefaultTangemPaySelectPlanComponent.Factory,
    ): TangemPaySelectPlanComponent.Factory

    @Binds
    @Singleton
    fun bindTangemPayBankTransferOnrampDetailsComponentFactory(
        factory: DefaultTangemPayBankTransferOnrampDetailsComponent.Factory,
    ): TangemPayBankTransferOnrampDetailsComponent.Factory

    @Binds
    @Singleton
    fun bindPaySupportAddressComponentFactory(
        factory: DefaultPaySupportAddressComponent.Factory,
    ): PaySupportAddressComponent.Factory

    @Binds
    @Singleton
    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    fun bindTangemPayBankingDetailsErrorComponentFactory(
        factory: DefaultTangemPayBankingDetailsErrorComponent.Factory,
    ): TangemPayBankingDetailsErrorComponent.Factory

    @Binds
    @Singleton
    fun bindTangemPayWithdrawHubComponentFactory(
        factory: DefaultTangemPayWithdrawHubComponent.Factory,
    ): TangemPayWithdrawHubComponent.Factory

    @Binds
    @Singleton
    fun bindTangemPayPendingWithdrawalsComponentFactory(
        factory: DefaultTangemPayPendingWithdrawalsComponent.Factory,
    ): TangemPayPendingWithdrawalsComponent.Factory
}