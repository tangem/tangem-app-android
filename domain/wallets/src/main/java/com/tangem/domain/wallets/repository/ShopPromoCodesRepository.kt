package com.tangem.domain.wallets.repository

import com.tangem.domain.wallets.models.ShopExtraPromoCodes

interface ShopPromoCodesRepository {

    suspend fun getExtraPromoCodes(): ShopExtraPromoCodes

    /** Replaces the stored code of each type [codes] carries; a missing type keeps its stored code */
    suspend fun saveExtraPromoCodes(codes: ShopExtraPromoCodes)

    /** Removes each stored code still equal to the one in [codes]; a code replaced since is kept */
    suspend fun removeExtraPromoCodes(codes: ShopExtraPromoCodes)
}