package com.tangem.data.jointaccount.di

import com.tangem.data.jointaccount.gas.BlockaidJointBatchGasEstimator
import com.tangem.data.jointaccount.gas.DefaultJointRefundReceiverProvider
import com.tangem.data.jointaccount.gas.EvmJointGasTokenResolver
import com.tangem.domain.jointaccount.gas.JointBatchGasEstimator
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import android.content.Context
import androidx.datastore.dataStoreFile
import com.tangem.core.local.datastore.KotlinxDataStoreSerializer
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.data.jointaccount.address.DefaultJointAccountSafeAddressResolver
import com.tangem.data.jointaccount.address.DefaultJointOwnerAddressResolver
import com.tangem.data.jointaccount.blockaid.DefaultJointOperationBlockaidGate
import com.tangem.data.jointaccount.DefaultJointAccountSupportedNetworksRepository
import com.tangem.data.jointaccount.cleaner.JointAccountUserWalletDataCleaner
import com.tangem.data.jointaccount.converter.JointAccountDMConverter
import com.tangem.data.jointaccount.derivation.DefaultJointOwnerKeysRepository
import com.tangem.data.jointaccount.fetcher.DefaultSingleJointAccountListFetcher
import com.tangem.data.jointaccount.producer.DefaultSingleJointAccountListProducer
import com.tangem.data.jointaccount.safe.DefaultJointBatchPayloadCodec
import com.tangem.data.jointaccount.safe.DefaultJointTransferPayloadCodec
import com.tangem.data.jointaccount.safe.DefaultJointYieldPayloadCodec
import com.tangem.data.jointaccount.safe.DefaultSafeAddressCalculator
import com.tangem.data.jointaccount.repository.DefaultJointAccountRepository
import com.tangem.data.jointaccount.store.JointAccountDM
import com.tangem.data.jointaccount.store.JointAccountsStore
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.jointaccount.address.JointAccountSafeAddressResolver
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.polling.JointAccountPollingCoordinator
import com.tangem.domain.jointaccount.repository.JointAccountSupportedNetworksRepository
import com.tangem.domain.jointaccount.repository.JointOwnerKeysRepository
import com.tangem.data.jointaccount.signing.DefaultJointOperationSigner
import com.tangem.data.jointaccount.signing.DefaultJointSignatureRecoverer
import com.tangem.domain.jointaccount.producer.SingleJointAccountListProducer
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.safe.SafeAddressCalculator
import com.tangem.domain.jointaccount.signing.JointOperationSigner
import com.tangem.domain.jointaccount.signing.JointSignatureRecoverer
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.wallets.usecase.GetWalletLinkStatusUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface JointAccountDataModule {

    @Binds
    @Singleton
    fun bindJointGasTokenResolver(resolver: EvmJointGasTokenResolver): JointGasTokenResolver

    @Binds
    @Singleton
    fun bindJointBatchGasEstimator(estimator: BlockaidJointBatchGasEstimator): JointBatchGasEstimator

    @Binds
    @Singleton
    fun bindJointRefundReceiverProvider(provider: DefaultJointRefundReceiverProvider): JointRefundReceiverProvider

    @Binds
    @Singleton
    fun bindJointBatchPayloadCodec(codec: DefaultJointBatchPayloadCodec): JointBatchPayloadCodec

    @Binds
    @Singleton
    fun bindJointTransferPayloadCodec(codec: DefaultJointTransferPayloadCodec): JointTransferPayloadCodec

    @Binds
    @Singleton
    fun bindJointYieldPayloadCodec(codec: DefaultJointYieldPayloadCodec): JointYieldPayloadCodec

    @Binds
    @Singleton
    fun bindSafeAddressCalculator(calculator: DefaultSafeAddressCalculator): SafeAddressCalculator

    @Binds
    @Singleton
    fun bindSingleJointAccountListProducerFactory(
        factory: DefaultSingleJointAccountListProducer.Factory,
    ): SingleJointAccountListProducer.Factory

    @Binds
    @Singleton
    fun bindSingleJointAccountListFetcher(fetcher: DefaultSingleJointAccountListFetcher): SingleJointAccountListFetcher

    @Binds
    @Singleton
    fun bindJointAccountRepository(repository: DefaultJointAccountRepository): JointAccountRepository

    @Binds
    @Singleton
    fun bindJointAccountSafeAddressResolver(
        resolver: DefaultJointAccountSafeAddressResolver,
    ): JointAccountSafeAddressResolver

    @Binds
    @Singleton
    fun bindJointAccountSupportedNetworksRepository(
        repository: DefaultJointAccountSupportedNetworksRepository,
    ): JointAccountSupportedNetworksRepository

    @Binds
    @Singleton
    fun bindJointOperationSigner(signer: DefaultJointOperationSigner): JointOperationSigner

    @Binds
    @Singleton
    fun bindJointSignatureRecoverer(recoverer: DefaultJointSignatureRecoverer): JointSignatureRecoverer

    @Binds
    @Singleton
    fun bindJointOwnerAddressResolver(resolver: DefaultJointOwnerAddressResolver): JointOwnerAddressResolver

    @Binds
    @Singleton
    fun bindJointOwnerKeysRepository(repository: DefaultJointOwnerKeysRepository): JointOwnerKeysRepository

    @Binds
    @Singleton
    fun bindJointOperationBlockaidGate(gate: DefaultJointOperationBlockaidGate): JointOperationBlockaidGate

    companion object {

        @Provides
        @Singleton
        fun provideJointAccountsStore(
            @ApplicationContext context: Context,
            dataStoreFactory: AppDataStoreFactory,
            converter: JointAccountDMConverter,
            scope: AppCoroutineScope,
        ): JointAccountsStore {
            return JointAccountsStore(
                runtimeStore = RuntimeSharedStore(),
                persistenceDataStore = dataStoreFactory.create(
                    serializer = KotlinxDataStoreSerializer(
                        defaultValue = emptyMap(),
                        serializer = MapSerializer(
                            keySerializer = String.serializer(),
                            valueSerializer = ListSerializer(JointAccountDM.serializer()),
                        ),
                    ),
                    scope = scope,
                    produceFile = { context.dataStoreFile(fileName = "joint_accounts") },
                ),
                converter = converter,
                scope = scope,
            )
        }

        @Provides
        @IntoSet
        fun provideJointAccountUserWalletDataCleaner(impl: JointAccountUserWalletDataCleaner): UserWalletDataCleaner {
            return impl
        }

        @Provides
        @Singleton
        fun provideSingleJointAccountListSupplier(
            factory: SingleJointAccountListProducer.Factory,
        ): SingleJointAccountListSupplier {
            return object : SingleJointAccountListSupplier(
                factory = factory,
                keyCreator = { params -> "joint_account_list_${params.userWalletId.stringValue}" },
            ) {}
        }

        @Provides
        @Singleton
        fun provideJointAccountPollingCoordinator(
            fetcher: SingleJointAccountListFetcher,
            getWalletLinkStatusUseCase: GetWalletLinkStatusUseCase,
            userWalletsListRepository: UserWalletsListRepository,
            appScope: AppCoroutineScope,
        ): JointAccountPollingCoordinator {
            return JointAccountPollingCoordinator(
                fetcher = fetcher,
                isWalletLinked = { userWalletId -> getWalletLinkStatusUseCase(userWalletId) },
                userWalletsListRepository = userWalletsListRepository,
                appScope = appScope,
            )
        }
    }
}