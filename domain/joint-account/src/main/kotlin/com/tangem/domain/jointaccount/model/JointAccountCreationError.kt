package com.tangem.domain.jointaccount.model

/**
 * Why creating a joint account did not produce an account. The shared cases of the one-tap flows live in
 * [JointAccountFlowError]; only the creation-specific ones are declared here.
 */
sealed interface JointAccountCreationError : JointAccountFlowError {

    /**
     * The backend reports the creator's owner address as already registered, but no account with that address
     * came back in the list. Nothing left to open — the user is asked to contact support.
     */
    data object ExistingAccountNotFound : JointAccountCreationError

    /**
     * The backend reports the derivation index as taken, and the account found under it is not the requested one:

     */
    data object IndexTakenByAnotherAccount : JointAccountCreationError

    /**
     * The backend refused the request and the wallet already takes part in the maximum number of joint accounts.
     */
    data object AccountsLimitReached : JointAccountCreationError
}