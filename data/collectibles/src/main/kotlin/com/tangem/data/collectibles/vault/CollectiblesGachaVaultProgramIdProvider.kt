package com.tangem.data.collectibles.vault

import com.tangem.blockchainsdk.GachaVaultProgramIdProvider
import com.tangem.core.remote.config.ApiEnvironment
import com.tangem.core.remote.config.managers.ApiConfigsManager
import com.tangem.grow.datasource.config.Collectibles
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * The gacha program follows the Collectibles backend environment: the backend builds purchase transactions for its
 * own deployment, so a dev backend paired with the prod program would produce transactions the vault rejects.
 */
internal class CollectiblesGachaVaultProgramIdProvider @Inject constructor(
    private val apiConfigsManager: ApiConfigsManager,
) : GachaVaultProgramIdProvider {

    override suspend fun get(): String {
        apiConfigsManager.initializedState.first { it }

        return when (apiConfigsManager.getEnvironmentConfig(Collectibles.ID).environment) {
            ApiEnvironment.PROD -> PROD_PROGRAM_ID
            else -> DEV_PROGRAM_ID
        }
    }

    private companion object {
        const val PROD_PROGRAM_ID = "AQEdKVxXZ8UCVP9WNEoiVgnCMpDy5JcQgbSnvVU5sbLk"

        // TODO: the dev deployment address once it is out
        const val DEV_PROGRAM_ID = PROD_PROGRAM_ID
    }
}