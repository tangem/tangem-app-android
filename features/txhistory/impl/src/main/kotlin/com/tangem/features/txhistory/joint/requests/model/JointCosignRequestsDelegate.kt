package com.tangem.features.txhistory.joint.requests.model

import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.safe.JointOperationSubjectResolver
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.repository.JointOperationHistoryRepository
import com.tangem.features.txhistory.joint.ownJointAccount
import com.tangem.features.txhistory.model.TxHistoryLookupContext
import com.tangem.features.txhistory.model.TxHistoryOwnerLookupProducer
import com.tangem.features.txhistory.model.resolveCounterparty
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import javax.inject.Inject

/**
 * A joint account holds one operation per network at a time, so there is at most one: awaiting signatures, or past
 * the threshold and on its way to the network until the chain reports it. The operation history can learn that it
 * finished before the account list does; from then on the history row stands for it and the request is dropped.
 */
@Suppress("LongParameterList")
internal class JointCosignRequestsDelegate @Inject constructor(
    private val accountListSupplier: SingleAccountListSupplier,
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val networkReader: JointNetworkReader,
    private val subjectResolver: JointOperationSubjectResolver,
    private val ownerLookupProducer: TxHistoryOwnerLookupProducer,
    private val operationHistoryRepository: JointOperationHistoryRepository,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
) {

    fun observe(userWalletId: UserWalletId, currency: CryptoCurrency): Flow<JointCosignRequest?> {
        if (!currency.isJoint) return flowOf(null)

        return combine(
            flow = accountListSupplier.ownJointAccount(userWalletId = userWalletId, currency = currency),
            flow2 = jointAccountListSupplier(userWalletId = userWalletId),
            flow3 = ownerLookupProducer(userWalletId = userWalletId),
            flow4 = operationHistoryRepository.getFinishedOperationIds(userWalletId = userWalletId),
            flow5 = balance(userWalletId = userWalletId, currency = currency),
        ) { account, accounts, lookup, finishedIds, balance ->
            resolve(
                account = account,
                accounts = accounts,
                finishedIds = finishedIds,
                currency = currency,
                lookup = lookup,
                balance = balance,
            )
        }
            .distinctUntilChanged()
    }

    private suspend fun resolve(
        account: Account.Joint?,
        accounts: List<JointAccount>,
        finishedIds: Set<String>,
        currency: CryptoCurrency,
        lookup: TxHistoryLookupContext,
        balance: BigDecimal?,
    ): JointCosignRequest? {
        if (account == null) return null
        val jointAccount = accounts
            .firstOrNull { it.cryptoAccountId.equals(account.accountId.value, ignoreCase = true) }
            ?: return null
        val chainId = networkReader.getChainId(network = currency.network).getOrNull() ?: return null

        val operation = jointAccount.inFlightOperations[chainId]
            ?.takeIf { it.status != JointOperation.Status.UNKNOWN && it.operationId !in finishedIds }
            ?: return null
        // The row belongs to one token: an operation over another token of the same network stays out
        val subject = subjectResolver.resolve(
            account = account,
            jointAccount = jointAccount,
            operation = operation,
            network = currency.network,
            currencies = listOf(currency),
        ) ?: return null

        fun recipient(address: String) = lookup.resolveCounterparty(
            address = address,
            networkRawId = currency.network.id.rawId,
        )

        return when (subject) {
            is JointOperationTransfer -> JointCosignRequest.Transfer(
                operation = operation,
                transfer = subject,
                recipient = recipient(address = subject.intent.recipient),
            )
            is JointOperationYield -> JointCosignRequest.Yield(
                operation = operation,
                yield = subject,
                recipient = (subject.intent as? JointYieldIntent.Send)?.let { send -> recipient(send.recipient) },
                balance = balance,
            )
        }
    }

    private fun balance(userWalletId: UserWalletId, currency: CryptoCurrency): Flow<BigDecimal?> {
        return singleAccountStatusListSupplier(userWalletId = userWalletId)
            .map { statuses -> statuses.getCryptoCurrencyStatus(currency).getOrNull()?.value?.amount }
            .distinctUntilChanged()
    }
}