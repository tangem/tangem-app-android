package com.tangem.features.allservices.impl.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.allservices.impl.entries.model.CryptoAccountEntryModel
import com.tangem.features.allservices.impl.entries.model.EarnOfferEntryModel
import com.tangem.features.allservices.impl.entries.model.JointAccountEntryModel
import com.tangem.features.allservices.impl.entries.model.MarketEntryModel
import com.tangem.features.allservices.impl.entries.model.PacksEntryModel
import com.tangem.features.allservices.impl.entries.model.PaymentCardEntryModel
import com.tangem.features.allservices.impl.entries.model.PredictionsEntryModel
import com.tangem.features.allservices.impl.entries.model.UsdAccountEntryModel
import com.tangem.features.allservices.impl.intro.AllServicesIntroModel
import com.tangem.features.allservices.impl.model.AllServicesModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(ModelComponent::class)
internal interface ModelModule {

    @Binds
    @IntoMap
    @ClassKey(AllServicesModel::class)
    fun bindsAllServicesModel(model: AllServicesModel): Model

    @Binds
    @IntoMap
    @ClassKey(AllServicesIntroModel::class)
    fun bindsAllServicesIntroModel(model: AllServicesIntroModel): Model

    @Binds
    @IntoMap
    @ClassKey(CryptoAccountEntryModel::class)
    fun bindsCryptoAccountEntryModel(model: CryptoAccountEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(EarnOfferEntryModel::class)
    fun bindsEarnOfferEntryModel(model: EarnOfferEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(JointAccountEntryModel::class)
    fun bindsJointAccountEntryModel(model: JointAccountEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(MarketEntryModel::class)
    fun bindsMarketEntryModel(model: MarketEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(PacksEntryModel::class)
    fun bindsPacksEntryModel(model: PacksEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(PaymentCardEntryModel::class)
    fun bindsPaymentCardEntryModel(model: PaymentCardEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(PredictionsEntryModel::class)
    fun bindsPredictionsEntryModel(model: PredictionsEntryModel): Model

    @Binds
    @IntoMap
    @ClassKey(UsdAccountEntryModel::class)
    fun bindsUsdAccountEntryModel(model: UsdAccountEntryModel): Model
}