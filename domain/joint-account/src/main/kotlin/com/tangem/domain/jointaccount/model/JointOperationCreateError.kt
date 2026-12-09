package com.tangem.domain.jointaccount.model

/** Why creating a joint operation stopped. Every variant but [AlreadyCreated] blocks the creation. */
sealed interface JointOperationCreateError {

    /** The (account, network) slot already holds a non-terminal operation — one at a time */
    data object SlotBusy : JointOperationCreateError

    /**

     * only its answer was lost. There is nothing left to create
     */
    data object AlreadyCreated : JointOperationCreateError

    /** The account is not `active`, or its Safe address is not known yet */
    data object AccountNotReady : JointOperationCreateError

    /** The on-chain Safe does not match the composition the app knows — never sign against such a contract */
    data object CompositionMismatch : JointOperationCreateError

    /**
     * The transfer is not a plain native send or an ERC-20 `transfer`, the batch cannot be packed, or the Safe would
     * call itself
     */
    data object InvalidPayload : JointOperationCreateError

    /**
     * The network state moved between building and sending (`NONCE_MISMATCH` / `GAS_PRICE_TOO_LOW`) and
     * the one rebuild-and-resign retry hit it again.
     */
    data object NetworkStateMoved : JointOperationCreateError

    /**
     * The backend's treasury is no longer the one the operation refunds (`INVALID_REFUND_RECEIVER`), and the one
     * rebuild-and-resign retry over the address read anew hit it again.
     */
    data object RefundReceiverMoved : JointOperationCreateError

    /** The token is already in the Yield Mode state the operation would bring it to */
    data object YieldStateReached : JointOperationCreateError

    /**
     * The backend read another Yield Mode state from the network than the one the operation was built over. A new
     * operation is built over the state of the moment
     */
    data class YieldStateMoved(val reason: Reason) : JointOperationCreateError {

        enum class Reason {
            MODULE_ALREADY_DEPLOYED,
            TOKEN_ALREADY_ACTIVE,
            TOKEN_NOT_ACTIVE,
        }
    }

    /** Blockaid flagged the operation as malicious — it is never signed */
    data object Malicious : JointOperationCreateError

    /** The user dismissed the signing dialog */
    data object UserCancelled : JointOperationCreateError

    data class Failed(val cause: Throwable) : JointOperationCreateError
}