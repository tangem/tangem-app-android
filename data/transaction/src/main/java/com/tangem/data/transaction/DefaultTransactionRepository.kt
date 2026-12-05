package com.tangem.data.transaction

import androidx.core.text.isDigitsOnly
import com.tangem.blockchain.blockchains.algorand.AlgorandTransactionExtras
import com.tangem.blockchain.blockchains.binance.BinanceTransactionExtras
import com.tangem.blockchain.blockchains.casper.CasperTransactionExtras
import com.tangem.blockchain.blockchains.cosmos.CosmosTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.blockchains.hedera.HederaTransactionExtras
import com.tangem.blockchain.blockchains.icp.ICPTransactionExtras
import com.tangem.blockchain.blockchains.solana.nft.SolanaNFTTransferExtras
import com.tangem.blockchain.blockchains.stellar.StellarMemo
import com.tangem.blockchain.blockchains.stellar.StellarTransactionExtras
import com.tangem.blockchain.blockchains.ton.TonTransactionExtras
import com.tangem.blockchain.blockchains.tron.TronTransactionExtras
import com.tangem.blockchain.blockchains.xrp.XrpTransactionBuilder
import com.tangem.blockchain.common.*
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.common.smartcontract.SmartContractCallDataProviderFactory
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.extensions.Result as SdkResult
import com.tangem.blockchain.nft.models.NFTAsset
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyUpgradeToAndCallCallData
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.datasource.api.common.response.fold
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.OperationType
import com.tangem.datasource.api.tangemTech.models.TransactionEventBody
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.TransactionRepository
import com.tangem.domain.transaction.models.EventTransactionTypeDto
import com.tangem.domain.transaction.models.SignedEvmTransaction
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.BigInteger

@Suppress("LargeClass", "NullableToStringCall")
internal class DefaultTransactionRepository(
    private val tangemTechApi: TangemTechApi,
    private val walletManagersFacade: WalletManagersFacade,
    private val dispatchers: CoroutineDispatcherProvider,
) : TransactionRepository {

    override suspend fun createTransaction(
        amount: Amount,
        fee: Fee?,
        memo: String?,
        destination: String,
        userWalletId: UserWalletId,
        network: Network,
        txExtras: TransactionExtras?,
    ): TransactionData.Uncompiled = withContext(dispatchers.io) {
        val blockchain = network.toBlockchain()
        val walletManager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            blockchain = blockchain,
            derivationPath = network.derivationPath.value,
        ) ?: error("Wallet manager not found")

        val extras = txExtras ?: getMemoExtras(networkId = network.id.rawId, memo)

        val patchedDestination = if (amount.type is AmountType.TokenYieldSupply) {
            walletManager.getYieldModuleAddress()
        } else {
            destination
        }
        val patchedAmount = if (amount.type is AmountType.TokenYieldSupply) {
            amount.copy(value = BigDecimal.ZERO)
        } else {
            amount
        }

        return@withContext if (fee != null) {
            walletManager.createTransaction(
                amount = patchedAmount,
                fee = fee,
                destination = patchedDestination,
            ).copy(
                extras = extras,
            )
        } else {
            TransactionData.Uncompiled(
                amount = patchedAmount,
                sourceAddress = walletManager.wallet.address,
                destinationAddress = patchedDestination,
                extras = extras,
                fee = null,
            )
        }
    }

    override suspend fun createTransferTransaction(
        amount: Amount,
        fee: Fee?,
        memo: String?,
        destination: String,
        userWalletId: UserWalletId,
        network: Network,
        nonce: BigInteger?,
    ): TransactionData.Uncompiled = withContext(dispatchers.io) {
        val blockchain = network.toBlockchain()

        val callData = SmartContractCallDataProviderFactory.getTokenTransferCallData(
            destinationAddress = destination,
            amount = amount,
            blockchain = blockchain,
        )?.let { transferCallData ->
            wrapYieldSendWithModuleUpgradeIfAvailable(
                callData = transferCallData,
                amount = amount,
                userWalletId = userWalletId,
                network = network,
            )
        }

        val extras = when {
            callData != null -> createTransactionDataExtras(
                callData = callData,
                network = network,
                nonce = nonce,
                gasLimit = null,
            )
            nonce != null && blockchain.isEvm() -> EthereumTransactionExtras(nonce = nonce)
            else -> null
        }

        createTransaction(
            amount = amount,
            fee = fee,
            memo = null,
            destination = destination,
            userWalletId = userWalletId,
            network = network,
            txExtras = getMemoExtras(networkId = network.id.rawId, memo = memo) ?: extras,
        )
    }

    private suspend fun wrapYieldSendWithModuleUpgradeIfAvailable(
        callData: SmartContractCallData,
        amount: Amount,
        userWalletId: UserWalletId,
        network: Network,
    ): SmartContractCallData {
        if (amount.type !is AmountType.TokenYieldSupply) return callData

        return walletManagersFacade.wrapYieldSendWithModuleUpgrade(
            userWalletId = userWalletId,
            network = network,
            callData = callData,
        )
    }

    override suspend fun createApprovalTransaction(
        amount: Amount,
        approvalAmount: Amount?,
        fee: Fee?,
        contractAddress: String,
        spenderAddress: String,
        userWalletId: UserWalletId,
        network: Network,
    ): TransactionData.Uncompiled = withContext(dispatchers.io) {
        val blockchain = network.toBlockchain()

        val walletManager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            blockchain = blockchain,
            derivationPath = network.derivationPath.value,
        ) ?: error("Wallet manager not found")

        val extras = createTransactionDataExtras(
            callData = SmartContractCallDataProviderFactory.getApprovalCallData(
                spenderAddress = spenderAddress,
                amount = approvalAmount,
                blockchain = blockchain,
            ),
            network = network,
            nonce = null,
            gasLimit = null,
        )

        return@withContext if (fee != null) {
            walletManager.createTransaction(
                amount = amount,
                fee = fee,
                destination = contractAddress,
            ).copy(
                extras = extras,
            )
        } else {
            TransactionData.Uncompiled(
                amount = amount,
                sourceAddress = walletManager.wallet.address,
                destinationAddress = contractAddress,
                extras = extras,
                fee = null,
            )
        }
    }

    override suspend fun createNFTTransferTransaction(
        ownerAddress: String,
        nftAsset: NFTAsset,
        fee: Fee?,
        memo: String?,
        destinationAddress: String,
        userWalletId: UserWalletId,
        network: Network,
    ): TransactionData.Uncompiled = withContext(dispatchers.io) {
        val blockchain = network.toBlockchain()

        // For now transfer one nft asset at a time
        val updatedNFTAsset = nftAsset.copy(
            amount = BigInteger.ONE,
        )

        val nftTransferCallData = SmartContractCallDataProviderFactory.getNFTTransferCallData(
            destinationAddress = destinationAddress,
            ownerAddress = ownerAddress,
            nftAsset = updatedNFTAsset,
            blockchain = blockchain,
        )

        val extras = when {
            nftTransferCallData != null -> createTransactionDataExtras(
                callData = nftTransferCallData,
                network = network,
                nonce = null,
                gasLimit = null,
            )
            nftAsset.identifier is NFTAsset.Identifier.Solana -> SolanaNFTTransferExtras
            else -> null
        }

        val contractAddress = when (val identifier = nftAsset.identifier) {
            is NFTAsset.Identifier.EVM -> identifier.tokenAddress
            is NFTAsset.Identifier.Solana -> identifier.tokenAddress
            is NFTAsset.Identifier.TON -> identifier.tokenAddress
            NFTAsset.Identifier.Unknown -> ""
        }

        return@withContext createTransaction(
            amount = Amount(
                value = updatedNFTAsset.amount?.toBigDecimal() ?: error("Invalid amount"),
                token = Token(
                    symbol = blockchain.currency,
                    contractAddress = contractAddress,
                    decimals = nftAsset.decimals ?: error("Invalid decimals"),
                ),
            ),
            fee = fee,
            memo = memo,
            destination = destinationAddress,
            userWalletId = userWalletId,
            network = network,
            txExtras = extras,
        )
    }

    override suspend fun validateTransaction(
        amount: Amount,
        fee: Fee?,
        memo: String?,
        destination: String,
        userWalletId: UserWalletId,
        network: Network,
    ): Result<Unit> = withContext(dispatchers.io) {
        val blockchain = network.toBlockchain()
        val walletManager = walletManagersFacade.getStoredWalletManager(
            userWalletId = userWalletId,
            blockchain = blockchain,
            derivationPath = network.derivationPath.value,
        )

        val validator = walletManager as? TransactionValidator

        if (validator != null) {
            try {
                val transactionData = walletManager.createTransaction(
                    amount = amount,
                    fee = fee ?: Fee.Common(amount = amount),
                    destination = destination,
                ).copy(
                    extras = getMemoExtras(networkId = network.id.rawId, memo = memo),
                )

                validator.validate(transactionData = transactionData)
            } catch (ex: Exception) {
                Result.failure(ex)
            }
        } else {
            TangemLogger.e("${walletManager?.wallet?.blockchain} does not support transaction validation")
            Result.success(Unit)
        }
    }

    override suspend fun sendTransaction(
        txData: TransactionData,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ) = withContext(dispatchers.io) {
        val blockchain = network.toBlockchain()
        val walletManager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            blockchain = blockchain,
            derivationPath = network.derivationPath.value,
        )
        (requireNotNull(walletManager) as TransactionSender).send(txData, signer)
    }

    override suspend fun sendMultipleTransactions(
        txsData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
        sendMode: TransactionSender.MultipleTransactionSendMode,
    ) = withContext(dispatchers.io) {
        val blockchain = network.toBlockchain()
        val walletManager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            blockchain = blockchain,
            derivationPath = network.derivationPath.value,
        )
        (requireNotNull(walletManager) as TransactionSender).sendMultiple(txsData, signer, sendMode).also { result ->
            val isModuleUpgradeSent = txsData.any { tx ->
                val extras = (tx as? TransactionData.Uncompiled)?.extras as? EthereumTransactionExtras
                extras?.callData is EthereumYieldSupplyUpgradeToAndCallCallData
            }
            if (result is com.tangem.blockchain.extensions.Result.Success && isModuleUpgradeSent) {
                walletManagersFacade.resetYieldSendUpgradeDecision(userWalletId, network)
            }
        }
    }

    override fun createTransactionDataExtras(
        callData: SmartContractCallData,
        network: Network,
        nonce: BigInteger?,
        gasLimit: BigInteger?,
    ): TransactionExtras {
        val blockchain = Blockchain.fromNetworkId(networkId = network.rawId)
            ?: error("Blockchain not found")
        return when {
            blockchain.isEvm() -> {
                EthereumTransactionExtras(
                    callData = callData,
                    gasLimit = gasLimit,
                    nonce = nonce,
                )
            }
            blockchain == Blockchain.Tron -> {
                TronTransactionExtras(
                    callData = callData,
                )
            }
            else -> error("Data extras not supported for $blockchain")
        }
    }

    @Suppress("CyclomaticComplexMethod")
    private fun getMemoExtras(networkId: Network.RawID, memo: String?): TransactionExtras? {
        val blockchain = networkId.toBlockchain()
        if (memo == null) return null
        return when (blockchain) {
            Blockchain.Stellar -> {
                val xmlMemo = when {
                    memo.isNotEmpty() && memo.isDigitsOnly() -> StellarMemo.Id(memo.toBigInteger())
                    else -> StellarMemo.Text(memo)
                }
                StellarTransactionExtras(xmlMemo)
            }
            Blockchain.Binance -> BinanceTransactionExtras(memo)
            Blockchain.XRP -> memo.toLongOrNull()?.let { XrpTransactionBuilder.XrpTransactionExtras(it) }
            Blockchain.Cosmos,
            Blockchain.Gonka,
            Blockchain.Sei,
            Blockchain.TerraV1,
            Blockchain.TerraV2,
            -> CosmosTransactionExtras(memo)
            Blockchain.TON -> TonTransactionExtras(memo)
            Blockchain.Hedera -> HederaTransactionExtras(memo)
            Blockchain.Algorand -> AlgorandTransactionExtras(memo)
            Blockchain.InternetComputer -> memo.toLongOrNull()?.let { ICPTransactionExtras(it) }
            Blockchain.Casper -> memo.toLongOrNull()?.let { CasperTransactionExtras(it) }
            else -> null
        }
    }

    override suspend fun prepareForSend(
        transactionData: TransactionData,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ) = withContext(dispatchers.io) {
        val preparer = getPreparer(network, userWalletId)
        preparer.prepareForSend(transactionData, signer)
    }

    override suspend fun prepareForSendMultiple(
        transactionData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ) = withContext(dispatchers.io) {
        val preparer = getPreparer(network, userWalletId)
        preparer.prepareForSendMultiple(transactionData, signer)
    }

    override suspend fun prepareAndSign(
        transactionData: TransactionData,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ) = withContext(dispatchers.io) {
        val preparer = getPreparer(network, userWalletId)
        preparer.prepareAndSign(transactionData, signer)
    }

    override suspend fun prepareAndSignMultiple(
        transactionData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ) = withContext(dispatchers.io) {
        val preparer = getPreparer(network, userWalletId)
        preparer.prepareAndSignMultiple(transactionData, signer)
    }

    override suspend fun signEvmBatch(
        transactionData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ): SdkResult<List<SignedEvmTransaction>> = withContext(dispatchers.io) {
        val walletManager = when (val result = getEvmWalletManager(userWalletId, network)) {
            is SdkResult.Failure -> return@withContext result
            is SdkResult.Success -> result.data
        }
        when (val result = walletManager.signMultipleForBroadcast(transactionData, signer)) {
            is SdkResult.Failure -> result
            is SdkResult.Success -> SdkResult.Success(
                result.data.map { signed ->
                    SignedEvmTransaction(
                        rawTransaction = signed.rawTransaction,
                        txHash = signed.txHash,
                        nonce = signed.nonce,
                    )
                },
            )
        }
    }

    override suspend fun getEvmPendingNonce(userWalletId: UserWalletId, network: Network): SdkResult<BigInteger> =
        withContext(dispatchers.io) {
            when (val result = getEvmWalletManager(userWalletId, network)) {
                is SdkResult.Failure -> result
                is SdkResult.Success -> result.data.getPendingNonce()
            }
        }

    override suspend fun broadcastSignedTransaction(
        rawTransaction: String,
        userWalletId: UserWalletId,
        network: Network,
    ): SdkResult<String> = withContext(dispatchers.io) {
        @Suppress("DEPRECATION")
        val walletManager = walletManagersFacade.getOrCreateWalletManager(userWalletId, network)
            ?: return@withContext walletManagerNotFound()
        when (val result = walletManager.broadcastTransaction(rawTransaction)) {
            is SdkResult.Failure -> result
            is SdkResult.Success -> SdkResult.Success(result.data.hash)
        }
    }

    override suspend fun sendTransactionHash(
        hash: String,
        transactionType: EventTransactionTypeDto,
        userAddress: String?,
    ) {
        runCatching(dispatchers.io) {
            val operationType = when (transactionType) {
                EventTransactionTypeDto.DEPOSIT -> OperationType.YIELD_DEPOSIT
                EventTransactionTypeDto.WITHDRAW -> OperationType.YIELD_WITHDRAW
                EventTransactionTypeDto.SEND -> OperationType.YIELD_SEND
            }
            val body = TransactionEventBody(
                operationType = operationType,
                transactionId = hash,
                userAddress = userAddress,
            )
            val response = tangemTechApi.transactionEvents(body)
            response.fold(
                onSuccess = {
                    TangemLogger.d("Successfully sent yield supply transaction hash: $hash")
                },
                onError = { error ->
                    TangemLogger.e("Failed to send yield supply transaction hash: $hash", error)
                },
            )
        }.onFailure { error ->
            TangemLogger.e("Failed to send yield supply transaction hash: $hash", error)
        }
    }

    private suspend fun getPreparer(network: Network, userWalletId: UserWalletId): TransactionPreparer {
        val blockchain = network.toBlockchain()
        val walletManager = walletManagersFacade.getOrCreateWalletManager(
            userWalletId = userWalletId,
            blockchain = blockchain,
            derivationPath = network.derivationPath.value,
        )
        val preparer = walletManager as? TransactionPreparer ?: run {
            TangemLogger.e("${walletManager?.wallet?.blockchain} does not support TransactionBuilder")
            error("Wallet manager does not support TransactionPreparer")
        }
        return preparer
    }

    private suspend fun getEvmWalletManager(
        userWalletId: UserWalletId,
        network: Network,
    ): SdkResult<EthereumWalletManager> {
        @Suppress("DEPRECATION")
        val walletManager = walletManagersFacade.getOrCreateWalletManager(userWalletId, network)
            ?: return walletManagerNotFound()
        return if (walletManager is EthereumWalletManager) {
            SdkResult.Success(walletManager)
        } else {
            SdkResult.Failure(BlockchainSdkError.UnsupportedOperation("${network.rawId} is not an EVM network"))
        }
    }

    private fun walletManagerNotFound() = SdkResult.Failure(BlockchainSdkError.CustomError("Wallet manager not found"))
}