package com.tangem.features.polymarket.impl.di

import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketWalletStatusUseCase
import com.tangem.domain.polymarket.usecase.RecordPolymarketConfirmationUseCase
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.usecase.GetPredictionOrderQuoteUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionPriceUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionPricesUseCase
import com.tangem.domain.polymarket.interactor.CheckNewPolymarketAccountAllowedInteractor
import com.tangem.domain.polymarket.interactor.ResolvePolymarketEntryInteractor
import com.tangem.features.polymarket.api.PolymarketComponent
import com.tangem.features.polymarket.api.walletblock.PolymarketWalletBlockComponent
import com.tangem.features.polymarket.api.PolymarketFastTradingOutcomeToasts
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.features.polymarket.impl.availability.DefaultPredictionsAvailability
import com.tangem.features.polymarket.impl.fasttrading.DefaultPolymarketFastTradingOutcomeToasts
import com.tangem.features.polymarket.impl.DefaultPolymarketComponent
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkRetry
import com.tangem.features.polymarket.impl.crypto.model.DevicePolymarketCryptoClockFormat
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoClockFormat
import com.tangem.features.polymarket.impl.crypto.model.PolymarketCryptoEventModel
import com.tangem.features.polymarket.impl.soccer.model.PolymarketSoccerModel
import com.tangem.features.polymarket.impl.details.model.PolymarketEventDetailsModel
import com.tangem.features.polymarket.impl.entry.model.PolymarketEntryModel
import com.tangem.features.polymarket.impl.fasttrading.model.PolymarketFastTradingActivationModel
import com.tangem.features.polymarket.impl.fasttrading.model.PolymarketFastTradingSettingsModel
import com.tangem.features.polymarket.impl.featuretoggles.DefaultPolymarketFeatureToggles
import com.tangem.features.polymarket.impl.history.model.PolymarketHistoryModel
import com.tangem.features.polymarket.impl.walletblock.DefaultPolymarketWalletBlockComponent
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketAddFundsModel
import com.tangem.features.polymarket.impl.main.addfunds.network.PolymarketChooseNetworkModel
import com.tangem.features.polymarket.impl.category.model.PolymarketCategoryModel
import com.tangem.features.polymarket.impl.main.model.PolymarketMainModel
import com.tangem.features.polymarket.impl.main.model.PolymarketPositionsPreviewModel
import com.tangem.features.polymarket.impl.search.model.PolymarketSearchModel
import com.tangem.features.polymarket.impl.positions.model.PolymarketPositionsModel
import com.tangem.features.polymarket.impl.positiondetails.model.PolymarketPositionDetailsModel
import com.tangem.features.polymarket.impl.positionresult.model.PolymarketPositionResultModel
import com.tangem.features.polymarket.impl.model.PolymarketModel
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionAmountModel
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionOrderModel
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionStatusModel
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionSummaryModel
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionSlippageModel
import com.tangem.features.polymarket.impl.onboarding.model.PolymarketOnboardingModel
import com.tangem.features.polymarket.impl.onboarding.walletchoice.model.PolymarketWalletChoiceModel
import com.tangem.features.polymarket.impl.quickorder.model.PolymarketQuickOrderModel
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface PolymarketBindsModule {
    @Binds
    @Singleton
    fun providePredictionsAvailability(impl: DefaultPredictionsAvailability): PredictionsAvailability

    @Binds
    @Singleton
    fun providePolymarketComponentFactory(impl: DefaultPolymarketComponent.Factory): PolymarketComponent.Factory

    @Binds
    @Singleton
    fun providePolymarketWalletBlockComponentFactory(
        impl: DefaultPolymarketWalletBlockComponent.Factory,
    ): PolymarketWalletBlockComponent.Factory

    @Binds
    fun bindPolymarketWalletRelinker(impl: PolymarketWalletLinkRetry): PolymarketWalletRelinker

    @Binds
    @Singleton
    fun providePolymarketFastTradingOutcomeToasts(
        impl: DefaultPolymarketFastTradingOutcomeToasts,
    ): PolymarketFastTradingOutcomeToasts
}

@Module
@InstallIn(ModelComponent::class)
@Suppress("TooManyFunctions")
internal interface PolymarketModelModule {

    @Binds
    @IntoMap
    @ClassKey(PolymarketModel::class)
    fun bindPolymarketModel(impl: PolymarketModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketCategoryModel::class)
    fun bindPolymarketCategoryModel(impl: PolymarketCategoryModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketMainModel::class)
    fun bindPolymarketMainModel(impl: PolymarketMainModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketPositionsPreviewModel::class)
    fun bindPolymarketPositionsPreviewModel(impl: PolymarketPositionsPreviewModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketHistoryModel::class)
    fun bindPolymarketHistoryModel(impl: PolymarketHistoryModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketFastTradingSettingsModel::class)
    fun bindPolymarketFastTradingSettingsModel(impl: PolymarketFastTradingSettingsModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketFastTradingActivationModel::class)
    fun bindPolymarketFastTradingActivationModel(impl: PolymarketFastTradingActivationModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketAddFundsModel::class)
    fun bindPolymarketAddFundsModel(impl: PolymarketAddFundsModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketChooseNetworkModel::class)
    fun bindPolymarketChooseNetworkModel(impl: PolymarketChooseNetworkModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketSearchModel::class)
    fun bindPolymarketSearchModel(impl: PolymarketSearchModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketPositionsModel::class)
    fun bindPolymarketPositionsModel(impl: PolymarketPositionsModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketPositionDetailsModel::class)
    fun bindPolymarketPositionDetailsModel(impl: PolymarketPositionDetailsModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketPositionResultModel::class)
    fun bindPolymarketPositionResultModel(impl: PolymarketPositionResultModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketOnboardingModel::class)
    fun bindPolymarketOnboardingModel(impl: PolymarketOnboardingModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketEntryModel::class)
    fun bindPolymarketEntryModel(impl: PolymarketEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketWalletChoiceModel::class)
    fun bindPolymarketWalletChoiceModel(impl: PolymarketWalletChoiceModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketSoccerModel::class)
    fun bindPolymarketSoccerModel(impl: PolymarketSoccerModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketCryptoEventModel::class)
    fun bindPolymarketCryptoEventModel(impl: PolymarketCryptoEventModel): Model

    @Binds
    fun bindPolymarketCryptoClockFormat(impl: DevicePolymarketCryptoClockFormat): PolymarketCryptoClockFormat

    @Binds
    @IntoMap
    @ClassKey(PolymarketEventDetailsModel::class)
    fun bindPolymarketEventDetailsModel(impl: PolymarketEventDetailsModel): Model

    @Binds
    @IntoMap
    @ClassKey(PlacePredictionAmountModel::class)
    fun bindPlacePredictionAmountModel(impl: PlacePredictionAmountModel): Model

    @Binds
    @IntoMap
    @ClassKey(PlacePredictionSummaryModel::class)
    fun bindPlacePredictionSummaryModel(impl: PlacePredictionSummaryModel): Model

    @Binds
    @IntoMap
    @ClassKey(PlacePredictionOrderModel::class)
    fun bindPlacePredictionOrderModel(impl: PlacePredictionOrderModel): Model

    @Binds
    @IntoMap
    @ClassKey(PlacePredictionSlippageModel::class)
    fun bindPlacePredictionSlippageModel(impl: PlacePredictionSlippageModel): Model

    @Binds
    @IntoMap
    @ClassKey(PolymarketQuickOrderModel::class)
    fun bindPolymarketQuickOrderModel(impl: PolymarketQuickOrderModel): Model

    @Binds
    @IntoMap
    @ClassKey(PlacePredictionStatusModel::class)
    fun bindPlacePredictionStatusModel(impl: PlacePredictionStatusModel): Model
}

@Module
@InstallIn(SingletonComponent::class)
internal object PolymarketFeatureTogglesModule {

    @Provides
    @Singleton
    fun providePolymarketFeatureToggles(featureTogglesManager: FeatureTogglesManager): PolymarketFeatureToggles {
        return DefaultPolymarketFeatureToggles(featureTogglesManager = featureTogglesManager)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal object PolymarketDomainUseCasesModule {

    @Provides
    @Singleton
    fun provideCheckNewPolymarketAccountAllowedInteractor(
        getPolymarketWalletStatusUseCase: GetPolymarketWalletStatusUseCase,
        checkPolymarketGeoblockUseCase: CheckPolymarketGeoblockUseCase,
    ): CheckNewPolymarketAccountAllowedInteractor = CheckNewPolymarketAccountAllowedInteractor(
        getWalletStatus = getPolymarketWalletStatusUseCase,
        checkGeoblock = checkPolymarketGeoblockUseCase,
    )

    @Provides
    @Singleton
    fun provideResolvePolymarketEntryInteractor(
        derivePolymarketAddressesUseCase: DerivePolymarketAddressesUseCase,
        getPolymarketWalletStatusUseCase: GetPolymarketWalletStatusUseCase,
        getPolymarketApiCredentialsUseCase: GetPolymarketApiCredentialsUseCase,
        polymarketOnboardedStore: PolymarketOnboardedStore,
        recordPolymarketConfirmation: RecordPolymarketConfirmationUseCase,
    ): ResolvePolymarketEntryInteractor = ResolvePolymarketEntryInteractor(
        derivePolymarketAddressesUseCase = derivePolymarketAddressesUseCase,
        getPolymarketWalletStatusUseCase = getPolymarketWalletStatusUseCase,
        getPolymarketApiCredentialsUseCase = getPolymarketApiCredentialsUseCase,
        polymarketOnboardedStore = polymarketOnboardedStore,
        recordPolymarketConfirmation = recordPolymarketConfirmation,
    )

    @Provides
    @Singleton
    fun provideRecordPolymarketConfirmationUseCase(
        polymarketOnboardedStore: PolymarketOnboardedStore,
    ): RecordPolymarketConfirmationUseCase = RecordPolymarketConfirmationUseCase(
        onboardedStore = polymarketOnboardedStore,
    )

    @Provides
    @Singleton
    fun provideGetPredictionOrderQuoteUseCase(
        polymarketRepository: PolymarketRepository,
    ): GetPredictionOrderQuoteUseCase = GetPredictionOrderQuoteUseCase(
        polymarketRepository = polymarketRepository,
    )

    @Provides
    @Singleton
    fun provideGetPredictionPriceUseCase(polymarketRepository: PolymarketRepository): GetPredictionPriceUseCase =
        GetPredictionPriceUseCase(
            polymarketRepository = polymarketRepository,
        )

    @Provides
    @Singleton
    fun provideGetPredictionPricesUseCase(polymarketRepository: PolymarketRepository): GetPredictionPricesUseCase =
        GetPredictionPricesUseCase(polymarketRepository)

    @Provides
    @Singleton
    fun provideGetPolymarketEligibleWalletsUseCase(
        userWalletsListRepository: UserWalletsListRepository,
    ): GetPolymarketEligibleWalletsUseCase = GetPolymarketEligibleWalletsUseCase(
        userWalletsListRepository = userWalletsListRepository,
    )
}