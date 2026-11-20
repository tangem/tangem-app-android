package com.tangem.data.collectibles.di

import com.tangem.domain.collectibles.support.CollectiblesSupportChatInfoProvider
import com.tangem.domain.feedback.models.SupportChatInfoProvider
import com.tangem.domain.feedback.models.SupportChatTopic
import com.tangem.domain.feedback.models.SupportChatTopicKey
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface CollectiblesSupportChatModule {

    @Binds
    @Singleton
    @IntoMap
    @SupportChatTopicKey(SupportChatTopic.PACKS)
    fun bindCollectiblesSupportChatInfoProvider(impl: CollectiblesSupportChatInfoProvider): SupportChatInfoProvider
}