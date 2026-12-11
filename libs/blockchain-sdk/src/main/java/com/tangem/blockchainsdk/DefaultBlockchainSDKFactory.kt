package com.tangem.blockchainsdk

import com.tangem.blockchain.assetsdiscovery.AssetsDiscoveryServiceFactory
import com.tangem.blockchain.common.BlockchainSdkConfig
import com.tangem.blockchain.common.ContractsConfig
import com.tangem.blockchain.common.ExceptionHandler
import com.tangem.blockchain.common.WalletManagerFactory
import com.tangem.blockchain.common.memo.MemoValidatorFactory
import com.tangem.blockchainsdk.analytics.BlockchainExceptionHandler
import com.tangem.blockchainsdk.providers.BlockchainProvidersTypesManager
import com.tangem.blockchainsdk.providers.models.ProviderModel
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal typealias BlockchainProvidersResponse = Map<String, List<ProviderModel>>

/**
 * Implementation of Blockchain SDK components factory
 *
 * @property blockchainSdkConfig             blockchain SDK config
 * @property blockchainProvidersTypesManager blockchain providers types manager
 * @property walletManagerFactoryCreator     wallet manager factory creator
 * @param gachaVaultProgramIdProvider     gacha program picked in the tester menu; read once, applies after a restart
 * @param blockchainExceptionHandler      reports node host switches, registered with the SDK before any of

 * @param dispatchers                     coroutine dispatchers provider
 *
[REDACTED_AUTHOR]
 */
internal class DefaultBlockchainSDKFactory(
    private val blockchainSdkConfig: BlockchainSdkConfig,
    private val blockchainProvidersTypesManager: BlockchainProvidersTypesManager,
    private val walletManagerFactoryCreator: WalletManagerFactoryCreator,
    private val gachaVaultProgramIdProvider: GachaVaultProgramIdProvider,
    blockchainExceptionHandler: BlockchainExceptionHandler,
    dispatchers: CoroutineDispatcherProvider,
) : BlockchainSDKFactory {

    init {
        ExceptionHandler.append(blockchainExceptionHandler)
    }

    private val mainScope = CoroutineScope(dispatchers.main)

    private val contractsConfig: Flow<ContractsConfig> = flow {
        emit(ContractsConfig(gachaVaultProgramId = gachaVaultProgramIdProvider.get()))
    }

    private val walletManagerFactory: Flow<WalletManagerFactory?> = createWalletManagerFactory()
    private val memoValidatorFactory: Flow<MemoValidatorFactory?> = createMemoValidatorFactory()
    private val assetsDiscoveryServiceFactory: Flow<AssetsDiscoveryServiceFactory?> =
        createAssetsDiscoveryServiceFactory()

    override suspend fun init() {
        coroutineScope {
            launch { blockchainProvidersTypesManager.update() }
        }
    }

    override suspend fun getWalletManagerFactorySync(): WalletManagerFactory? = walletManagerFactory.firstOrNull()

    override suspend fun getMemoValidatorFactorySync(): MemoValidatorFactory? = memoValidatorFactory.firstOrNull()

    override suspend fun getAssetsDiscoveryServiceFactorySync(): AssetsDiscoveryServiceFactory? =
        assetsDiscoveryServiceFactory.firstOrNull()

    private fun createWalletManagerFactory(): Flow<WalletManagerFactory?> {
        return combine(
            flow = flowOf(blockchainSdkConfig),
            flow2 = blockchainProvidersTypesManager.get(),
            flow3 = contractsConfig,
            transform = walletManagerFactoryCreator::create,
        )
            // don't use Lazily because some features (WC) require initialized factory on app started
            .stateIn(scope = mainScope, started = SharingStarted.Eagerly, initialValue = null)
    }

    private fun createAssetsDiscoveryServiceFactory(): Flow<AssetsDiscoveryServiceFactory?> {
        return combine(
            flow = flowOf(blockchainSdkConfig),
            flow2 = blockchainProvidersTypesManager.get(),
        ) { config, providerTypes ->
            AssetsDiscoveryServiceFactory(config = config, providerTypes = providerTypes)
        }
            .stateIn(scope = mainScope, started = SharingStarted.Eagerly, initialValue = null)
    }

    private fun createMemoValidatorFactory(): Flow<MemoValidatorFactory?> {
        return combine(
            flow = flowOf(blockchainSdkConfig),
            flow2 = blockchainProvidersTypesManager.get(),
        ) { config, providerTypes ->
            MemoValidatorFactory(config = config, blockchainProviderTypes = providerTypes)
        }
            .stateIn(scope = mainScope, started = SharingStarted.Eagerly, initialValue = null)
    }
}