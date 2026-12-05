package com.tangem.features.collectibles.impl.di

import com.tangem.core.decompose.di.ModelComponent
import com.tangem.core.decompose.model.Model
import com.tangem.features.collectibles.impl.discovery.model.CollectiblesDiscoveryModel
import com.tangem.features.collectibles.impl.nftdetails.model.CollectiblesNftDetailsModel
import com.tangem.features.collectibles.impl.activitylog.details.model.CollectiblesActivityDetailsModel
import com.tangem.features.collectibles.impl.activitylog.model.CollectiblesActivityLogModel
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryModel
import com.tangem.features.collectibles.impl.machinedetails.model.CollectiblesMachineDetailsModel
import com.tangem.features.collectibles.impl.main.model.CollectiblesMainModel
import com.tangem.features.collectibles.impl.onboarding.model.CollectiblesOnboardingModel
import com.tangem.features.collectibles.impl.packopenfailed.model.CollectiblesPackOpenFailedModel
import com.tangem.features.collectibles.impl.packopening.model.CollectiblesPackOpeningModel
import com.tangem.features.collectibles.impl.stories.model.CollectiblesStoriesModel
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(ModelComponent::class)
internal interface CollectiblesModelModule {

    @Binds
    @IntoMap
    @ClassKey(CollectiblesOnboardingModel::class)
    fun bindCollectiblesOnboardingModel(impl: CollectiblesOnboardingModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesStoriesModel::class)
    fun bindCollectiblesStoriesModel(impl: CollectiblesStoriesModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesMainModel::class)
    fun bindCollectiblesMainModel(impl: CollectiblesMainModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesDiscoveryModel::class)
    fun bindCollectiblesDiscoveryModel(impl: CollectiblesDiscoveryModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesMachineDetailsModel::class)
    fun bindCollectiblesMachineDetailsModel(impl: CollectiblesMachineDetailsModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesPackOpeningModel::class)
    fun bindCollectiblesPackOpeningModel(impl: CollectiblesPackOpeningModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesPackOpenFailedModel::class)
    fun bindCollectiblesPackOpenFailedModel(impl: CollectiblesPackOpenFailedModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesActivityLogModel::class)
    fun bindCollectiblesActivityLogModel(impl: CollectiblesActivityLogModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesActivityDetailsModel::class)
    fun bindCollectiblesActivityDetailsModel(impl: CollectiblesActivityDetailsModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesInventoryModel::class)
    fun bindCollectiblesInventoryModel(impl: CollectiblesInventoryModel): Model

    @Binds
    @IntoMap
    @ClassKey(CollectiblesNftDetailsModel::class)
    fun bindCollectiblesNftDetailsModel(impl: CollectiblesNftDetailsModel): Model
}