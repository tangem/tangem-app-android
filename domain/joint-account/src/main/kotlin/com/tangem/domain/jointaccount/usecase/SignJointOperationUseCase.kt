package com.tangem.domain.jointaccount.usecase

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.JointOperationSigningError
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.jointaccount.repository.JointAccountSupportedNetworksRepository
import com.tangem.domain.jointaccount.signing.JointOperationSigner
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.supplier.find
import com.tangem.domain.jointaccount.safe.SafeCompositionChecker
import com.tangem.domain.jointaccount.safe.SafeDeployment
import com.tangem.domain.jointaccount.verifier.JointAccountCompositionVerifier
import com.tangem.domain.jointaccount.verifier.JointOperationVerifier
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.extensions.addHexPrefix

/**
 * Co-signs the operation of a joint account in [Network]: the operation is taken from the store by the id the
 * caller showed, and [prepare] runs the [JointOperationVerifier] pipeline and the Blockaid gate on it. Only
 * [submit] collects the signature and sends it. An operation the slot no longer holds under that id — it
 * finished, was cancelled, or was replaced by another one — is [JointOperationSignError.OperationNotFound].
 *
 * [submit] returns the operation as the backend reports it right after counting the signature, `null` when that
 * answer could not be read or the operation is no longer in the slot.
 */
@Suppress("LongParameterList")
class SignJointOperationUseCase(
    private val repository: JointAccountRepository,
    private val signer: JointOperationSigner,
    private val fetcher: SingleJointAccountListFetcher,
    private val supplier: SingleJointAccountListSupplier,
    private val verifier: JointOperationVerifier,
    private val blockaidGate: JointOperationBlockaidGate,
    private val ownerAddressResolver: JointOwnerAddressResolver,
    private val networkReader: JointNetworkReader,
    private val compositionChecker: SafeCompositionChecker,
    private val refundReceiverProvider: JointRefundReceiverProvider,
    private val gasTokenResolver: JointGasTokenResolver,
    private val compositionVerifier: JointAccountCompositionVerifier,
    private val supportedNetworksRepository: JointAccountSupportedNetworksRepository,
) {

    suspend fun prepare(
        account: Account.Joint,
        network: Network,
        operationId: String,
        displayed: JointOperationIntent,
    ): Either<JointOperationSignError, PreparedJointOperation.Signing> = either {
        val userWalletId = account.accountId.userWalletId

        ensure(network.id.rawId in supportedNetworksRepository.getSupportedNetworks()) {
            JointOperationSignError.Failed(cause = IllegalStateException("Joint accounts do not support the network"))
        }

        val jointAccount = ensureNotNull(supplier.find(accountId = account.accountId)) {
            JointOperationSignError.OperationNotFound
        }
        val safeAddress = ensureNotNull(jointAccount.safeAddress) {
            JointOperationSignError.VerificationFailed(
                reason = JointOperationSignError.VerificationFailed.Reason.SAFE_ADDRESS_MISMATCH,
            )
        }
        // A compromised account is kept off the wallet screen, but the token page can still be reached around it
        ensure(compositionVerifier.isVerified(account = account, jointAccount = jointAccount)) {
            JointOperationSignError.VerificationFailed(
                reason = JointOperationSignError.VerificationFailed.Reason.COMPOSITION_MISMATCH,
            )
        }

        val chainId = networkReader.getChainId(network = network)
            .mapLeft(JointOperationSignError::Failed)
            .bind()

        val operation = signableOperation(
            jointAccount = jointAccount,
            chainId = chainId,
            operationId = operationId,
        )
        val ownerAddress = ownOwnerAddress(userWalletId = userWalletId, account = account)

        verifier
            .verify(
                jointAccount = jointAccount,
                operation = operation,
                displayed = displayed,
                ownerAddress = ownerAddress,
                refundBounds = refundBounds(account = account, network = network, operation = operation),
                yieldBounds = yieldBounds(userWalletId = userWalletId, network = network, displayed = displayed),
            )
            .bind()

        val deployment = checkComposition(
            userWalletId = userWalletId,
            network = network,
            safeAddress = safeAddress,
            jointAccount = jointAccount,
        )

        val verdict = blockaidGate.verify(
            network = network,
            safeTx = operation.safeTx,
            chainId = chainId,
            safeAddress = safeAddress,
            ownerAddress = ownerAddress,
            deployment = deployment,
        )

        PreparedJointOperation.Signing(
            account = account,
            network = network,
            safeTx = operation.safeTx,
            verdict = verdict,
            operationId = operation.operationId,
            chainId = chainId,
            safeAddress = safeAddress,
        )
    }

    suspend fun submit(prepared: PreparedJointOperation.Signing): Either<JointOperationSignError, JointOperation?> {
        val userWalletId = prepared.account.accountId.userWalletId

        return either {
            ensure(prepared.verdict != JointOperationBlockaidGate.Verdict.Malicious) {
                JointOperationSignError.Malicious
            }

            val signature = signer
                .signOperation(
                    userWalletId = userWalletId,
                    ownerKeyIndex = prepared.account.ownerKeyIndex,
                    safeTx = prepared.safeTx,
                    chainId = prepared.chainId,
                    safeAddress = prepared.safeAddress,
                )
                .mapLeft(::toSignError)
                .bind()

            val signedOperation = repository
                .signOperation(
                    userWalletId = userWalletId,
                    operationId = prepared.operationId,
                    safeTx = prepared.safeTx,
                    signature = signature,
                )
                .getOrElse { error ->
                    if (error !is JointOperationSignError.Failed) raise(error)
                    return@either operationAfterLostAnswer(prepared = prepared, error = error)
                }

            // The signature is already accepted by the backend, so a failed refresh must not fail the signing —
            // the list catches up on the next fetch
            fetcher(params = SingleJointAccountListFetcher.Params(userWalletId = userWalletId)).getOrElse {}

            signedOperation
        }
    }

    /**
     * A failed request does not say whether the backend counted the signature: the answer can be lost on the way
     * back. The refreshed list settles it — the operation carries this member's signature, or it already left the
     * slot, and then there is nothing left to sign. Only an operation still waiting without that signature is the
     * failure the user has to see.
     */
    private suspend fun Raise<JointOperationSignError>.operationAfterLostAnswer(
        prepared: PreparedJointOperation.Signing,
        error: JointOperationSignError.Failed,
    ): JointOperation? {
        val account = prepared.account
        val userWalletId = account.accountId.userWalletId

        fetcher(params = SingleJointAccountListFetcher.Params(userWalletId = userWalletId)).getOrElse { raise(error) }

        val jointAccount = repository.getStoredJointAccounts(userWalletId = userWalletId)
            .firstOrNull { it.cryptoAccountId.equals(account.accountId.value, ignoreCase = true) }
            ?: raise(error)
        val operation = jointAccount.inFlightOperations[prepared.chainId]
            ?.takeIf { it.operationId == prepared.operationId }
            ?: return null

        val ownerAddress = ownerAddressResolver
            .resolve(userWalletId = userWalletId, ownerKeyIndex = account.ownerKeyIndex)
            .getOrNull()
        val hasOwnSignature = operation.signatures.any { memberSignature ->
            memberSignature.state == JointOperation.MemberSignature.State.SIGNED &&
                memberSignature.address.equals(ownerAddress, ignoreCase = true)
        }
        ensure(hasOwnSignature) { error }

        return operation
    }

    /**
     * The slot holds one operation at a time, and the signature is bound to the one the screen showed: a
     * replacement carrying the same payload must not be signed instead of it. An unknown status blocks too —
     * this build cannot tell whether such an operation still needs a signature.
     */
    private fun Raise<JointOperationSignError>.signableOperation(
        jointAccount: JointAccount,
        chainId: Long,
        operationId: String,
    ): JointOperation {
        val operation = ensureNotNull(
            value = jointAccount.inFlightOperations[chainId]?.takeIf { it.operationId == operationId },
        ) { JointOperationSignError.OperationNotFound }

        return when (operation.status) {
            JointOperation.Status.AWAITING_SIGNATURES -> operation
            JointOperation.Status.PENDING -> raise(JointOperationSignError.ThresholdReached)
            JointOperation.Status.UNKNOWN -> raise(
                JointOperationSignError.Failed(
                    cause = IllegalStateException("The operation status is unknown to this build — not signing"),
                ),
            )
        }
    }

    private suspend fun Raise<JointOperationSignError>.ownOwnerAddress(
        userWalletId: UserWalletId,
        account: Account.Joint,
    ): String {
        val address = ownerAddressResolver
            .resolve(userWalletId = userWalletId, ownerKeyIndex = account.ownerKeyIndex)
            .mapLeft(JointOperationSignError::Failed)
            .bind()

        return ensureNotNull(address) {
            JointOperationSignError.VerificationFailed(
                reason = JointOperationSignError.VerificationFailed.Reason.OWNER_KEY_NOT_DERIVED,
            )
        }
    }

    /**
     * The composition the app knows is checked against the deployed Safe, the same way creation does it: a backend
     * reporting different owners or a different threshold must not get a signature for that composition.
     */
    private suspend fun Raise<JointOperationSignError>.checkComposition(
        userWalletId: UserWalletId,
        network: Network,
        safeAddress: String,
        jointAccount: JointAccount,
    ): SafeDeployment {
        return compositionChecker
            .ensureMatches(
                userWalletId = userWalletId,
                network = network,
                safeAddress = safeAddress,
                owners = jointAccount.members.map(JointAccount.Member::address),
                threshold = jointAccount.threshold,
            )
            .mapLeft(::toSignError)
            .bind()
    }

    // Read for every signature, not taken from the display gate's cache: the answer decides what gets signed
    private suspend fun Raise<JointOperationSignError>.yieldBounds(
        userWalletId: UserWalletId,
        network: Network,
        displayed: JointOperationIntent,
    ): JointOperationVerifier.YieldBounds? {
        if (displayed !is JointOperationIntent.Yield && displayed.feeWithdraw == null) return null

        return JointOperationVerifier.YieldBounds(
            moduleAddress = networkReader.getYieldModuleAddress(userWalletId = userWalletId, network = network)
                .mapLeft(JointOperationSignError::Failed)
                .bind(),
            factoryAddress = networkReader.getYieldFactoryAddress(userWalletId = userWalletId, network = network)
                .mapLeft(JointOperationSignError::Failed)
                .bind(),
            // The fee a module may charge is shown to the co-signer, not capped
            maxNetworkFee = null,
        )
    }

    private suspend fun Raise<JointOperationSignError>.refundBounds(
        account: Account.Joint,
        network: Network,
        operation: JointOperation,
    ): JointOperationVerifier.RefundBounds {
        val userWalletId = account.accountId.userWalletId
        val refundReceiver = Either
            .catch { refundReceiverProvider.refundReceiver() }
            .mapLeft(JointOperationSignError::Failed)
            .bind()

        val gasPrice = networkReader
            .getGasPrice(userWalletId = userWalletId, network = network)
            .mapLeft(JointOperationSignError::Failed)
            .bind()

        val gasToken = gasTokenResolver
            .resolve(
                network = network,
                address = operation.safeTx.gasToken,
                rawCurrencyId = gasTokenQuoteId(
                    account = account,
                    network = network,
                    gasToken = operation.safeTx.gasToken,
                ),
            )
            .mapLeft(JointOperationSignError::Failed)
            .bind()
        ensureNotNull(gasToken) {
            JointOperationSignError.VerificationFailed(
                reason = JointOperationSignError.VerificationFailed.Reason.REFUND_MISMATCH,
            )
        }

        return JointOperationVerifier.RefundBounds(
            refundReceiver = refundReceiver,
            networkGasPrice = gasPrice,
            gasToken = gasToken,
        )
    }

    private fun gasTokenQuoteId(account: Account.Joint, network: Network, gasToken: String): CryptoCurrency.RawID? {
        val address = gasToken.lowercase().addHexPrefix()

        return account.cryptoCurrencies
            .filterIsInstance<CryptoCurrency.Token>()
            .firstOrNull { it.network == network && it.contractAddress.lowercase().addHexPrefix() == address }
            ?.id
            ?.rawCurrencyId
    }

    private fun toSignError(error: JointOperationCreateError): JointOperationSignError = when (error) {
        is JointOperationCreateError.CompositionMismatch -> JointOperationSignError.VerificationFailed(
            reason = JointOperationSignError.VerificationFailed.Reason.COMPOSITION_MISMATCH,
        )
        is JointOperationCreateError.UserCancelled -> JointOperationSignError.UserCancelled
        is JointOperationCreateError.Failed -> JointOperationSignError.Failed(cause = error.cause)
        else -> JointOperationSignError.Failed(
            cause = IllegalStateException("Unexpected composition check outcome: $error"),
        )
    }

    private fun toSignError(error: JointOperationSigningError): JointOperationSignError = when (error) {
        is JointOperationSigningError.UserCancelled -> JointOperationSignError.UserCancelled
        is JointOperationSigningError.OwnerKeyNotDerived -> JointOperationSignError.VerificationFailed(
            reason = JointOperationSignError.VerificationFailed.Reason.OWNER_KEY_NOT_DERIVED,
        )
        is JointOperationSigningError.Failed -> JointOperationSignError.Failed(cause = error.cause)
    }
}