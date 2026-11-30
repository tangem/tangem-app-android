package com.tangem.data.walletconnect.network.solana

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.squareup.moshi.Moshi
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.extensions.decodeBase58
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.common.extensions.toHexString
import com.tangem.data.walletconnect.model.CAIP2
import com.tangem.data.walletconnect.model.NamespaceKey
import com.tangem.data.walletconnect.request.WcRequestToUseCaseConverter
import com.tangem.data.walletconnect.request.WcRequestToUseCaseConverter.Companion.fromJson
import com.tangem.data.walletconnect.sign.WcMethodUseCaseContext
import com.tangem.data.walletconnect.utils.WcNamespaceConverter
import com.tangem.data.walletconnect.utils.WcNetworksConverter
import com.tangem.domain.models.network.Network
import com.tangem.domain.walletconnect.model.HandleMethodError
import com.tangem.domain.walletconnect.model.WcSolanaMethod
import com.tangem.domain.walletconnect.model.WcSolanaMethod.*
import com.tangem.domain.walletconnect.model.WcSolanaMethodName
import com.tangem.domain.walletconnect.model.sdkcopy.WcSdkSessionRequest
import com.tangem.domain.walletconnect.repository.WcSessionsManager
import com.tangem.domain.walletconnect.usecase.method.WcMethodUseCase
import jakarta.inject.Inject

internal class WcSolanaNetwork(
    private val moshi: Moshi,
    private val sessionsManager: WcSessionsManager,
    private val factories: Factories,
    private val networksConverter: WcNetworksConverter,
) : WcRequestToUseCaseConverter {

    override val namespaceKey: NamespaceKey = NamespaceKey(SOLANA_NAMESPACE_KEY)

    override fun toWcMethodName(request: WcSdkSessionRequest): WcSolanaMethodName? {
        if (!isOwnNamespace(request)) return null
        val methodKey = request.request.method
        val name = WcSolanaMethodName.entries.find { it.raw == methodKey } ?: return null
        return name
    }

    @Suppress("CyclomaticComplexMethod")
    override suspend fun toUseCase(request: WcSdkSessionRequest): Either<HandleMethodError, WcMethodUseCase> {
        fun error(message: String) = HandleMethodError.UnknownError(message).left()
        val name = toWcMethodName(request) ?: return error("Unknown method name")
        val method: WcSolanaMethod = name.toMethod(request)
            .getOrElse { return error(it.message.orEmpty()) }
            ?: return error("Failed to parse $name")
        val session = sessionsManager.findSessionByTopic(request.topic)
            ?: return HandleMethodError.UnknownSession.left()
        val wallet = session.wallet
        val account = session.account
        val chainId = request.chainId.orEmpty()
        suspend fun anyExistNetwork() = networksConverter.mainOrAnyWalletNetworkForRequest(chainId, account)

        // feePayer is dApp-supplied and untrusted (Reown legacy provider sends ""): it only selects the derivation
        // when it matches one of the wallet's own addresses; the account address always comes from the wallet
        val walletNetwork = when (method) {
            is SignTransaction -> method.address
                ?.takeIf { it.isNotBlank() }
                ?.let { feePayer -> networksConverter.findWalletNetworkForRequest(request, session, feePayer) }
                ?: anyExistNetwork()
            is SignAllTransaction,
            is SignMessage,
            is SignAndSendTransaction,
            -> anyExistNetwork()
        } ?: return error("Failed to find walletNetwork for chainId $chainId")
        if (!walletNetwork.isSolana()) return error("Resolved non-Solana network ${walletNetwork.rawId}")
        val accountAddress = networksConverter.getAddressForWC(wallet.walletId, walletNetwork)
            ?: return error("Failed to resolve wallet address for network ${walletNetwork.rawId}")

        val networkDerivationsCount = networksConverter.filterWalletNetworkForRequest(chainId, account).size
        val context = WcMethodUseCaseContext(
            session = session,
            rawSdkRequest = request,
            network = walletNetwork,
            accountAddress = accountAddress,
            networkDerivationsCount = networkDerivationsCount,
        )
        return when (method) {
            is SignMessage -> factories.messageSign.create(context, method)
            is SignTransaction -> factories.signTransaction.create(context, method)
            is SignAllTransaction -> factories.signAllTransaction.create(context, method)
            is SignAndSendTransaction -> factories.signAndSendTransaction.create(context, method)
        }.right()
    }

    internal class NamespaceConverter @Inject constructor(
        override val excludedBlockchains: ExcludedBlockchains,
    ) : WcNamespaceConverter {

        override val namespaceKey: NamespaceKey = NamespaceKey(SOLANA_NAMESPACE_KEY)

        override fun toBlockchain(chainId: CAIP2): Blockchain? {
            val isMainNet = MAINNET_CHAIN_ID.any { it.equals(chainId.reference, ignoreCase = true) }
            if (chainId.namespace != namespaceKey.key) return null
            return when {
                isMainNet -> Blockchain.Solana
                chainId.reference.lowercase() == TESTNET_CHAIN_ID -> Blockchain.SolanaTestnet
                else -> null
            }
        }
    }

    private fun WcSolanaMethodName.toMethod(request: WcSdkSessionRequest): Either<Throwable, WcSolanaMethod?> {
        val rawParams = request.request.params
        return when (this) {
            WcSolanaMethodName.SignMessage -> moshi.fromJson<WcSolanaSignMessageRequest>(rawParams)
                .getOrElse { return it.left() }
                ?.let { params ->
                    val humanMsg = params.message.decodeBase58()?.toHexString().orEmpty()
                    SignMessage(
                        pubKey = params.publicKey,
                        rawMessage = params.message,
                        humanMsg = humanMsg,
                    )
                }
            WcSolanaMethodName.SignTransaction -> moshi.fromJson<WcSolanaSignTransactionRequest>(rawParams)
                .getOrElse { return it.left() }
                ?.let { params -> SignTransaction(params.transaction, params.feePayer) }
            WcSolanaMethodName.SendAllTransaction -> moshi.fromJson<WcSolanaSignAllTransactionRequest>(rawParams)
                .getOrElse { return it.left() }
                ?.let { params -> SignAllTransaction(params.transactions) }
            WcSolanaMethodName.SignAndSendTransaction -> moshi.fromJson<WcSolanaSignAndSendTransactionRequest>(
                rawParams,
            )
                .getOrElse { return it.left() }
                ?.let { params -> SignAndSendTransaction(params.transaction) }
        }.right()
    }

    internal class Factories @Inject constructor(
        val messageSign: WcSolanaMessageSignUseCase.Factory,
        val signTransaction: WcSolanaSignTransactionUseCase.Factory,
        val signAllTransaction: WcSolanaSignAllTransactionUseCase.Factory,
        val signAndSendTransaction: WcSolanaSignAndSendTransactionUseCase.Factory,
    )

    companion object {
        private const val SOLANA_NAMESPACE_KEY = "solana"
        private val MAINNET_CHAIN_ID = listOf("5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp", "4sGjMW1sUnHzSxGspuhpqLDx6wiyjNtZ")
        private const val TESTNET_CHAIN_ID = "4uhcVJyU9pJkvQyS88uRDiswHXSCkY3z"
    }
}

internal fun Network.isSolana(): Boolean {
    val blockchain = toBlockchain()
    return blockchain == Blockchain.Solana || blockchain == Blockchain.SolanaTestnet
}