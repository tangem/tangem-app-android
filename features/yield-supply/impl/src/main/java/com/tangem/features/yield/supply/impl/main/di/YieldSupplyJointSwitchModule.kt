package com.tangem.features.yield.supply.impl.main.di

import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointOperationSubjectResolver
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.GetJointYieldSwitchUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object YieldSupplyJointSwitchModule {

    @Provides
    @Singleton
    fun provideGetJointYieldSwitchUseCase(
        supplier: SingleJointAccountListSupplier,
        subjectResolver: JointOperationSubjectResolver,
        networkReader: JointNetworkReader,
    ): GetJointYieldSwitchUseCase {
        return GetJointYieldSwitchUseCase(
            jointAccountListSupplier = supplier,
            subjectResolver = subjectResolver,
            networkReader = networkReader,
        )
    }
}