package com.tangem.domain.transaction.usecase.gasless

import com.tangem.blockchain.blockchains.ethereum.EthereumUtils
import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.blockchain.blockchains.ethereum.models.EIP7702AuthorizationData
import com.tangem.blockchain.common.UnmarshalHelper
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.extensions.formatHex
import com.tangem.blockchain.extensions.normalizeByteArray
import com.tangem.common.CompletionResult
import com.tangem.common.core.TangemSdkError
import com.tangem.common.extensions.toDecompressedPublicKey
import com.tangem.common.extensions.toHexString
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.transaction.models.Eip7702Authorization
import com.tangem.domain.transaction.usecase.TransactionSignerProvider
import java.math.BigInteger

internal class EvmGaslessMessageSigner(
    private val signerProvider: TransactionSignerProvider,
) {

    suspend fun sign(
        userWallet: UserWallet,
        walletManager: WalletManager,
        gaslessDataProvider: EthereumGaslessDataProvider,
        typedData: String,
        chainId: Int,
    ): SignedGaslessData {
        val eip712HashToSign = EthereumUtils.makeTypedDataHash(typedData)
        val eip7702Data = getEIP7702DataForGasless(gaslessDataProvider)

        val signedHashes = signHashes(
            userWallet = userWallet,
            walletManager = walletManager,
            hashesToOperate = HashesToOperate(
                eip712Hash = eip712HashToSign,
                eip7702Hash = eip7702Data.data,
            ),
        )

        val decompressedPublicKey = walletManager
            .wallet.publicKey.blockchainKey
            .toDecompressedPublicKey()

        val preparedEip712Hash = UnmarshalHelper.unmarshalSignatureExtended(
            signature = signedHashes.eip712Hash,
            hash = eip712HashToSign,
            publicKey = decompressedPublicKey,
        ).asRSVLegacyEVM().toHexString().formatHex().lowercase()

        val extendedEip7702Data = UnmarshalHelper.unmarshalSignatureExtended(
            signature = signedHashes.eip7702Hash,
            hash = eip7702Data.data,
            publicKey = decompressedPublicKey,
        )

        val eip7702Auth = Eip7702Authorization(
            chainId = chainId,
            address = eip7702Data.executorAddress,
            nonce = eip7702Data.nonce,
            yParity = extendedEip7702Data.recId,
            r = extendedEip7702Data.r.toFormattedHex(bytes = 32),
            s = extendedEip7702Data.s.toFormattedHex(bytes = 32),
        )

        return SignedGaslessData(
            eip712Signature = preparedEip712Hash,
            eip7702Auth = eip7702Auth,
            eip712Hash = eip712HashToSign.toHexString().formatHex().lowercase(),
        )
    }

    private suspend fun signHashes(
        userWallet: UserWallet,
        walletManager: WalletManager,
        hashesToOperate: HashesToOperate,
    ): HashesToOperate {
        val signer = signerProvider(userWallet)
        val hashesToSign = listOf(hashesToOperate.eip712Hash, hashesToOperate.eip7702Hash)

        return when (val signerResult = signer.sign(hashesToSign, walletManager.wallet.publicKey)) {
            is CompletionResult.Failure -> {
                val signerError = signerResult.error
                if (signerError is TangemSdkError.UserCancelled) throw signerError
                error("Signing failed: ${signerError.message ?: "sdk error"}")
            }
            is CompletionResult.Success -> {
                val signatures = signerResult.data
                require(signatures.size == 2) { "Expected 2 signatures, got ${signatures.size}" }
                HashesToOperate(
                    eip712Hash = signatures[0],
                    eip7702Hash = signatures[1],
                )
            }
        }
    }

    private suspend fun getEIP7702DataForGasless(
        gaslessDataProvider: EthereumGaslessDataProvider,
    ): EIP7702AuthorizationData {
        return when (val dataResult = gaslessDataProvider.prepareEIP7702AuthorizationData(isV2 = true)) {
            is Result.Failure -> throw dataResult.error
            is Result.Success -> dataResult.data
        }
    }

    private fun BigInteger.toFormattedHex(bytes: Int): String {
        return toByteArray().normalizeByteArray(bytes).toHexString().formatHex()
    }

    private data class HashesToOperate(
        val eip712Hash: ByteArray,
        val eip7702Hash: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as HashesToOperate

            if (!eip712Hash.contentEquals(other.eip712Hash)) return false
            if (!eip7702Hash.contentEquals(other.eip7702Hash)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = eip712Hash.contentHashCode()
            result = 31 * result + eip7702Hash.contentHashCode()
            return result
        }
    }
}

internal data class SignedGaslessData(
    val eip712Signature: String,
    val eip7702Auth: Eip7702Authorization,
    val eip712Hash: String,
)