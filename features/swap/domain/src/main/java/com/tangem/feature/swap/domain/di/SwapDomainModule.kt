package com.tangem.feature.swap.domain.di

import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.transaction.usecase.CreateApprovalTransactionUseCase
import com.tangem.domain.transaction.usecase.CreateTransactionDataExtrasUseCase
import com.tangem.domain.transaction.usecase.CreateTransferTransactionUseCase
import com.tangem.domain.transaction.usecase.EstimateFeeUseCase
import com.tangem.domain.transaction.usecase.GetEthSpecificFeeUseCase
import com.tangem.domain.transaction.usecase.GetFeeUseCase
import com.tangem.domain.transaction.usecase.gasless.EstimateFeeForGaslessTxUseCase
import com.tangem.domain.transaction.usecase.gasless.EstimateFeeForTokenUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForGaslessUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForTokenUseCase
import com.tangem.domain.transaction.usecase.gasless.GetTronGaslessFeeUseCase
import com.tangem.domain.transaction.usecase.gasless.IsTronGaslessSupportedUseCase
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.yield.supply.INCREASE_GAS_LIMIT_FOR_SUPPLY
import com.tangem.domain.yield.supply.usecase.WrapYieldSwapCallDataWithUpgradeUseCase
import com.tangem.feature.swap.domain.*
import com.tangem.feature.swap.domain.account.AccountUnderlyingCurrencies
import com.tangem.feature.swap.domain.account.PaymentAccountUnderlyingCurrencies
import com.tangem.feature.swap.domain.api.SwapFeedbackRepository
import com.tangem.feature.swap.domain.api.SwapRepository
import com.tangem.feature.swap.domain.fee.CexSwapFeeCalculator
import com.tangem.feature.swap.domain.fee.DexSwapFeeCalculator
import com.tangem.feature.swap.domain.fee.PatchEthGasLimitForSwap
import com.tangem.feature.swap.domain.transfer.SwapTransferInteractor
import com.tangem.feature.swap.domain.transfer.SwapTransferInteractorImpl
import com.tangem.features.swap.SwapFeatureToggles
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal class SwapDomainModule {

    @Provides
    @Singleton
    fun provideAllowPermissionsHandler(): AllowPermissionsHandler {
        return AllowPermissionsHandlerImpl()
    }

    @Provides
    @Singleton
    fun provideGetSwapUiModeUseCase(
        swapRepository: SwapRepository,
        abTestsManager: ABTestsManager,
    ): GetSwapUiModeUseCase = GetSwapUiModeUseCase(
        swapRepository = swapRepository,
        abTestsManager = abTestsManager,
    )

    @Provides
    @Singleton
    fun provideSetSwapUiModeUseCase(swapRepository: SwapRepository): SetSwapUiModeUseCase =
        SetSwapUiModeUseCase(swapRepository = swapRepository)

    @Provides
    @Singleton
    @SwapDexGasLimit
    fun provideDexPatchEthGasLimitForSwap(): PatchEthGasLimitForSwap {
        return PatchEthGasLimitForSwap(percentage = PatchEthGasLimitForSwap.DEX_PERCENTAGE)
    }

    @Provides
    @Singleton
    @SwapSendGasLimit
    fun provideSendPatchEthGasLimitForSwap(): PatchEthGasLimitForSwap {
        return PatchEthGasLimitForSwap(percentage = PatchEthGasLimitForSwap.SEND_PERCENTAGE)
    }

    @Provides
    @Singleton
    @SwapYieldGasLimit
    fun provideYieldPatchEthGasLimitForSwap(): PatchEthGasLimitForSwap {
        return PatchEthGasLimitForSwap(percentage = INCREASE_GAS_LIMIT_FOR_SUPPLY.toInt())
    }

    @Provides
    @Singleton
    fun provideDexSwapFeeCalculator(
        getFeeUseCase: GetFeeUseCase,
        getFeeForGaslessUseCase: GetFeeForGaslessUseCase,
        getEthSpecificFeeUseCase: GetEthSpecificFeeUseCase,
        getFeeForTokenUseCase: GetFeeForTokenUseCase,
        createTransactionExtrasUseCase: CreateTransactionDataExtrasUseCase,
        walletManagersFacade: WalletManagersFacade,
        @SwapDexGasLimit patchEthGasLimitForSwap: PatchEthGasLimitForSwap,
        @SwapYieldGasLimit patchEthGasLimitForYieldSwap: PatchEthGasLimitForSwap,
        wrapYieldSwapCallDataWithUpgradeUseCase: WrapYieldSwapCallDataWithUpgradeUseCase,
        getTronGaslessFeeUseCase: GetTronGaslessFeeUseCase,
        isTronGaslessSupportedUseCase: IsTronGaslessSupportedUseCase,
        createApprovalTransactionUseCase: CreateApprovalTransactionUseCase,
        createTransferTransactionUseCase: CreateTransferTransactionUseCase,
        swapFeatureToggles: SwapFeatureToggles,
    ): DexSwapFeeCalculator = DexSwapFeeCalculator(
        getFeeUseCase = getFeeUseCase,
        getFeeForGaslessUseCase = getFeeForGaslessUseCase,
        getEthSpecificFeeUseCase = getEthSpecificFeeUseCase,
        getFeeForTokenUseCase = getFeeForTokenUseCase,
        createTransactionExtrasUseCase = createTransactionExtrasUseCase,
        walletManagersFacade = walletManagersFacade,
        patchEthGasLimitForSwap = patchEthGasLimitForSwap,
        patchEthGasLimitForYieldSwap = patchEthGasLimitForYieldSwap,
        wrapYieldSwapCallDataWithUpgradeUseCase = wrapYieldSwapCallDataWithUpgradeUseCase,
        getTronGaslessFeeUseCase = getTronGaslessFeeUseCase,
        isTronGaslessSupportedUseCase = isTronGaslessSupportedUseCase,
        createApprovalTransactionUseCase = createApprovalTransactionUseCase,
        createTransferTransactionUseCase = createTransferTransactionUseCase,
        swapFeatureToggles = swapFeatureToggles,
    )

    @Provides
    @Singleton
    fun provideCexSwapFeeCalculator(
        estimateFeeUseCase: EstimateFeeUseCase,
        estimateFeeForTokenUseCase: EstimateFeeForTokenUseCase,
        estimateFeeForGaslessTxUseCase: EstimateFeeForGaslessTxUseCase,
        getTronGaslessFeeUseCase: GetTronGaslessFeeUseCase,
        createTransferTransactionUseCase: CreateTransferTransactionUseCase,
        isTronGaslessSupportedUseCase: IsTronGaslessSupportedUseCase,
        getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase,
        swapFeatureToggles: SwapFeatureToggles,
        @SwapSendGasLimit patchEthGasLimitForSwap: PatchEthGasLimitForSwap,
        @SwapYieldGasLimit patchEthGasLimitForYieldSwap: PatchEthGasLimitForSwap,
    ): CexSwapFeeCalculator = CexSwapFeeCalculator(
        estimateFeeUseCase = estimateFeeUseCase,
        estimateFeeForTokenUseCase = estimateFeeForTokenUseCase,
        estimateFeeForGaslessTxUseCase = estimateFeeForGaslessTxUseCase,
        getTronGaslessFeeUseCase = getTronGaslessFeeUseCase,
        createTransferTransactionUseCase = createTransferTransactionUseCase,
        isTronGaslessSupportedUseCase = isTronGaslessSupportedUseCase,
        getFeePaidCryptoCurrencyStatusSyncUseCase = getFeePaidCryptoCurrencyStatusSyncUseCase,
        swapFeatureToggles = swapFeatureToggles,
        patchEthGasLimitForSwap = patchEthGasLimitForSwap,
        patchEthGasLimitForYieldSwap = patchEthGasLimitForYieldSwap,
    )

    @Provides
    @Singleton
    fun provideSwapFeedbackUseCase(repository: SwapFeedbackRepository): SwapFeedbackUseCase {
        return SwapFeedbackUseCase(repository)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SwapDomainBindModule {

    @Binds
    @Singleton
    fun provideSwapInteractor(swapInteractor: SwapInteractorImpl): SwapInteractor

    @Binds
    @Singleton
    fun provideSwapTransferInteractor(swapTransferInteractor: SwapTransferInteractorImpl): SwapTransferInteractor

    @Binds
    @Singleton
    fun bindAccountUnderlyingCurrencies(impl: PaymentAccountUnderlyingCurrencies): AccountUnderlyingCurrencies
}