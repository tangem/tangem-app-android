package com.tangem.domain.wallets.repository

import com.tangem.domain.wallets.models.ShopExtraPromoCodes

interface ShopPromoCodesRepository {

    suspend fun getExtraPromoCodes(): ShopExtraPromoCodes

    /** Replaces the stored code of each type [codes] carries; a missing type keeps its stored code */
    suspend fun saveExtraPromoCodes(codes: ShopExtraPromoCodes)

    /** Removes the codes the shop has received, keeping any code that has replaced them since */
    suspend fun removeExtraPromoCodes(codes: ShopExtraPromoCodes)
}