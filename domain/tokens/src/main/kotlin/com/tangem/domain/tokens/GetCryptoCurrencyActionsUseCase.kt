package com.tangem.domain.tokens

import com.tangem.domain.core.lce.Lce
import com.tangem.domain.exchange.RampStateManager
import com.tangem.domain.jointaccount.repository.JointAccountSupportedNetworksRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.stories.StoriesRepository
import com.tangem.domain.stories.models.StoryContent
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.repositories.StakingRepository
import com.tangem.domain.tokens.actions.CommonActionsFactory
import com.tangem.domain.tokens.actions.JointAccountActionsFactory
import com.tangem.domain.tokens.actions.MissedDerivationsActionsFactory
import com.tangem.domain.tokens.actions.OutdatedDataActionsFactory
import com.tangem.domain.tokens.actions.UnreachableActionsFactory
import com.tangem.domain.tokens.model.TokenActionsState
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.yield.supply.models.YieldSupplyAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

/**
 * Use case for retrieving actions available for a specific cryptocurrency in a user's wallet.
 *
 * @property rampManager       the manager for handling ramp state operations
 * @param walletManagersFacade the facade for managing wallet operations
 * @property stakingRepository the repository for staking-related data
 * @property storiesRepository   the repository for stories content
 * @property dispatchers       the coroutine dispatcher provider for managing concurrency
 */
class GetCryptoCurrencyActionsUseCase(
    private val rampManager: RampStateManager,
    walletManagersFacade: WalletManagersFacade,
    private val stakingRepository: StakingRepository,
    private val storiesRepository: StoriesRepository,
    private val dispatchers: CoroutineDispatcherProvider,
    jointSupportedNetworksRepository: JointAccountSupportedNetworksRepository,
) {

    private val unreachableActionsFactory = UnreachableActionsFactory(
        walletManagersFacade = walletManagersFacade,
        rampStateManager = rampManager,
    )

    private val outdatedDataActionsFactory = OutdatedDataActionsFactory(
        walletManagersFacade = walletManagersFacade,
        rampStateManager = rampManager,
    )

    private val commonActionsFactory = CommonActionsFactory(
        walletManagersFacade = walletManagersFacade,
        rampStateManager = rampManager,
    )
    private val jointAccountActionsFactory = JointAccountActionsFactory(
        walletManagersFacade = walletManagersFacade,
        rampStateManager = rampManager,
        supportedNetworksRepository = jointSupportedNetworksRepository,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(
        userWallet: UserWallet,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        yieldSupplyAvailability: YieldSupplyAvailability = YieldSupplyAvailability.Unavailable,
    ): Flow<TokenActionsState> {
        return when {
            cryptoCurrencyStatus.currency.isJoint -> {
                combine(
                    flow = getStakingAvailabilityFlow(
                        userWalletId = userWallet.walletId,
                        currency = cryptoCurrencyStatus.currency,
                    ),
                    flow2 = isExpressUnreachableFlow(userWalletId = userWallet.walletId),
                ) { stakingAvailability, isExpressUnreachable ->
                    jointAccountActionsFactory.create(
                        userWallet = userWallet,
                        cryptoCurrencyStatus = cryptoCurrencyStatus,
                        stakingAvailability = stakingAvailability,
                        isExpressUnreachable = isExpressUnreachable,
                    )
                }
            }
            cryptoCurrencyStatus.value is CryptoCurrencyStatus.MissedDerivation -> {
                flowOf(value = MissedDerivationsActionsFactory.create())
            }
            cryptoCurrencyStatus.value is CryptoCurrencyStatus.Unreachable -> {
                flow {
                    val actions = unreachableActionsFactory.create(
                        userWallet = userWallet,
                        cryptoCurrencyStatus = cryptoCurrencyStatus,
                    )

                    emit(actions)
                }
            }
            cryptoCurrencyStatus.value.sources.total != StatusSource.ACTUAL -> {
                getStakingAvailabilityFlow(
                    userWalletId = userWallet.walletId,
                    currency = cryptoCurrencyStatus.currency,
                )
                    .mapLatest { stakingAvailability ->
                        outdatedDataActionsFactory.create(
                            userWallet = userWallet,
                            cryptoCurrencyStatus = cryptoCurrencyStatus,
                            stakingAvailability = stakingAvailability,
                            yieldSupplyAvailability = yieldSupplyAvailability,
                        )
                    }
            }
            else -> getCommonActionsFlow(
                userWallet = userWallet,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                yieldSupplyAvailability = yieldSupplyAvailability,
            )
        }
            .map { states ->
                TokenActionsState(
                    walletId = userWallet.walletId,
                    cryptoCurrencyStatus = cryptoCurrencyStatus,
                    states = states.toList(),
                )
            }
            .flowOn(dispatchers.default)
    }

    private fun getCommonActionsFlow(
        userWallet: UserWallet,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        yieldSupplyAvailability: YieldSupplyAvailability,
    ): Flow<Set<TokenActionsState.ActionState>> {
        return combine(
            flow = getStakingAvailabilityFlow(
                userWalletId = userWallet.walletId,
                currency = cryptoCurrencyStatus.currency,
            ),
            flow2 = getSwapStoryContent(),
            flow3 = isExpressUnreachableFlow(userWalletId = userWallet.walletId),
        ) { stakingAvailability, swapStoryContent, isExpressUnreachable ->
            commonActionsFactory.create(
                userWallet = userWallet,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                stakingAvailability = stakingAvailability,
                yieldSupplyAvailability = yieldSupplyAvailability,
                shouldShowSwapStories = swapStoryContent != null,
                isExpressUnreachable = isExpressUnreachable,
            )
        }
    }

    private fun getStakingAvailabilityFlow(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
    ): Flow<StakingAvailability> {
        return stakingRepository.getStakingAvailability(userWalletId = userWalletId, cryptoCurrency = currency)
            .onStart { emit(StakingAvailability.Unavailable) }
            .conflate()
            .distinctUntilChanged()
    }

    private fun getSwapStoryContent(): Flow<StoryContent?> {
        return storiesRepository.getStoryById(StoryContentIds.STORY_FIRST_TIME_SWAP.id)
            .conflate()
            .distinctUntilChanged()
    }

    private fun isExpressUnreachableFlow(userWalletId: UserWalletId): Flow<Boolean> {
        return rampManager.getExpressInitializationStatus(userWalletId)
            .map { it is Lce.Error }
            .distinctUntilChanged()
    }
}