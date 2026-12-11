package com.tangem.blockchainsdk

/** Address of the `tangem_gacha_vault` program the SDK should use. */
interface GachaVaultProgramIdProvider {

    suspend fun get(): String
}