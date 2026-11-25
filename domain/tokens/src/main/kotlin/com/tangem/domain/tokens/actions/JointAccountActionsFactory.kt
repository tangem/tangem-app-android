package com.tangem.domain.tokens.actions

import com.tangem.domain.exchange.RampStateManager
import com.tangem.domain.jointaccount.repository.JointAccountSupportedNetworksRepository
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.tokens.model.TokenActionsState.ActionState
import com.tangem.domain.walletmanager.WalletManagersFacade

/**
 * Actions of a token of a joint account. The set mirrors what a personal account would offer in the same context —
 * an action a personal account would hide (no staking for the currency) stays hidden, one it would disable keeps its
 * natural reason — but swap, sell and stake are held back with [ScenarioUnavailabilityReason.JointAccount], because
 * the token belongs to a Safe contract and the wallet's own keys spend nothing from it. Yield mode is not offered at
 * all: the Safe makes no sends of its own, so there is nothing to promise yet. Send targets the
 * Safe contract and follows the regular availability rules, and so does buy: a purchase is a deposit to the Safe
 * address the wallet manager reports, the same as receiving. Receiving to the Safe address, copying that address,
 * analytics and hiding the token stay available.
 *
 * A token of a network outside the supported list can still come from the backend. The relayer executes nothing
 * there, so a deposit could not be moved out again: receive, buy and swap, which Add Funds opens with the token as
 * the destination, are not offered for it.
 */
internal class JointAccountActionsFactory(
    walletManagersFacade: WalletManagersFacade,
    rampStateManager: RampStateManager,
    private val supportedNetworksRepository: JointAccountSupportedNetworksRepository,
) : BaseActionsFactory(walletManagersFacade, rampStateManager) {

    suspend fun create(
        userWallet: UserWallet,
        cryptoCurrencyStatus: CryptoCurrencyStatus,
        stakingAvailability: StakingAvailability,
    ): Set<ActionState> {
        val isAddressAvailable = isAddressAvailable(cryptoCurrencyStatus.value.networkAddress)
        val hideTokenUnavailabilityReason = getTokenHideUnavailabilityReason(userWallet)
        val isNetworkSupported =
            cryptoCurrencyStatus.currency.network.id.rawId in supportedNetworksRepository.getSupportedNetworks()

        return actionAvailabilityBuilder {
            if (cryptoCurrencyStatus.currency.id.rawCurrencyId != null) {
                ActionState.Analytics(unavailabilityReason = ScenarioUnavailabilityReason.None).active()
            }

            addCopyAction(isAddressAvailable = isAddressAvailable)

            if (isAddressAvailable && isNetworkSupported) {
                ActionState.Receive(unavailabilityReason = ScenarioUnavailabilityReason.None).active()
            }

            createStakingAction(
                currency = cryptoCurrencyStatus.currency,
                stakingAvailability = stakingAvailability,
            )?.let { natural ->
                addHeldBack(natural = natural.unavailabilityReason) {
                    ActionState.Stake(unavailabilityReason = it, option = null)
                }
            }

            val naturalSend = getSendUnavailabilityReason(
                userWalletId = userWallet.walletId,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
            )
            ActionState.Send(unavailabilityReason = naturalSend).addByReason()

            val naturalSwap = createSwapAction(
                userWallet = userWallet,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                shouldShowSwapStories = false,
                isExpressUnreachable = false,
            )
            if (isNetworkSupported) {
                addHeldBack(natural = naturalSwap.unavailabilityReason) {
                    ActionState.Swap(unavailabilityReason = it, shouldShowBadge = false)
                }
            }

            val naturalBuy = getBuyUnavailabilityReason(
                userWallet = userWallet,
                currency = cryptoCurrencyStatus.currency,
            )
            if (isNetworkSupported) {
                ActionState.Buy(unavailabilityReason = naturalBuy).addByReason()
            }

            val naturalSell = getSellUnavailabilityReason(
                userWallet = userWallet,
                status = cryptoCurrencyStatus,
                sendUnavailabilityReason = naturalSend,
            )
            addHeldBack(natural = naturalSell) { ActionState.Sell(unavailabilityReason = it) }

            ActionState.HideToken(unavailabilityReason = hideTokenUnavailabilityReason).addByReason()
        }
    }

    /**
     * Adds the action the way a personal account would render it: an action the personal account could perform
     * ([natural] is None) is held back with [ScenarioUnavailabilityReason.JointAccount] but keeps its place among
     * the active ones; an action the personal account would disable keeps its [natural] reason and its place in
     * the disabled tail.
     */
    private fun ActionAvailabilityBuilder.addHeldBack(
        natural: ScenarioUnavailabilityReason,
        action: (ScenarioUnavailabilityReason) -> ActionState,
    ) {
        if (natural == ScenarioUnavailabilityReason.None) {
            action(ScenarioUnavailabilityReason.JointAccount).active()
        } else {
            action(natural).disabled()
        }
    }
}