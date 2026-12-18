package com.tangem.data.staking

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.right
import com.tangem.data.staking.converters.ethpool.*
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.grow.datasource.ethpool.P2PEthPoolApi
import com.tangem.grow.datasource.ethpool.models.request.P2PEthPoolBroadcastRequest
import com.tangem.grow.datasource.ethpool.models.request.P2PEthPoolTransactionRequest
import com.tangem.grow.datasource.ethpool.models.response.P2PEthPoolResponse
import com.tangem.grow.datasource.ethpool.models.response.P2PEthPoolTransactionResponse
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.data.staking.store.P2PEthPoolFetchStateStore
import com.tangem.data.staking.store.P2PEthPoolRegionBlockedStore
import com.tangem.datasource.local.token.P2PEthPoolVaultsStore
import com.tangem.data.staking.store.P2PVaultLimitsStore
import com.tangem.store.datasource.txhistory.db.dao.P2PEthPoolVaultDao
import com.tangem.domain.staking.model.ethpool.P2PEthPoolStakingAccount
import com.tangem.domain.staking.model.P2PEthPoolIntegration
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.domain.staking.model.StakingOption
import com.tangem.domain.staking.model.ethpool.P2PEthPoolBroadcastResult
import com.tangem.domain.staking.model.ethpool.P2PEthPoolNetwork
import com.tangem.domain.staking.model.ethpool.P2PEthPoolStakingConfig
import com.tangem.domain.staking.model.ethpool.P2PEthPoolUnsignedTx
import com.tangem.domain.staking.model.ethpool.P2PEthPoolVault
import com.tangem.domain.staking.model.ethpool.VaultLimitInfo
import com.tangem.domain.staking.model.stakekit.StakingError
import com.tangem.domain.staking.repositories.P2PEthPoolRepository
import com.tangem.domain.staking.toggles.StakingFeatureToggles
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * P2PEthPool staking repository implementation
 */
@Suppress("LongParameterList")
internal class DefaultP2PEthPoolRepository(
    private val p2pEthPoolApi: P2PEthPoolApi,
    private val p2pEthPoolVaultsStore: P2PEthPoolVaultsStore,
    private val p2pVaultLimitsStore: P2PVaultLimitsStore,
    private val p2pEthPoolVaultDao: P2PEthPoolVaultDao,
    private val tangemTechApi: TangemTechApi,
    private val dispatchers: CoroutineDispatcherProvider,
    private val stakingFeatureToggles: StakingFeatureToggles,
    private val p2pEthPoolRegionBlockedStore: P2PEthPoolRegionBlockedStore,
    private val p2pEthPoolFetchStateStore: P2PEthPoolFetchStateStore,
) : P2PEthPoolRepository {

    private val vaultConverter = P2PEthPoolVaultConverter
    private val accountConverter = P2PEthPoolStakingAccountConverter
    private val broadcastResultConverter = P2PEthPoolBroadcastResultConverter
    private val errorConverter = P2PEthPoolErrorConverter

    /**
     * Handles P2PEthPool API response with error checking and result extraction.
     * Reduces duplication across all API call methods.
     */
    private inline fun <T, R> Raise<StakingError>.handleApiResponse(
        response: ApiResponse<P2PEthPoolResponse<T>>,
        transform: (T) -> R,
    ): R = when (response) {
        is ApiResponse.Success -> {
            val data = response.data
            ensure(data.error == null) {
                errorConverter.convertFromErrorDetails(requireNotNull(data.error))
            }
            val result = requireNotNull(data.result) { "Result is null in successful response" }
            transform(result)
        }
        is ApiResponse.Error -> raise(StakingError.UnknownError(response.cause))
    }

    override suspend fun fetchVaults(network: P2PEthPoolNetwork): Either<StakingError, Unit> {
        if (!stakingFeatureToggles.isIntegrationEnabled(StakingIntegrationID.P2PEthPool)) {
            p2pEthPoolRegionBlockedStore.store(false)
            p2pEthPoolVaultsStore.store(emptyList())
            p2pEthPoolFetchStateStore.update { it.copy(isVaultsAnswered = true) }
            return Unit.right()
        }

        val fetched = getVaults(network)
            .onLeft { error ->
                TangemLogger.e("Error fetching P2PEthPool vaults: $error")
                p2pEthPoolRegionBlockedStore.store(error.isRegionBlocked())
            }
            .onRight { p2pEthPoolRegionBlockedStore.store(false) }

        p2pEthPoolVaultsStore.store(fetched.getOrElse { emptyList() })
        p2pEthPoolFetchStateStore.update { it.copy(isVaultsAnswered = true) }

        return fetched.map { }
    }

    private fun StakingError.isRegionBlocked(): Boolean {
        val httpException = (this as? StakingError.UnknownError)?.exception as? ApiResponseError.HttpException
        return httpException?.code == ApiResponseError.HttpException.Code.UNAVAILABLE_FOR_LEGAL_REASONS
    }

    override suspend fun getVaults(network: P2PEthPoolNetwork): Either<StakingError, List<P2PEthPoolVault>> = either {
        withContext(dispatchers.io) {
            val vaultDtos = handleApiResponse(p2pEthPoolApi.getVaults(network.value)) { result -> result.vaults }

            p2pEthPoolVaultDao.upsert(vaultDtos.map(P2PEthPoolVaultEntityConverter::convert))

            vaultDtos
                .map { vaultConverter.convert(it) }
                .filter { it.vaultAddress.lowercase() !in P2PEthPoolStakingConfig.TEST_VAULT_ADDRESSES }
        }
    }

    override fun getPersistedVaultsFlow(): Flow<List<P2PEthPoolVault>> {
        return p2pEthPoolVaultDao.getAllAsFlow().map { entities ->
            entities.map(vaultConverter::convertFromEntity)
        }
    }

    override suspend fun createDepositTransaction(
        network: P2PEthPoolNetwork,
        delegatorAddress: String,
        vaultAddress: String,
        amount: String,
    ): Either<StakingError, P2PEthPoolUnsignedTx> = createStakingTransaction(
        network = network,
        delegatorAddress = delegatorAddress,
        vaultAddress = vaultAddress,
        amount = amount,
        apiCall = p2pEthPoolApi::createDepositTransaction,
    )

    override suspend fun createUnstakeTransaction(
        network: P2PEthPoolNetwork,
        delegatorAddress: String,
        vaultAddress: String,
        amount: String,
    ): Either<StakingError, P2PEthPoolUnsignedTx> = createStakingTransaction(
        network = network,
        delegatorAddress = delegatorAddress,
        vaultAddress = vaultAddress,
        amount = amount,
        apiCall = p2pEthPoolApi::createUnstakeTransaction,
    )

    override suspend fun createWithdrawTransaction(
        network: P2PEthPoolNetwork,
        delegatorAddress: String,
        vaultAddress: String,
        amount: String,
    ): Either<StakingError, P2PEthPoolUnsignedTx> = createStakingTransaction(
        network = network,
        delegatorAddress = delegatorAddress,
        vaultAddress = vaultAddress,
        amount = amount,
        apiCall = p2pEthPoolApi::createWithdrawTransaction,
    )

    private suspend fun createStakingTransaction(
        network: P2PEthPoolNetwork,
        delegatorAddress: String,
        vaultAddress: String,
        amount: String,
        apiCall:
        suspend (
            String,
            P2PEthPoolTransactionRequest,
        ) -> ApiResponse<P2PEthPoolResponse<P2PEthPoolTransactionResponse>>,
    ): Either<StakingError, P2PEthPoolUnsignedTx> = either {
        withContext(dispatchers.io) {
            val requestBody = P2PEthPoolTransactionRequest(
                delegatorAddress = delegatorAddress,
                vaultAddress = vaultAddress,
                amount = amount.toBigDecimalOrNull()
                    ?: raise(StakingError.InvalidAmount("Invalid amount format: $amount")),
            )
            handleApiResponse(apiCall(network.value, requestBody)) { result ->
                P2PEthPoolUnsignedTxConverter.convert(result.unsignedTransaction)
            }
        }
    }

    override suspend fun broadcastTransaction(
        network: P2PEthPoolNetwork,
        signedTransaction: String,
    ): Either<StakingError, P2PEthPoolBroadcastResult> = either {
        withContext(dispatchers.io) {
            val requestBody = P2PEthPoolBroadcastRequest(signedTransaction = signedTransaction)
            handleApiResponse(p2pEthPoolApi.broadcastTransaction(network.value, requestBody)) { result ->
                broadcastResultConverter.convert(result)
            }
        }
    }

    override suspend fun getAccountInfo(
        network: P2PEthPoolNetwork,
        delegatorAddress: String,
        vaultAddress: String,
    ): Either<StakingError, P2PEthPoolStakingAccount> = either {
        withContext(dispatchers.io) {
            handleApiResponse(
                p2pEthPoolApi.getAccountInfo(network.value, delegatorAddress, vaultAddress),
            ) { result ->
                accountConverter.convert(result)
            }
        }
    }

    override fun getVaultsFlow(): Flow<List<P2PEthPoolVault>> {
        return p2pEthPoolVaultsStore.get()
    }

    override fun getStakingAvailability(): Flow<StakingAvailability> {
        return combine(
            getVaultsFlow().distinctUntilChanged(),
            getVaultLimitsFlow().distinctUntilChanged(),
            p2pEthPoolRegionBlockedStore.get(),
        ) { vaults, limits, regionBlocked ->
            availabilityOf(vaults = vaults, limits = limits, isRegionBlocked = regionBlocked)
        }.distinctUntilChanged()
    }

    /** The flows only trigger a read: the answers go first, as a fetch stores its data before its answer */
    override fun getStakingAvailabilityOrLoading(): Flow<StakingAvailability?> = combine(
        flow = getVaultsFlow(),
        flow2 = getVaultLimitsFlow(),
        flow3 = p2pEthPoolRegionBlockedStore.get(),
        flow4 = p2pEthPoolFetchStateStore.get(),
    ) { _, _, _, _ ->
        val answers = p2pEthPoolFetchStateStore.get().value
        val isRegionBlocked = p2pEthPoolRegionBlockedStore.getSyncOrNull() == true
        val vaults = getVaultsSync()
        val limits = getVaultLimitsSyncOrNull()
        val isLoading = !isRegionBlocked &&
            (vaults.isEmpty() && !answers.isVaultsAnswered || limits == null && !answers.isLimitsAnswered)

        if (isLoading) null else availabilityOf(vaults = vaults, limits = limits, isRegionBlocked = isRegionBlocked)
    }.distinctUntilChanged()

    override suspend fun getStakingAvailabilitySync(): StakingAvailability {
        if (p2pEthPoolRegionBlockedStore.getSyncOrNull() == true) return StakingAvailability.RegionUnavailable
        val vaults = getVaultsSync()
        if (vaults.isEmpty()) return StakingAvailability.TemporaryUnavailable
        val limits = getVaultLimitsSyncOrNull() ?: return StakingAvailability.TemporaryUnavailable

        return availabilityOf(vaults = vaults, limits = limits, isRegionBlocked = false)
    }

    private fun availabilityOf(
        vaults: List<P2PEthPoolVault>,
        limits: Map<String, VaultLimitInfo>?,
        isRegionBlocked: Boolean,
    ): StakingAvailability = when {
        isRegionBlocked -> StakingAvailability.RegionUnavailable
        vaults.isEmpty() || limits == null -> StakingAvailability.TemporaryUnavailable
        P2PEthPoolIntegration(StakingIntegrationID.P2PEthPool, vaults, limits).areAllTargetsFull ->
            StakingAvailability.Full(StakingOption.P2PEthPool(vaults))
        else -> StakingAvailability.Available(StakingOption.P2PEthPool(vaults))
    }

    override suspend fun getVaultsSync(): List<P2PEthPoolVault> {
        return p2pEthPoolVaultsStore.getSync()
    }

    override suspend fun fetchVaultLimits(): Either<StakingError, Unit> = runSuspendCatching {
        val response = withContext(dispatchers.io) {
            tangemTechApi.getCoinsSettings().getOrThrow()
        }
        val vaults = response.staking?.vaults.orEmpty()
        val limits = vaults
            .mapNotNull { vault ->
                val limit = vault.limit ?: return@mapNotNull null
                vault.vaultAddress.lowercase() to VaultLimitInfo(
                    limit = limit,
                    coefficient = vault.coefficient,
                )
            }
            .toMap()
        p2pVaultLimitsStore.store(limits)
    }.onFailure { e ->
        TangemLogger.e("Error fetching P2P vault limits: ${e.message}", e)
    }.fold(
        onSuccess = { Unit.right() },
        onFailure = { StakingError.UnknownError(it).left() },
    ).also { p2pEthPoolFetchStateStore.update { state -> state.copy(isLimitsAnswered = true) } }

    override fun getVaultLimitsFlow(): Flow<Map<String, VaultLimitInfo>?> {
        return p2pVaultLimitsStore.get()
    }

    override suspend fun getVaultLimitsSyncOrNull(): Map<String, VaultLimitInfo>? {
        return p2pVaultLimitsStore.getSyncOrNull()
    }
}