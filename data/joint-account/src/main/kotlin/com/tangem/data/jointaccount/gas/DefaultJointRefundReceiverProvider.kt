package com.tangem.data.jointaccount.gas

import com.tangem.core.remote.config.ApiEnvironment
import com.tangem.core.remote.config.TangemGatewayApiConfig
import com.tangem.core.remote.config.managers.ApiConfigsManager
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.store.datasource.jointaccount.JointAccountApi
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Reads the treasury from the backend once and remembers it until [invalidate]: every fee estimate, every check of
 * an operation and every history page asks for it.
 */
internal class DefaultJointRefundReceiverProvider @Inject constructor(
    private val jointAccountApi: JointAccountApi,
    private val apiConfigsManager: ApiConfigsManager,
    private val dispatchers: CoroutineDispatcherProvider,
) : JointRefundReceiverProvider {

    private val mutex = Mutex()

    private val remembered = MutableStateFlow<Remembered?>(value = null)

    override suspend fun refundReceiver(): String = mutex.withLock {
        // Each backend environment has its own treasury, and the environment can be switched at runtime
        val environment = apiConfigsManager.getEnvironmentConfig(TangemGatewayApiConfig.TANGEM_TECH_ID).environment
        remembered.value?.takeIf { it.environment == environment }?.let { return@withLock it.address }

        val address = withContext(dispatchers.io) { jointAccountApi.getFeeRecipient().getOrThrow() }
            .feeRecipientAddress
        remembered.value = Remembered(environment = environment, address = address)

        address
    }

    // Under the lock, so a read still on its way cannot remember the address again after it is forgotten
    override suspend fun invalidate() = mutex.withLock { remembered.value = null }

    private class Remembered(val environment: ApiEnvironment, val address: String)
}