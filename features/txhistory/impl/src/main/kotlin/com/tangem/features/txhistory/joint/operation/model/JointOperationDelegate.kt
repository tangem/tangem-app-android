package com.tangem.features.txhistory.joint.operation.model

import arrow.core.Either
import arrow.core.getOrElse
import com.tangem.core.navigation.Router
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.addressbook.usecase.IsAddressBookCompatibleUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointOperationRejectError
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.JointOperationSubject
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.isReviewable
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointOperationSignersResolver
import com.tangem.domain.jointaccount.safe.JointOperationSubjectResolver
import com.tangem.domain.jointaccount.safe.JointOperationTransferResolver
import com.tangem.domain.jointaccount.safe.JointOperationYieldResolver
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.RejectJointOperationUseCase
import com.tangem.domain.jointaccount.usecase.SignJointOperationUseCase
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.repository.JointOperationHistoryRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.addressbook.AddressBookFeatureEntry
import com.tangem.features.addressbook.AddressBookOpenMode
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import com.tangem.features.txhistory.joint.operation.signers.FinishedJointOperationSigners
import com.tangem.features.txhistory.joint.ownJointAccount
import com.tangem.features.txhistory.model.ContactCandidate
import com.tangem.features.txhistory.model.TxHistoryOwnerLookupProducer
import com.tangem.features.txhistory.model.isSavableAsContact
import com.tangem.features.txhistory.model.resolveCounterparty
import com.tangem.utils.extensions.addHexPrefix
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningReduce
import javax.inject.Inject

/**
 * What the sheet of a joint operation reads and does outside its own state: the operation as a [JointOperationSnapshot],
 * the data shown around it, and the user's actions on it.
 */
@Suppress("LongParameterList", "TooManyFunctions")
internal class JointOperationDelegate @Inject constructor(
    private val router: Router,
    private val accountListSupplier: SingleAccountListSupplier,
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val jointAccountListFetcher: SingleJointAccountListFetcher,
    private val historyRepository: JointOperationHistoryRepository,
    private val finishedSigners: FinishedJointOperationSigners,
    private val transferResolver: JointOperationTransferResolver,
    private val yieldResolver: JointOperationYieldResolver,
    private val jointAccountFeatureToggles: JointAccountFeatureToggles,
    private val signersResolver: JointOperationSignersResolver,
    private val ownerAddressResolver: JointOwnerAddressResolver,
    private val networkReader: JointNetworkReader,
    private val signJointOperationUseCase: SignJointOperationUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val rejectJointOperationUseCase: RejectJointOperationUseCase,
    private val isAddressBookCompatibleUseCase: IsAddressBookCompatibleUseCase,
    private val ownerLookupProducer: TxHistoryOwnerLookupProducer,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val subjectResolver: JointOperationSubjectResolver,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
) {

    // region Snapshot of the operation

    fun observe(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        operationId: String,
    ): Flow<JointOperationSnapshot> {
        if (!currency.isJoint) return flowOf(JointOperationSnapshot.Unreadable)

        return combine(
            flow = accountListSupplier.ownJointAccount(userWalletId = userWalletId, currency = currency),
            flow2 = jointAccountListSupplier(userWalletId = userWalletId),
            flow3 = historyRepository.observeOperation(userWalletId = userWalletId, operationId = operationId),
        ) { account, accounts, finished ->
            resolve(
                account = account,
                accounts = accounts,
                currency = currency,
                operationId = operationId,
                finished = finished,
            )
        }
            .refetchAccountsOnceNotSynced(userWalletId = userWalletId)
            .holdInFlightWhileNotSynced()
            .distinctUntilChanged()
    }

    /** The cached accounts may simply be older than the operation, so they are read anew before giving up on it */
    private fun Flow<JointOperationSnapshot>.refetchAccountsOnceNotSynced(
        userWalletId: UserWalletId,
    ): Flow<JointOperationSnapshot> {
        var hasRefetched = false

        return onEach { snapshot ->
            if (snapshot == JointOperationSnapshot.NotSynced && !hasRefetched) {
                hasRefetched = true
                jointAccountListFetcher(userWalletId = userWalletId)
            }
        }
    }

    /**
     * An operation that leaves the accounts before its outcome reaches the history stays on screen, held: nothing can
     * be done to it any more.
     */
    private fun Flow<JointOperationSnapshot>.holdInFlightWhileNotSynced(): Flow<JointOperationSnapshot> {
        return runningReduce { previous, next ->
            if (previous is JointOperationSnapshot.InFlight && next == JointOperationSnapshot.NotSynced) {
                previous.copy(isHeld = true)
            } else {
                next
            }
        }
    }

    private suspend fun resolve(
        account: Account.Joint?,
        accounts: List<JointAccount>,
        currency: CryptoCurrency,
        operationId: String,
        finished: FinishedJointOperation?,
    ): JointOperationSnapshot {
        if (account == null) return JointOperationSnapshot.Unreadable
        val jointAccount = accounts.find(account) ?: return JointOperationSnapshot.NotSynced
        val chainId = networkReader.getChainId(network = currency.network).getOrNull()
            ?: return JointOperationSnapshot.Unreadable
        val owner = Owner(account = account, jointAccount = jointAccount, network = currency.network, chainId = chainId)

        return if (finished != null) {
            finishedSnapshot(owner = owner, operation = finished)
        } else {
            inFlightSnapshot(owner = owner, operationId = operationId)
        }
    }

    private fun List<JointAccount>.find(account: Account.Joint): JointAccount? = firstOrNull { jointAccount ->
        jointAccount.cryptoAccountId.equals(account.accountId.value, ignoreCase = true)
    }

    // region Finished operation

    private fun finishedSnapshot(owner: Owner, operation: FinishedJointOperation): JointOperationSnapshot {
        if (!owner.owns(operation)) return JointOperationSnapshot.Unreadable
        val tx = finishedTransfer(owner = owner, operation = operation)
            ?: finishedYield(owner = owner, operation = operation)
            ?: return JointOperationSnapshot.Unreadable

        return JointOperationSnapshot.Finished(
            tx = tx,
            signatures = finishedSigners.signatures(jointAccount = owner.jointAccount, operation = operation),
        )
    }

    private fun finishedTransfer(owner: Owner, operation: FinishedJointOperation): JointOperationTx.Transfer? {
        return transferResolver
            .resolve(
                safeTx = operation.safeTx,
                currencies = owner.account.cryptoCurrencies,
                network = owner.network,
                safeAddress = operation.safeAddress,
            )
            ?.let { transfer -> JointOperationTx.Transfer(operation = operation, transfer = transfer, txInfo = null) }
    }

    /** The Yield Mode operations the history list opens a card for: a repeated approve and a lone withdraw have none */
    private fun finishedYield(owner: Owner, operation: FinishedJointOperation): JointOperationTx.Yield? {
        if (!jointAccountFeatureToggles.isJointAccountYieldModeEnabled) return null

        return yieldResolver
            .resolve(
                safeTx = operation.safeTx,
                currencies = owner.account.cryptoCurrencies,
                network = owner.network,
                safeAddress = operation.safeAddress,
            )
            ?.takeUnless { it.intent is JointYieldIntent.Approve || it.intent is JointYieldIntent.Withdraw }
            ?.let { yield -> JointOperationTx.Yield(operation = operation, yield = yield, txInfo = null) }
    }

    // endregion

    // region Operation in flight

    private suspend fun inFlightSnapshot(owner: Owner, operationId: String): JointOperationSnapshot {
        val operation = owner.jointAccount.inFlightOperations[owner.chainId]
            ?.takeIf { it.operationId == operationId }
            ?: return JointOperationSnapshot.NotSynced

        return inFlightState(owner = owner, operation = operation)
            ?.let(JointOperationSnapshot::InFlight)
            ?: JointOperationSnapshot.Unreadable
    }

    private suspend fun inFlightState(owner: Owner, operation: JointOperation): JointOperationState? {
        if (operation.status == JointOperation.Status.UNKNOWN) return null
        val displayed = displayedIntent(owner = owner, operation = operation) ?: return null
        val account = owner.account
        val jointAccount = owner.jointAccount
        val ownerAddress = ownerAddressResolver
            .resolve(userWalletId = account.accountId.userWalletId, ownerKeyIndex = account.ownerKeyIndex)
            .getOrNull()

        return JointOperationState(
            account = account,
            displayed = displayed,
            feeAmount = operation.safeTx.gasPrice * (operation.safeTx.safeTxGas + operation.safeTx.baseGas),
            feeCurrency = feeCurrency(owner = owner, gasToken = operation.safeTx.gasToken),
            threshold = jointAccount.threshold,
            membersCount = jointAccount.membersCount,
            signers = signersResolver.signers(jointAccount = jointAccount, operation = operation),
            canSign = signersResolver.canSign(
                jointAccount = jointAccount,
                operation = operation,
                ownerAddress = ownerAddress,
            ),
            ownAddress = ownerAddress,
            initiator = operation.initiator,
            isSending = operation.status == JointOperation.Status.PENDING,
        )
    }

    private suspend fun displayedIntent(owner: Owner, operation: JointOperation): JointOperationIntent? {
        return subjectResolver
            .resolve(
                account = owner.account,
                jointAccount = owner.jointAccount,
                operation = operation,
                network = owner.network,
                currencies = owner.account.cryptoCurrencies,
            )
            ?.toDisplayedIntent()
    }

    private fun JointOperationSubject.toDisplayedIntent(): JointOperationIntent? = when (this) {
        is JointOperationTransfer -> JointOperationIntent.Transfer(transfer = intent, feeWithdraw = feeWithdraw)
        is JointOperationYield -> JointOperationIntent.Yield(yield = intent, feeWithdraw = feeWithdraw)
            .takeIf { isReviewable }
    }

    private fun feeCurrency(owner: Owner, gasToken: String): CryptoCurrency? {
        val address = gasToken.lowercase().addHexPrefix()

        return owner.account.cryptoCurrencies.firstOrNull { currency ->
            currency.network == owner.network && when (currency) {
                is CryptoCurrency.Coin -> address == SafeGasToken.Coin.address
                is CryptoCurrency.Token -> currency.contractAddress.lowercase().addHexPrefix() == address
            }
        }
    }

    // endregion

    // endregion

    // region Shown around the operation

    fun isColdWallet(userWalletId: UserWalletId): Boolean {
        return userWalletsListRepository.getSyncOrNull(id = userWalletId) is UserWallet.Cold
    }

    /**
     * The recipient as the history shows it — an own account, own wallet or saved contact by name. Creating a contact
     * is offered for a foreign recipient this wallet has not saved yet, and only while the address book can be written
     * to: one stored by a newer build cannot.
     */
    fun recipient(userWalletId: UserWalletId, recipient: String, network: Network): Flow<JointOperationRecipient> =
        combine(
            flow = ownerLookupProducer(userWalletId),
            flow2 = isAddressBookCompatibleUseCase(userWalletId),
        ) { lookup, isCompatible ->
            JointOperationRecipient(
                owner = lookup.resolveCounterparty(address = recipient, networkRawId = network.id.rawId),
                canCreateContact = isCompatible &&
                    lookup.isSavableAsContact(ContactCandidate(address = recipient, networkId = network.id.rawId)),
            )
        }

    /** The rate of [currency] in the selected app currency; the rate is null while there is no quote for it */
    fun fiat(userWalletId: UserWalletId, currency: CryptoCurrency): Flow<JointOperationFiat> = combine(
        flow = singleAccountStatusListSupplier(userWalletId = userWalletId)
            .map { statuses -> statuses.getCryptoCurrencyStatus(currency).getOrNull()?.value }
            .map { value -> value?.fiatRate to value?.amount }
            .distinctUntilChanged(),
        flow2 = getSelectedAppCurrencyUseCase().map { maybeAppCurrency ->
            maybeAppCurrency.getOrElse { AppCurrency.Default }
        },
    ) { (rate, balance), appCurrency ->
        JointOperationFiat(rate = rate, appCurrency = appCurrency, balance = balance)
    }

    // endregion

    // region Actions on the operation

    suspend fun ensureWalletLinked(userWalletId: UserWalletId): Boolean {
        val userWallet = userWalletsListRepository.getSyncOrNull(id = userWalletId) ?: return true

        return ensureWalletLinkedUseCase(userWallet)
    }

    suspend fun prepareSigning(
        state: JointOperationState,
        network: Network,
        operationId: String,
    ): Either<JointOperationSignError, PreparedJointOperation.Signing> {
        return signJointOperationUseCase.prepare(
            account = state.account,
            network = network,
            operationId = operationId,
            displayed = state.displayed,
        )
    }

    suspend fun submitSigning(
        prepared: PreparedJointOperation.Signing,
    ): Either<JointOperationSignError, JointOperation?> {
        return signJointOperationUseCase.submit(prepared = prepared)
    }

    suspend fun reject(
        state: JointOperationState,
        network: Network,
        operationId: String,
    ): Either<JointOperationRejectError, Unit> {
        return rejectJointOperationUseCase(account = state.account, network = network, operationId = operationId)
    }

    fun openContactCreation(address: String, network: Network) {
        router.push(
            AddressBookFeatureEntry(
                AddressBookOpenMode.WithContactCreation(
                    address = address,
                    networkId = network.rawId,
                    source = AddressBookOpenMode.ContactCreationSource.TransactionDetails,
                ),
            ),
        )
    }

    suspend fun openSupport(userWalletId: UserWalletId) {
        val metaInfo = getWalletMetaInfoUseCase(userWalletId).getOrNull() ?: return

        sendFeedbackEmailUseCase(type = FeedbackEmailType.TransactionSendingProblem(walletMetaInfo = metaInfo))
    }

    // endregion

    /** The joint account the operation is looked for in, on the chain of the viewed currency */
    private class Owner(
        val account: Account.Joint,
        val jointAccount: JointAccount,
        val network: Network,
        val chainId: Long,
    ) {

        fun owns(operation: FinishedJointOperation): Boolean {
            return operation.chainId == chainId &&
                operation.safeAddress.equals(jointAccount.safeAddress, ignoreCase = true)
        }
    }
}