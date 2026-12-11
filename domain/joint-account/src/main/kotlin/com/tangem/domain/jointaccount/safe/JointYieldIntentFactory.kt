package com.tangem.domain.jointaccount.safe

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent.Activation
import com.tangem.domain.jointaccount.model.JointYieldTokenState
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigInteger

/**
 * Chooses the Yield Mode operation a joint account has to sign from the state of its module in the network. The
 * state is read on every call: an operation built on a stale one would collect every signature and then revert.
 */
class JointYieldIntentFactory(
    private val networkReader: JointNetworkReader,
) {

    /** @param maxNetworkFee the most the processor may charge for one supply, in the smallest units of [token] */
    suspend fun enable(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
        safeAddress: String,
        maxNetworkFee: BigInteger,
    ): Either<JointOperationCreateError, JointYieldIntent.Enable> = either {
        val state = readState(userWalletId = userWalletId, token = token).bind()
        ensure(!state.isActive) { JointOperationCreateError.YieldStateReached }

        val activation = when {
            !state.isModuleDeployed -> Activation.Deploy(
                factoryAddress = networkReader
                    .getYieldFactoryAddress(userWalletId = userWalletId, network = token.network)
                    .mapLeft(JointOperationCreateError::Failed)
                    .bind(),
                ownerAddress = safeAddress,
            )
            !state.isInitialized -> Activation.Init
            else -> Activation.Reactivate(isApprovalIncluded = !state.isAllowedToSpend)
        }

        JointYieldIntent.Enable(
            tokenContract = token.contractAddress,
            moduleAddress = readModuleAddress(userWalletId = userWalletId, token = token).bind(),
            maxNetworkFee = maxNetworkFee,
            activation = activation,
        )
    }

    suspend fun disable(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
    ): Either<JointOperationCreateError, JointYieldIntent.Disable> = either {
        val state = readState(userWalletId = userWalletId, token = token).bind()
        ensure(state.isActive) { JointOperationCreateError.YieldStateReached }

        JointYieldIntent.Disable(
            tokenContract = token.contractAddress,
            moduleAddress = readModuleAddress(userWalletId = userWalletId, token = token).bind(),
        )
    }

    /** A transfer of a token in Yield Mode: only its module can take the supplied part back from the provider */
    suspend fun send(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
        recipient: String,
        amountWei: BigInteger,
    ): Either<JointOperationCreateError, JointYieldIntent.Send> = either {
        JointYieldIntent.Send(
            tokenContract = token.contractAddress,
            moduleAddress = readModuleAddress(userWalletId = userWalletId, token = token).bind(),
            recipient = recipient,
            amountWei = amountWei,
        )
    }

    private suspend fun readState(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
    ): Either<JointOperationCreateError, JointYieldTokenState> = networkReader
        .getYieldTokenState(userWalletId = userWalletId, network = token.network, token = token)
        .mapLeft(JointOperationCreateError::Failed)

    private suspend fun readModuleAddress(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
    ): Either<JointOperationCreateError, String> = networkReader
        .getYieldModuleAddress(userWalletId = userWalletId, network = token.network)
        .mapLeft(JointOperationCreateError::Failed)
}