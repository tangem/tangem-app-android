package com.tangem.data.staking

import com.tangem.data.staking.store.StakeKitBalancesStore
import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.staking.model.StakingBalance
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.StakingIntegrationID
import com.tangem.domain.staking.repositories.P2PEthPoolRepository
import com.tangem.domain.staking.repositories.StakeKitRepository
import com.tangem.domain.staking.repositories.StakingRepository
import com.tangem.domain.staking.toggles.StakingFeatureToggles
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.lib.crypto.BlockchainUtils.isCardano
import com.tangem.lib.crypto.BlockchainUtils.isSolana
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOf

import kotlinx.coroutines.withContext

internal class DefaultStakingRepository(
    private val stakeKitRepository: StakeKitRepository,
    private val p2pEthPoolRepository: P2PEthPoolRepository,
    private val stakeKitBalancesStore: StakeKitBalancesStore,
    private val dispatchers: CoroutineDispatcherProvider,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val stakingFeatureToggles: StakingFeatureToggles,
) : StakingRepository {

    private val CryptoCurrency.isJointAccountCurrency: Boolean
        get() = network.derivationPath is Network.DerivationPath.Joint

    override fun getStakingAvailability(
        userWalletId: UserWalletId,
        cryptoCurrency: CryptoCurrency,
    ): Flow<StakingAvailability> = channelFlow {
        val availabilityFlow = when (val source = availabilitySourceOf(userWalletId, cryptoCurrency)) {
            AvailabilitySource.None -> flowOf(StakingAvailability.Unavailable)
            AvailabilitySource.P2PEthPool -> p2pEthPoolRepository.getStakingAvailability()
            is AvailabilitySource.StakeKit -> source.availability(cryptoCurrency)
        }

        availabilityFlow.collect { send(it) }
    }

    override fun getStakingAvailabilityOrLoading(
        userWalletId: UserWalletId,
        cryptoCurrency: CryptoCurrency,
    ): Flow<StakingAvailability?> = channelFlow {
        val availabilityFlow = when (val source = availabilitySourceOf(userWalletId, cryptoCurrency)) {
            AvailabilitySource.None -> flowOf(StakingAvailability.Unavailable)
            AvailabilitySource.P2PEthPool -> p2pEthPoolRepository.getStakingAvailabilityOrLoading()
            is AvailabilitySource.StakeKit -> source.availability(cryptoCurrency)
        }

        availabilityFlow.collect { send(it) }
    }

    override suspend fun getStakingAvailabilitySync(
        userWalletId: UserWalletId,
        cryptoCurrency: CryptoCurrency,
    ): StakingAvailability = when (val source = availabilitySourceOf(userWalletId, cryptoCurrency)) {
        AvailabilitySource.None -> StakingAvailability.Unavailable
        AvailabilitySource.P2PEthPool -> p2pEthPoolRepository.getStakingAvailabilitySync()
        is AvailabilitySource.StakeKit -> stakeKitRepository.getStakingAvailabilitySync(
            source.integration,
            source.rawCurrencyId,
            cryptoCurrency.symbol,
        )
    }

    private fun availabilitySourceOf(userWalletId: UserWalletId, cryptoCurrency: CryptoCurrency): AvailabilitySource {
        if (cryptoCurrency.isJointAccountCurrency) return AvailabilitySource.None

        val stakingIntegration = StakingIntegrationID.create(currencyId = cryptoCurrency.id)
            ?.takeIf(stakingFeatureToggles::isIntegrationEnabled)
            ?: return AvailabilitySource.None

        if (checkForInvalidCardBatch(userWalletId, cryptoCurrency)) return AvailabilitySource.None

        val rawCurrencyId = cryptoCurrency.id.rawCurrencyId ?: return AvailabilitySource.None

        return when (stakingIntegration) {
            StakingIntegrationID.P2PEthPool -> AvailabilitySource.P2PEthPool
            is StakingIntegrationID.StakeKit -> AvailabilitySource.StakeKit(stakingIntegration, rawCurrencyId)
        }
    }

    private fun AvailabilitySource.StakeKit.availability(cryptoCurrency: CryptoCurrency): Flow<StakingAvailability> =
        stakeKitRepository.getStakingAvailability(integration, rawCurrencyId, cryptoCurrency.symbol)

    override suspend fun isAnyTokenStaked(userWalletId: UserWalletId): Boolean {
        return withContext(dispatchers.default) {
            val balances = stakeKitBalancesStore.getAllSyncOrNull(userWalletId) ?: return@withContext false

            val hasDataStakingBalance by lazy {
                balances.any { stakingBalance ->
                    stakingBalance is StakingBalance.Data
                }
            }

            balances.isNotEmpty() && hasDataStakingBalance
        }
    }

    private fun checkForInvalidCardBatch(userWalletId: UserWalletId, cryptoCurrency: CryptoCurrency): Boolean {
        val userWallet = getUserWalletUseCase(userWalletId).getOrNull() ?: return true

        if (userWallet !is UserWallet.Cold) {
            return false
        }

        if (userWallet.scanResponse.productType == ProductType.Note) {
            return true
        }

        val blockchainId = cryptoCurrency.network.rawId
        return when {
            isSolana(blockchainId) -> INVALID_BATCHES_FOR_SOLANA.contains(userWallet.scanResponse.card.batchId)
            isCardano(blockchainId) -> !userWallet.cardTypesResolver.isWallet2()
            else -> false
        }
    }

    companion object {
        private val INVALID_BATCHES_FOR_SOLANA = listOf("AC01", "CB79")
    }
}

private sealed interface AvailabilitySource {

    data object None : AvailabilitySource

    data object P2PEthPool : AvailabilitySource

    data class StakeKit(
        val integration: StakingIntegrationID.StakeKit,
        val rawCurrencyId: CryptoCurrency.RawID,
    ) : AvailabilitySource
}