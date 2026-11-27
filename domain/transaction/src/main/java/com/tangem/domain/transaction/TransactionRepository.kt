package com.tangem.domain.transaction

import com.tangem.blockchain.common.*
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionSendResult
import com.tangem.blockchain.common.transaction.TransactionsSendResult
import com.tangem.blockchain.nft.models.NFTAsset
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.models.EventTransactionTypeDto
import com.tangem.domain.transaction.models.SignedEvmTransaction
import java.math.BigInteger

interface TransactionRepository {

    @Suppress("LongParameterList")
    suspend fun createTransaction(
        amount: Amount,
        fee: Fee?,
        memo: String?,
        destination: String,
        userWalletId: UserWalletId,
        network: Network,
        txExtras: TransactionExtras?,
    ): TransactionData.Uncompiled

    @Suppress("LongParameterList")
    suspend fun createTransferTransaction(
        amount: Amount,
        fee: Fee?,
        memo: String?,
        destination: String,
        userWalletId: UserWalletId,
        network: Network,
        nonce: BigInteger? = null,
    ): TransactionData.Uncompiled

    @Suppress("LongParameterList")
    suspend fun createNFTTransferTransaction(
        ownerAddress: String,
        nftAsset: NFTAsset,
        fee: Fee?,
        memo: String?,
        destinationAddress: String,
        userWalletId: UserWalletId,
        network: Network,
    ): TransactionData.Uncompiled

    @Suppress("LongParameterList")
    suspend fun createApprovalTransaction(
        amount: Amount,
        approvalAmount: Amount?,
        fee: Fee?,
        contractAddress: String,
        spenderAddress: String,
        userWalletId: UserWalletId,
        network: Network,
    ): TransactionData.Uncompiled

    @Suppress("LongParameterList")
    suspend fun validateTransaction(
        amount: Amount,
        fee: Fee?,
        memo: String?,
        destination: String,
        userWalletId: UserWalletId,
        network: Network,
    ): Result<Unit>

    suspend fun sendTransaction(
        txData: TransactionData,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<TransactionSendResult>

    suspend fun sendMultipleTransactions(
        txsData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
        sendMode: TransactionSender.MultipleTransactionSendMode = TransactionSender.MultipleTransactionSendMode.DEFAULT,
    ): com.tangem.blockchain.extensions.Result<TransactionsSendResult>

    fun createTransactionDataExtras(
        callData: SmartContractCallData,
        network: Network,
        nonce: BigInteger?,
        gasLimit: BigInteger?,
    ): TransactionExtras

    suspend fun prepareForSend(
        transactionData: TransactionData,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<ByteArray>

    suspend fun prepareForSendMultiple(
        transactionData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<List<ByteArray>>

    suspend fun prepareAndSign(
        transactionData: TransactionData,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<ByteArray>

    suspend fun prepareAndSignMultiple(
        transactionData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<List<ByteArray>>

    /**
     * Signs [transactionData] with one tap and assigns consecutive nonces, sending nothing. Fails in a non-EVM
     * network and in an EVM network that signs one by one.
     */
    suspend fun signEvmBatch(
        transactionData: List<TransactionData>,
        signer: TransactionSigner,
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<List<SignedEvmTransaction>>

    suspend fun getEvmPendingNonce(
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<BigInteger>

    /** @return the hash of the sent transaction */
    suspend fun broadcastSignedTransaction(
        rawTransaction: String,
        userWalletId: UserWalletId,
        network: Network,
    ): com.tangem.blockchain.extensions.Result<String>

    suspend fun sendTransactionHash(hash: String, transactionType: EventTransactionTypeDto, userAddress: String?)
}