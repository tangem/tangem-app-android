package com.tangem.domain.jointaccount.usecase

import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldSwitch
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointOperationSubjectResolver
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The switch of Yield Mode of a token of [Account.Joint] that has collected its signatures and is being sent,
 * `null` when there is none.
 */
class GetJointYieldSwitchUseCase(
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val subjectResolver: JointOperationSubjectResolver,
    private val networkReader: JointNetworkReader,
) {

    operator fun invoke(account: Account.Joint, token: CryptoCurrency.Token): Flow<JointYieldSwitch?> {
        return jointAccountListSupplier(userWalletId = account.accountId.userWalletId)
            .map { jointAccounts -> resolve(jointAccounts = jointAccounts, account = account, token = token) }
            .distinctUntilChanged()
    }

    private suspend fun resolve(
        jointAccounts: List<JointAccount>,
        account: Account.Joint,
        token: CryptoCurrency.Token,
    ): JointYieldSwitch? {
        val jointAccount = jointAccounts
            .firstOrNull { it.cryptoAccountId.equals(account.accountId.value, ignoreCase = true) }
            ?: return null
        val chainId = networkReader.getChainId(network = token.network).getOrNull() ?: return null
        // An operation that still awaits signatures may be declined, so it switches nothing yet
        val operation = jointAccount.inFlightOperations[chainId]
            ?.takeIf { it.status == JointOperation.Status.PENDING }
            ?: return null

        val subject = subjectResolver.resolve(
            account = account,
            jointAccount = jointAccount,
            operation = operation,
            network = token.network,
            currencies = listOf(token),
        ) as? JointOperationYield

        return when (subject?.intent) {
            is JointYieldIntent.Enable -> JointYieldSwitch.ENABLING
            is JointYieldIntent.Disable -> JointYieldSwitch.DISABLING
            is JointYieldIntent.Approve,
            is JointYieldIntent.Send,
            is JointYieldIntent.Withdraw,
            null,
            -> null
        }
    }
}