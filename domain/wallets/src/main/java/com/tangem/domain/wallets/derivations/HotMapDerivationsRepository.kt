package com.tangem.domain.wallets.derivations

import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.models.account.DerivationIndex
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.usecase.BackendId
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.operations.derivation.ExtendedPublicKeysMap

interface HotMapDerivationsRepository {

    @Throws
    suspend fun derivePublicKeys(userWallet: UserWallet.Hot, currencies: List<CryptoCurrency>): UserWallet.Hot

    suspend fun derivePublicKeysByNetworkIds(
        userWallet: UserWallet.Hot,
        networkIds: List<Network.RawID>,
        accountIndex: DerivationIndex,
    ): UserWallet.Hot

    @Throws
    suspend fun derivePublicKeysByNetworks(userWallet: UserWallet.Hot, networks: List<Network>): UserWallet.Hot

    /** Finds the derivation paths missing for [currencies], without deriving them */
    suspend fun findMissingDerivations(
        userWallet: UserWallet.Hot,
        currencies: List<CryptoCurrency>,
    ): Map<ByteArrayKey, List<DerivationPath>>

    @Throws
    suspend fun derivePublicKeys(
        userWallet: UserWallet.Hot,
        derivations: Map<ByteArrayKey, List<DerivationPath>>,
    ): Pair<UserWallet.Hot, Map<ByteArrayKey, ExtendedPublicKeysMap>>

    @Throws
    suspend fun derivePublicKeysWithUnlock(
        userWallet: UserWallet.Hot,
        derivations: Map<ByteArrayKey, List<DerivationPath>>,
        unlockHotWallet: UnlockHotWallet,
    ): Map<ByteArrayKey, ExtendedPublicKeysMap>

    /** Merges already-derived [keys] into [userWallet]'s stored derivations. */
    fun mergeDerivedKeys(userWallet: UserWallet.Hot, keys: Map<ByteArrayKey, ExtendedPublicKeysMap>): UserWallet.Hot

    /** Check if user [userWallet] has missed derivations using map of [Network.ID] with extraDerivationPath */
    suspend fun hasMissedDerivations(
        userWallet: UserWallet.Hot,
        networksWithDerivationPath: Map<BackendId, String?>,
    ): Boolean
}