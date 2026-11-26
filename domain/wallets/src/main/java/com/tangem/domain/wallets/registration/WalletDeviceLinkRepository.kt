package com.tangem.domain.wallets.registration

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWallet
import kotlinx.coroutines.flow.Flow

/**
 * Links a wallet to this device with the Tangem Auth Service on the user's explicit request, unlike the silent
 * best-effort registration behind [WalletRegistrationTrigger]. Features behind mobile authentication are
 * unavailable for a wallet until it is linked.
 */
interface WalletDeviceLinkRepository {

    /**
     * Whether [userWallet] is linked to this device, re-emitted whenever any path (this repository, a card scan,
     * transaction signing, a hot wallet unlock) changes it. Wallets that can't be linked emit `true`, so callers
     * never ask the user to link them.
     */
    fun isLinked(userWallet: UserWallet): Flow<Boolean>

    /**
     * Requests a wallet nonce, has the card or the hot wallet key sign it and registers the signature.
     * Returns `false` when the wallet was already linked and nothing was registered.
     */
    suspend fun link(userWallet: UserWallet): Either<WalletLinkError, Boolean>

    /** Whether [userWallet] can be linked now: a wallet that can't is not let into features behind it. */
    fun canBeLinked(userWallet: UserWallet): Boolean

    /**
     * Drops the local mark that [userWallet] is linked, for when the backend answered that it is not, so that
     * [isLinked] asks for linking again. Fails when the mark could not be dropped, so the caller must not go on as if
     * it was.
     */
    suspend fun forgetLink(userWallet: UserWallet): Either<WalletLinkError.Failed, Unit>
}