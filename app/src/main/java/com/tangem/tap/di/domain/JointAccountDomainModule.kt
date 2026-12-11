package com.tangem.tap.di.domain

import com.tangem.domain.account.fetcher.SingleAccountListFetcher
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.JointBatchGasEstimator
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.jointaccount.repository.JointAccountSupportedNetworksRepository
import com.tangem.domain.jointaccount.repository.JointOwnerKeysRepository
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import com.tangem.domain.jointaccount.safe.JointOperationSignersResolver
import com.tangem.domain.jointaccount.safe.JointOperationSubjectResolver
import com.tangem.domain.jointaccount.safe.JointOperationTransferResolver
import com.tangem.domain.jointaccount.safe.JointOperationYieldResolver
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.JointOperationCallsReader
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldIntentFactory
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.safe.SafeAddressCalculator
import com.tangem.domain.jointaccount.safe.SafeCompositionChecker
import com.tangem.domain.jointaccount.signing.JointAccountSigner
import com.tangem.domain.jointaccount.signing.JointOperationSigner
import com.tangem.domain.jointaccount.signing.JointSignatureRecoverer
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.ConfirmJointAccountUseCase
import com.tangem.domain.jointaccount.usecase.CreateJointAccountUseCase
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase
import com.tangem.domain.jointaccount.usecase.JointOperationPayloadFactory
import com.tangem.domain.jointaccount.usecase.GetJointAccountInvitePreviewUseCase
import com.tangem.domain.jointaccount.usecase.IssueJointAccountInviteUseCase
import com.tangem.domain.jointaccount.usecase.GetJointAccountSupportedNetworksUseCase
import com.tangem.domain.jointaccount.usecase.GetJointOperationSlotUseCase
import com.tangem.domain.jointaccount.usecase.GetMissingJointOwnerKeysCountUseCase
import com.tangem.domain.jointaccount.usecase.GetPendingJointOperationsUseCase
import com.tangem.domain.jointaccount.usecase.JoinJointAccountUseCase
import com.tangem.domain.jointaccount.usecase.RejectJointOperationUseCase
import com.tangem.domain.jointaccount.usecase.SignJointOperationUseCase
import com.tangem.domain.jointaccount.verifier.JointAccountCompositionVerifier
import com.tangem.domain.jointaccount.verifier.JointOperationDisplayGate
import com.tangem.domain.jointaccount.verifier.JointOperationVerifier
import com.tangem.tap.domain.jointaccount.DefaultJointAccountSigner
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Suppress("TooManyFunctions", "LargeClass")
@Module
@InstallIn(SingletonComponent::class)
internal object JointAccountDomainModule {

    @Provides
    @Singleton
    fun provideGetJointAccountSupportedNetworksUseCase(
        repository: JointAccountSupportedNetworksRepository,
    ): GetJointAccountSupportedNetworksUseCase {
        return GetJointAccountSupportedNetworksUseCase(repository)
    }

    @Provides
    @Singleton
    fun provideIssueJointAccountInviteUseCase(
        repository: JointAccountRepository,
        fetcher: SingleJointAccountListFetcher,
    ): IssueJointAccountInviteUseCase {
        return IssueJointAccountInviteUseCase(repository = repository, fetcher = fetcher)
    }

    @Provides
    @Singleton
    fun provideJointAccountSigner(signer: DefaultJointAccountSigner): JointAccountSigner = signer

    @Provides
    @Singleton
    fun provideCreateJointAccountUseCase(
        repository: JointAccountRepository,
        signer: JointAccountSigner,
        fetcher: SingleJointAccountListFetcher,
        supplier: SingleJointAccountListSupplier,
        accountListFetcher: SingleAccountListFetcher,
    ): CreateJointAccountUseCase {
        return CreateJointAccountUseCase(
            repository = repository,
            signer = signer,
            fetcher = fetcher,
            supplier = supplier,
            accountListFetcher = accountListFetcher,
        )
    }

    @Provides
    @Singleton
    fun provideGetJointAccountInvitePreviewUseCase(
        repository: JointAccountRepository,
    ): GetJointAccountInvitePreviewUseCase {
        return GetJointAccountInvitePreviewUseCase(repository)
    }

    @Provides
    @Singleton
    fun provideRejectJointOperationUseCase(
        repository: JointAccountRepository,
        fetcher: SingleJointAccountListFetcher,
        supplier: SingleJointAccountListSupplier,
        networkReader: JointNetworkReader,
    ): RejectJointOperationUseCase {
        return RejectJointOperationUseCase(
            repository = repository,
            fetcher = fetcher,
            supplier = supplier,
            networkReader = networkReader,
        )
    }

    @Provides
    @Singleton
    fun provideConfirmJointAccountUseCase(
        repository: JointAccountRepository,
        signer: JointAccountSigner,
        fetcher: SingleJointAccountListFetcher,
        supplier: SingleJointAccountListSupplier,
        safeAddressCalculator: SafeAddressCalculator,
    ): ConfirmJointAccountUseCase {
        return ConfirmJointAccountUseCase(
            repository = repository,
            signer = signer,
            fetcher = fetcher,
            supplier = supplier,
            safeAddressCalculator = safeAddressCalculator,
        )
    }

    @Provides
    @Singleton
    fun provideSafeTxGasBuilder(
        networkReader: JointNetworkReader,
        refundReceiverProvider: JointRefundReceiverProvider,
        batchGasEstimator: JointBatchGasEstimator,
        batchCodec: JointBatchPayloadCodec,
        yieldCodec: JointYieldPayloadCodec,
    ): SafeTxGasBuilder {
        return SafeTxGasBuilder(
            networkReader = networkReader,
            refundReceiverProvider = refundReceiverProvider,
            batchGasEstimator = batchGasEstimator,
            batchCodec = batchCodec,
            yieldCodec = yieldCodec,
        )
    }

    @Provides
    @Singleton
    fun provideSafeCompositionChecker(
        networkReader: JointNetworkReader,
        safeAddressCalculator: SafeAddressCalculator,
    ): SafeCompositionChecker {
        return SafeCompositionChecker(
            networkReader = networkReader,
            safeAddressCalculator = safeAddressCalculator,
        )
    }

    @Provides
    @Singleton
    fun provideCreateJointOperationUseCase(
        repository: JointAccountRepository,
        signer: JointOperationSigner,
        fetcher: SingleJointAccountListFetcher,
        supplier: SingleJointAccountListSupplier,
        gasBuilder: SafeTxGasBuilder,
        compositionChecker: SafeCompositionChecker,
        networkReader: JointNetworkReader,
        payloadFactory: JointOperationPayloadFactory,
        callsReader: JointOperationCallsReader,
        blockaidGate: JointOperationBlockaidGate,
        ownerAddressResolver: JointOwnerAddressResolver,
        supportedNetworksRepository: JointAccountSupportedNetworksRepository,
        refundReceiverProvider: JointRefundReceiverProvider,
    ): CreateJointOperationUseCase {
        return CreateJointOperationUseCase(
            repository = repository,
            signer = signer,
            fetcher = fetcher,
            supplier = supplier,
            gasBuilder = gasBuilder,
            compositionChecker = compositionChecker,
            networkReader = networkReader,
            payloadFactory = payloadFactory,
            callsReader = callsReader,
            blockaidGate = blockaidGate,
            ownerAddressResolver = ownerAddressResolver,
            supportedNetworksRepository = supportedNetworksRepository,
            refundReceiverProvider = refundReceiverProvider,
        )
    }

    @Provides
    @Singleton
    fun provideJointOperationPayloadFactory(
        payloadCodec: JointTransferPayloadCodec,
        batchCodec: JointBatchPayloadCodec,
        yieldCodec: JointYieldPayloadCodec,
    ): JointOperationPayloadFactory = JointOperationPayloadFactory(
        payloadCodec = payloadCodec,
        batchCodec = batchCodec,
        yieldCodec = yieldCodec,
    )

    @Provides
    @Singleton
    fun provideJointYieldIntentFactory(networkReader: JointNetworkReader): JointYieldIntentFactory {
        return JointYieldIntentFactory(networkReader = networkReader)
    }

    @Provides
    @Singleton
    fun provideJointAccountCompositionVerifier(
        ownerAddressResolver: JointOwnerAddressResolver,
        safeAddressCalculator: SafeAddressCalculator,
        signatureRecoverer: JointSignatureRecoverer,
    ): JointAccountCompositionVerifier = JointAccountCompositionVerifier(
        ownerAddressResolver = ownerAddressResolver,
        safeAddressCalculator = safeAddressCalculator,
        signatureRecoverer = signatureRecoverer,
    )

    @Provides
    @Singleton
    fun provideJointOperationVerifier(
        payloadCodec: JointTransferPayloadCodec,
        batchCodec: JointBatchPayloadCodec,
        yieldCodec: JointYieldPayloadCodec,
        safeAddressCalculator: SafeAddressCalculator,
        signatureRecoverer: JointSignatureRecoverer,
    ): JointOperationVerifier = JointOperationVerifier(
        payloadCodec = payloadCodec,
        batchCodec = batchCodec,
        yieldCodec = yieldCodec,
        safeAddressCalculator = safeAddressCalculator,
        signatureRecoverer = signatureRecoverer,
    )

    @Provides
    @Singleton
    fun provideJointOperationDisplayGate(
        verifier: JointOperationVerifier,
        compositionVerifier: JointAccountCompositionVerifier,
        refundReceiverProvider: JointRefundReceiverProvider,
        gasTokenResolver: JointGasTokenResolver,
        networkReader: JointNetworkReader,
    ): JointOperationDisplayGate = JointOperationDisplayGate(
        verifier = verifier,
        compositionVerifier = compositionVerifier,
        refundReceiverProvider = refundReceiverProvider,
        gasTokenResolver = gasTokenResolver,
        networkReader = networkReader,
    )

    @Provides
    @Singleton
    fun provideJointOperationCallsReader(
        batchCodec: JointBatchPayloadCodec,
        yieldCodec: JointYieldPayloadCodec,
    ): JointOperationCallsReader = JointOperationCallsReader(batchCodec = batchCodec, yieldCodec = yieldCodec)

    @Provides
    @Singleton
    fun provideJointOperationTransferResolver(
        payloadCodec: JointTransferPayloadCodec,
        callsReader: JointOperationCallsReader,
    ): JointOperationTransferResolver {
        return JointOperationTransferResolver(payloadCodec = payloadCodec, callsReader = callsReader)
    }

    @Provides
    @Singleton
    fun provideJointOperationYieldResolver(
        callsReader: JointOperationCallsReader,
        yieldCodec: JointYieldPayloadCodec,
    ): JointOperationYieldResolver = JointOperationYieldResolver(callsReader = callsReader, yieldCodec = yieldCodec)

    @Provides
    @Singleton
    fun provideJointOperationSignersResolver(): JointOperationSignersResolver = JointOperationSignersResolver()

    @Provides
    @Singleton
    fun provideJointOperationSubjectResolver(
        transferResolver: JointOperationTransferResolver,
        yieldResolver: JointOperationYieldResolver,
        displayGate: JointOperationDisplayGate,
        featureToggles: JointAccountFeatureToggles,
    ): JointOperationSubjectResolver = JointOperationSubjectResolver(
        transferResolver = transferResolver,
        yieldResolver = yieldResolver,
        displayGate = displayGate,
        isYieldModeEnabled = { featureToggles.isJointAccountYieldModeEnabled },
    )

    @Provides
    @Singleton
    fun provideGetPendingJointOperationsUseCase(
        supplier: SingleJointAccountListSupplier,
        subjectResolver: JointOperationSubjectResolver,
        signersResolver: JointOperationSignersResolver,
        ownerAddressResolver: JointOwnerAddressResolver,
        networkReader: JointNetworkReader,
    ): GetPendingJointOperationsUseCase {
        return GetPendingJointOperationsUseCase(
            jointAccountListSupplier = supplier,
            subjectResolver = subjectResolver,
            signersResolver = signersResolver,
            ownerAddressResolver = ownerAddressResolver,
            networkReader = networkReader,
        )
    }

    @Provides
    @Singleton
    fun provideGetJointOperationSlotUseCase(
        supplier: SingleJointAccountListSupplier,
        fetcher: SingleJointAccountListFetcher,
        networkReader: JointNetworkReader,
    ): GetJointOperationSlotUseCase {
        return GetJointOperationSlotUseCase(supplier = supplier, fetcher = fetcher, networkReader = networkReader)
    }

    @Provides
    @Singleton
    fun provideSignJointOperationUseCase(
        repository: JointAccountRepository,
        signer: JointOperationSigner,
        fetcher: SingleJointAccountListFetcher,
        supplier: SingleJointAccountListSupplier,
        verifier: JointOperationVerifier,
        blockaidGate: JointOperationBlockaidGate,
        ownerAddressResolver: JointOwnerAddressResolver,
        networkReader: JointNetworkReader,
        compositionChecker: SafeCompositionChecker,
        refundReceiverProvider: JointRefundReceiverProvider,
        gasTokenResolver: JointGasTokenResolver,
        compositionVerifier: JointAccountCompositionVerifier,
        supportedNetworksRepository: JointAccountSupportedNetworksRepository,
    ): SignJointOperationUseCase {
        return SignJointOperationUseCase(
            repository = repository,
            signer = signer,
            fetcher = fetcher,
            supplier = supplier,
            verifier = verifier,
            blockaidGate = blockaidGate,
            ownerAddressResolver = ownerAddressResolver,
            networkReader = networkReader,
            compositionChecker = compositionChecker,
            refundReceiverProvider = refundReceiverProvider,
            gasTokenResolver = gasTokenResolver,
            compositionVerifier = compositionVerifier,
            supportedNetworksRepository = supportedNetworksRepository,
        )
    }

    @Provides
    @Singleton
    fun provideJoinJointAccountUseCase(
        repository: JointAccountRepository,
        signer: JointAccountSigner,
        fetcher: SingleJointAccountListFetcher,
        accountListFetcher: SingleAccountListFetcher,
    ): JoinJointAccountUseCase {
        return JoinJointAccountUseCase(
            repository = repository,
            signer = signer,
            fetcher = fetcher,
            accountListFetcher = accountListFetcher,
        )
    }

    @Provides
    @Singleton
    fun provideGetMissingJointOwnerKeysCountUseCase(
        repository: JointOwnerKeysRepository,
    ): GetMissingJointOwnerKeysCountUseCase {
        return GetMissingJointOwnerKeysCountUseCase(repository)
    }
}