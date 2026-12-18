package com.tangem.tap.di.domain

import android.content.Context
import com.tangem.domain.feedback.GetSupportChatLogsUseCase
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SaveBlockchainErrorUseCase
import com.tangem.domain.feedback.SendBackupProblemEmailUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.SupportChatInfoProvider
import com.tangem.domain.feedback.models.SupportChatTopic
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.repository.FeedbackRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object FeedbackDomainModule {

    @Provides
    @Singleton
    fun provideGetCardInfoUseCase(feedbackRepository: FeedbackRepository): GetWalletMetaInfoUseCase {
        return GetWalletMetaInfoUseCase(feedbackRepository = feedbackRepository)
    }

    @Provides
    @Singleton
    fun provideGetFeedbackEmailUseCase(
        feedbackRepository: FeedbackRepository,
        @ApplicationContext context: Context,
    ): SendFeedbackEmailUseCase {
        return SendFeedbackEmailUseCase(
            feedbackRepository = feedbackRepository,
            resources = context.resources,
        )
    }

    @Provides
    @Singleton
    fun providePaySupportRouting(): PaySupportRouting {
        return PaySupportRouting()
    }

    @Provides
    @Singleton
    fun provideSaveBlockchainErrorUseCase(feedbackRepository: FeedbackRepository): SaveBlockchainErrorUseCase {
        return SaveBlockchainErrorUseCase(feedbackRepository = feedbackRepository)
    }

    @Provides
    @Singleton
    fun provideSendBackupProblemEmailUseCase(
        getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
        sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    ): SendBackupProblemEmailUseCase {
        return SendBackupProblemEmailUseCase(
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
        )
    }

    @Provides
    @Singleton
    fun provideGetSupportChatLogsUseCase(
        feedbackRepository: FeedbackRepository,
        infoProviders: Map<SupportChatTopic, @JvmSuppressWildcards SupportChatInfoProvider>,
    ): GetSupportChatLogsUseCase {
        return GetSupportChatLogsUseCase(feedbackRepository = feedbackRepository, infoProviders = infoProviders)
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SupportChatInfoProvidersModule {

    @Multibinds
    fun supportChatInfoProviders(): Map<SupportChatTopic, SupportChatInfoProvider>
}