package com.tangem.blockchainsdk

import com.tangem.blockchain.common.AccountCreator
import com.tangem.blockchain.common.BlockchainFeatureToggles
import com.tangem.blockchain.common.BlockchainSdkConfig
import com.tangem.blockchain.common.ContractsConfig
import com.tangem.blockchain.common.WalletManagerFactory
import com.tangem.blockchain.common.datastorage.BlockchainDataStorage
import com.tangem.blockchain.common.logging.BlockchainSDKLogger
import com.tangem.blockchainsdk.providers.BlockchainProviderTypes
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

/**
 * Creator of [WalletManagerFactory]
 *
 * @property accountCreator        account creator
 * @property blockchainDataStorage blockchain data storage
 * @property blockchainSDKLogger   blockchain SDK logger
 * @property featureToggleValues   blockchain feature toggle values
 *
[REDACTED_AUTHOR]
 */
@Suppress("LongParameterList")
internal class WalletManagerFactoryCreator @Inject constructor(
    private val accountCreator: AccountCreator,
    private val blockchainDataStorage: BlockchainDataStorage,
    private val blockchainSDKLogger: BlockchainSDKLogger,
    private val featureToggleValues: FeatureToggleValues,
) {

    fun create(
        config: BlockchainSdkConfig,
        blockchainProviderTypes: BlockchainProviderTypes,
        contractsConfig: ContractsConfig,
    ): WalletManagerFactory {
        TangemLogger.i("Create WalletManagerFactory")

        return WalletManagerFactory(
            config = config,
            contractsConfig = contractsConfig,
            blockchainProviderTypes = blockchainProviderTypes,
            accountCreator = accountCreator,
            featureToggles = BlockchainFeatureToggles(
                isYieldSupplyEnabled = true,
                isYieldModeSwapEnabled = featureToggleValues.isYieldModeSwapEnabled,
                isPendingTransactionsEnabled = true,
                isSolanaTxHistoryEnabled = true,
                isXrpTxHistoryEnabled = true,
                isSolanaScaledUiAmountEnabled = true,
                isHederaErc20Enabled = true,
                isStateOverrideGasEstimateEnabled = true,
                isMonadEnabled = true,
                isYieldModuleV3Enabled = featureToggleValues.isYieldModuleV3Enabled,
                isSolanaCoreNftEnabled = featureToggleValues.isSolanaCoreNftEnabled,
                isYieldBalanceSeparated = true,
                isSolanaPnftUniversalApiEnabled = featureToggleValues.isSolanaPnftUniversalApiEnabled,
            ),
            blockchainDataStorage = blockchainDataStorage,
            loggers = listOf(blockchainSDKLogger),
        )
    }

    data class FeatureToggleValues(
        val isYieldModeSwapEnabled: Boolean,
        val isYieldModuleV3Enabled: Boolean,
        val isSolanaCoreNftEnabled: Boolean,
        val isSolanaPnftUniversalApiEnabled: Boolean,
    )
}