package com.tangem.domain.jointaccount.usecase

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import arrow.core.right
import com.tangem.domain.jointaccount.address.JointOwnerAddressResolver
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationSigningError
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.jointaccount.repository.JointAccountSupportedNetworksRepository
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.JointOperationCallsReader
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.safe.SafeCompositionChecker
import com.tangem.domain.jointaccount.signing.JointOperationSigner
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.supplier.find
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.network.Network
import java.math.BigInteger

/**
 * Creates an operation of a joint account — a transfer in [prepare], several calls in one `SafeTx` in
 * [prepareBatch], a Yield Mode operation in [prepareYield]: the slot gate on a fresh account read, the on-chain composition check, the payload-form check,
 * then build → Blockaid, and sign → create in [submit].
 */
@Suppress("LongParameterList")
class CreateJointOperationUseCase(
    private val repository: JointAccountRepository,
    private val signer: JointOperationSigner,
    private val fetcher: SingleJointAccountListFetcher,
    private val supplier: SingleJointAccountListSupplier,
    private val gasBuilder: SafeTxGasBuilder,
    private val compositionChecker: SafeCompositionChecker,
    private val networkReader: JointNetworkReader,
    private val payloadCodec: JointTransferPayloadCodec,
    private val batchCodec: JointBatchPayloadCodec,
    private val yieldCodec: JointYieldPayloadCodec,
    private val callsReader: JointOperationCallsReader,
    private val blockaidGate: JointOperationBlockaidGate,
    private val ownerAddressResolver: JointOwnerAddressResolver,
    private val supportedNetworksRepository: JointAccountSupportedNetworksRepository,
) {

    suspend fun prepare(
        account: Account.Joint,
        network: Network,
        intent: JointTransferIntent,
        gasToken: SafeGasToken,
    ): Either<JointOperationCreateError, PreparedJointOperation.Creation> =
        prepare(account = account, network = network, gasToken = gasToken) { safeAddress ->
            createInnerCall(intent = intent, safeAddress = safeAddress).map { call -> Payload(call = call) }
        }

    /** [calls] run in order as one operation: all of them or none */
    suspend fun prepareBatch(
        account: Account.Joint,
        network: Network,
        calls: List<SafeInnerCall>,
        gasToken: SafeGasToken,
    ): Either<JointOperationCreateError, PreparedJointOperation.Creation> =
        prepare(account = account, network = network, gasToken = gasToken) { safeAddress ->
            createBatchCall(calls = calls, safeAddress = safeAddress).map { call ->
                Payload(call = call, innerCalls = calls)
            }
        }

    suspend fun prepareYield(
        account: Account.Joint,
        network: Network,
        intent: JointYieldIntent,
        gasToken: SafeGasToken,
    ): Either<JointOperationCreateError, PreparedJointOperation.Creation> =
        prepare(account = account, network = network, gasToken = gasToken) { safeAddress ->
            createYieldPayload(intent = intent, safeAddress = safeAddress)
        }

    private suspend fun prepare(
        account: Account.Joint,
        network: Network,
        gasToken: SafeGasToken,
        createPayload: (safeAddress: String) -> Either<JointOperationCreateError, Payload>,
    ): Either<JointOperationCreateError, PreparedJointOperation.Creation> = either {
        val userWalletId = account.accountId.userWalletId

        // The backend stores a token of any network, but the relayer deploys and executes only in the supported ones
        ensure(network.id.rawId in supportedNetworksRepository.getSupportedNetworks()) {
            JointOperationCreateError.Failed(cause = IllegalStateException("Joint accounts do not support the network"))
        }

        // The slot gate reads the backend, not the cache: another member may have taken the slot
        fetcher(params = SingleJointAccountListFetcher.Params(userWalletId = userWalletId))
            .mapLeft(JointOperationCreateError::Failed)
            .bind()

        val jointAccount = ensureNotNull(supplier.find(accountId = account.accountId)) {
            JointOperationCreateError.AccountNotReady
        }
        ensure(jointAccount.status == JointAccount.Status.ACTIVE) { JointOperationCreateError.AccountNotReady }
        val safeAddress = ensureNotNull(jointAccount.safeAddress) { JointOperationCreateError.AccountNotReady }

        val chainId = networkReader.getChainId(network = network)
            .mapLeft(JointOperationCreateError::Failed)
            .bind()

        val payload = createPayload(safeAddress)
        val ownerAddress = ownerAddressResolver
            .resolve(userWalletId = userWalletId, ownerKeyIndex = account.ownerKeyIndex)
            .mapLeft(JointOperationCreateError::Failed)

        jointAccount.inFlightOperations[chainId]?.let { inFlight ->
            val isOwnAttempt = inFlight.isCreatedBy(
                ownerAddress = ownerAddress.getOrNull(),
                call = payload.getOrNull()?.call,
            )
            raise(if (isOwnAttempt) JointOperationCreateError.AlreadyCreated else JointOperationCreateError.SlotBusy)
        }

        checkBuildAndVerify(
            account = account,
            network = network,
            jointAccount = jointAccount,
            payload = payload.bind(),
            gasToken = gasToken,
            chainId = chainId,
            safeAddress = safeAddress,
            ownerAddress = ownerAddress.bind() ?: raise(
                JointOperationCreateError.Failed(cause = IllegalStateException("The owner key is not derived")),
            ),
        ).bind()
    }

    suspend fun submit(prepared: PreparedJointOperation.Creation): Either<JointOperationCreateError, SubmitResult> =
        either {
            ensure(prepared.verdict != JointOperationBlockaidGate.Verdict.Malicious) {
                JointOperationCreateError.Malicious
            }

            signAndCreate(prepared = prepared).fold(
                ifLeft = { error -> rebuildAfterNetworkMoved(prepared = prepared, error = error).bind() },
                ifRight = {
                    // The operation exists on the backend, so a failed refresh must not fail the creation — the list
                    // catches up on the next fetch; only success is never reported before this read completes
                    val userWalletId = prepared.account.accountId.userWalletId
                    fetcher(params = SingleJointAccountListFetcher.Params(userWalletId = userWalletId)).getOrElse {}
                    SubmitResult.Created
                },
            )
        }

    private suspend fun rebuildAfterNetworkMoved(
        prepared: PreparedJointOperation.Creation,
        error: JointOperationCreateError,
    ): Either<JointOperationCreateError, SubmitResult.Rebuilt> = either {
        ensure(error is JointOperationCreateError.NetworkStateMoved && !prepared.isRebuilt) { error }

        val rebuilt = with(prepared) {
            checkBuildAndVerify(
                account = account,
                network = network,
                jointAccount = jointAccount,
                payload = Payload(call = call, innerCalls = innerCalls),
                gasToken = gasToken,
                chainId = chainId,
                safeAddress = safeAddress,
                ownerAddress = ownerAddress,
            )
        }.bind().copy(isRebuilt = true)

        SubmitResult.Rebuilt(prepared = rebuilt)
    }

    private suspend fun checkBuildAndVerify(
        account: Account.Joint,
        network: Network,
        jointAccount: JointAccount,
        payload: Payload,
        gasToken: SafeGasToken,
        chainId: Long,
        safeAddress: String,
        ownerAddress: String,
    ): Either<JointOperationCreateError, PreparedJointOperation.Creation> = either {
        val userWalletId = account.accountId.userWalletId

        val deployment = compositionChecker
            .ensureMatches(
                userWalletId = userWalletId,
                network = network,
                safeAddress = safeAddress,
                owners = jointAccount.members.map(JointAccount.Member::address),
                threshold = jointAccount.threshold,
            )
            .bind()

        val safeTx = buildSafeTx(account = account, network = network, payload = payload, gasToken = gasToken)
            .mapLeft(JointOperationCreateError::Failed)
            .bind()

        val verdict = blockaidGate.verify(
            network = network,
            safeTx = safeTx,
            chainId = chainId,
            safeAddress = safeAddress,
            ownerAddress = ownerAddress,
            deployment = deployment,
        )

        PreparedJointOperation.Creation(
            account = account,
            network = network,
            safeTx = safeTx,
            verdict = verdict,
            jointAccount = jointAccount,
            call = payload.call,
            innerCalls = payload.innerCalls,
            gasToken = gasToken,
            chainId = chainId,
            safeAddress = safeAddress,
            ownerAddress = ownerAddress,
        )
    }

    private suspend fun buildSafeTx(
        account: Account.Joint,
        network: Network,
        payload: Payload,
        gasToken: SafeGasToken,
    ): Either<Throwable, SafeTx> {
        val userWalletId = account.accountId.userWalletId

        return if (payload.innerCalls.isEmpty()) {
            gasBuilder.build(userWalletId = userWalletId, network = network, call = payload.call, gasToken = gasToken)
        } else {
            gasBuilder.buildBatch(
                userWalletId = userWalletId,
                network = network,
                multiSendCall = payload.call,
                innerCalls = payload.innerCalls,
                gasToken = gasToken,
            )
        }
    }

    private suspend fun signAndCreate(
        prepared: PreparedJointOperation.Creation,
    ): Either<JointOperationCreateError, Unit> = either {
        val userWalletId = prepared.account.accountId.userWalletId

        val signature = signer
            .signOperation(
                userWalletId = userWalletId,
                ownerKeyIndex = prepared.account.ownerKeyIndex,
                safeTx = prepared.safeTx,
                chainId = prepared.chainId,
                safeAddress = prepared.safeAddress,
            )
            .mapLeft(::toCreateError)
            .bind()

        repository
            .createOperation(
                userWalletId = userWalletId,
                safeAddress = prepared.safeAddress,
                chainId = prepared.chainId,
                safeTx = prepared.safeTx,
                signature = signature,
            )
            .getOrElse { error ->
                if (error !is JointOperationCreateError.Failed) raise(error)
                ensureCreatedAfterLostAnswer(prepared = prepared, error = error)
            }
    }

    /**

     * back. The refreshed list settles it — the slot either holds this very operation or the failure is real.
     */
    private suspend fun Raise<JointOperationCreateError>.ensureCreatedAfterLostAnswer(
        prepared: PreparedJointOperation.Creation,
        error: JointOperationCreateError.Failed,
    ) {
        val accountId = prepared.account.accountId

        fetcher(params = SingleJointAccountListFetcher.Params(userWalletId = accountId.userWalletId))
            .getOrElse { raise(error) }

        val inFlight = supplier.find(accountId = accountId)?.inFlightOperations?.get(prepared.chainId)
        val isCreated = inFlight?.isCreatedBy(ownerAddress = prepared.ownerAddress, call = prepared.call) == true
        ensure(isCreated) { error }
    }

    private fun JointOperation.isCreatedBy(ownerAddress: String?, call: SafeInnerCall?): Boolean {
        if (ownerAddress == null || call == null) return false
        // A withdraw of the fee is left out: its amount differs from one attempt to another
        val carried = callsReader.readOwnCall(safeTx) ?: return false

        return initiator.equals(ownerAddress, ignoreCase = true) &&
            carried.to.equals(call.to, ignoreCase = true) &&
            carried.value == call.value &&
            carried.data.removePrefix(HEX_PREFIX).equals(call.data.removePrefix(HEX_PREFIX), ignoreCase = true)
    }

    /** Only the two known transfer shapes exist, and the Safe never calls itself */
    private fun createInnerCall(
        intent: JointTransferIntent,
        safeAddress: String,
    ): Either<JointOperationCreateError, SafeInnerCall> {
        if (intent.amountWei <= BigInteger.ZERO) return JointOperationCreateError.InvalidPayload.left()
        if (intent.amountWei.bitLength() > UINT256_BITS) return JointOperationCreateError.InvalidPayload.left()
        if (!ADDRESS_FORMAT.matches(intent.recipient)) return JointOperationCreateError.InvalidPayload.left()

        if (intent is JointTransferIntent.Erc20 && !ADDRESS_FORMAT.matches(intent.tokenContract)) {
            return JointOperationCreateError.InvalidPayload.left()
        }

        val call = payloadCodec.encode(intent) ?: return JointOperationCreateError.InvalidPayload.left()

        return if (call.to.equals(safeAddress, ignoreCase = true)) {
            JointOperationCreateError.InvalidPayload.left()
        } else {
            call.right()
        }
    }

    private fun createBatchCall(
        calls: List<SafeInnerCall>,
        safeAddress: String,
    ): Either<JointOperationCreateError, SafeInnerCall> {
        if (calls.any { call -> call.to.equals(safeAddress, ignoreCase = true) }) {
            return JointOperationCreateError.InvalidPayload.left()
        }

        return batchCodec.encode(calls)?.right() ?: JointOperationCreateError.InvalidPayload.left()
    }

    /** One call travels as it is, several as a `multiSend`: neither the verifier nor the backend takes a batch of one */
    private fun createYieldPayload(
        intent: JointYieldIntent,
        safeAddress: String,
    ): Either<JointOperationCreateError, Payload> {
        // A withdraw is only the tail of another operation
        if (intent is JointYieldIntent.Withdraw) return JointOperationCreateError.InvalidPayload.left()

        val deployment = (intent as? JointYieldIntent.Enable)?.activation as? JointYieldIntent.Activation.Deploy
        if (deployment != null && !deployment.ownerAddress.equals(safeAddress, ignoreCase = true)) {
            return JointOperationCreateError.InvalidPayload.left()
        }

        val calls = yieldCodec.encode(intent) ?: return JointOperationCreateError.InvalidPayload.left()
        val singleCall = calls.singleOrNull()
            ?: return createBatchCall(calls = calls, safeAddress = safeAddress).map { call ->
                Payload(call = call, innerCalls = calls)
            }

        return if (singleCall.to.equals(safeAddress, ignoreCase = true)) {
            JointOperationCreateError.InvalidPayload.left()
        } else {
            Payload(call = singleCall).right()
        }
    }

    private fun toCreateError(error: JointOperationSigningError): JointOperationCreateError = when (error) {
        is JointOperationSigningError.UserCancelled -> JointOperationCreateError.UserCancelled
        is JointOperationSigningError.OwnerKeyNotDerived -> JointOperationCreateError.Failed(
            cause = IllegalStateException("The owner key of the account is not derived"),
        )
        is JointOperationSigningError.Failed -> JointOperationCreateError.Failed(cause = error.cause)
    }

    sealed interface SubmitResult {

        data object Created : SubmitResult

        data class Rebuilt(val prepared: PreparedJointOperation.Creation) : SubmitResult
    }

    /** @property innerCalls the calls [call] packs when it is a `multiSend`; empty for a single call */
    private class Payload(val call: SafeInnerCall, val innerCalls: List<SafeInnerCall> = emptyList())

    private companion object {
        const val UINT256_BITS = 256
        const val HEX_PREFIX = "0x"
        val ADDRESS_FORMAT = Regex(pattern = "^0x[0-9a-fA-F]{40}$")
    }
}