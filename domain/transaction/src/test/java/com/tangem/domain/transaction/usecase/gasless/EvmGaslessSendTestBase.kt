package com.tangem.domain.transaction.usecase.gasless

import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.blockchain.blockchains.ethereum.models.EIP7702AuthorizationData
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.PendingTransactionHandler
import com.tangem.blockchain.common.TransactionSigner
import com.tangem.blockchain.common.Wallet
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.extensions.Result
import com.tangem.common.CompletionResult
import com.tangem.common.card.EllipticCurve
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.crypto.CryptoUtils
import com.tangem.crypto.Secp256k1
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesProvider
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.transaction.usecase.TransactionSignerProvider
import com.tangem.domain.walletmanager.WalletManagersFacade
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import java.math.BigInteger

/** A USDC-paid send on Ethereum, signed with a real key so the signatures and hashes are the ones the service gets */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal abstract class EvmGaslessSendTestBase {

    protected val walletManagersFacade: WalletManagersFacade = mockk()
    protected val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    protected val nonPortfolioCurrenciesProvider: NonPortfolioCurrenciesProvider = mockk()
    protected val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
    protected val signerProvider: TransactionSignerProvider = mockk()
    protected val signer: TransactionSigner = mockk()
    protected val walletManager: WalletManager = mockk(
        moreInterfaces = arrayOf(EthereumGaslessDataProvider::class, PendingTransactionHandler::class),
    )
    protected val gaslessDataProvider = walletManager as EthereumGaslessDataProvider
    protected val pendingTransactionHandler = walletManager as PendingTransactionHandler

    protected val sut = CreateAndSendEvmGaslessTransactionUseCase(
        walletManagersFacade = walletManagersFacade,
        singleAccountListSupplier = singleAccountListSupplier,
        nonPortfolioCurrenciesProvider = nonPortfolioCurrenciesProvider,
        gaslessTransactionRepository = gaslessTransactionRepository,
        signerProvider = signerProvider,
    )

    protected val userWalletId = UserWalletId(stringValue = "0123456789")
    protected val userWallet: UserWallet = mockk { every { walletId } returns userWalletId }
    protected val usdc = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Ethereum,
        contractAddress = USDC_CONTRACT,
        symbol = "USDC",
        decimals = 6,
    )

    @BeforeAll
    fun initCrypto() {
        CryptoUtils.initCrypto()
    }

    @BeforeEach
    fun resetBase() {
        clearMocks(
            walletManagersFacade,
            singleAccountListSupplier,
            nonPortfolioCurrenciesProvider,
            gaslessTransactionRepository,
            signerProvider,
            signer,
            walletManager,
        )
        every { walletManager.wallet.blockchain } returns Blockchain.Ethereum
        every { walletManager.wallet.publicKey } returns Wallet.PublicKey(
            seedKey = CryptoUtils.generatePublicKey(PRIVATE_KEY, EllipticCurve.Secp256k1),
            derivationType = null,
        )
        coEvery { singleAccountListSupplier.getSyncOrNull(userWalletId) } returns null
        coEvery { nonPortfolioCurrenciesProvider.findCurrency(userWalletId, usdc.id) } returns usdc
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, usdc.network) } returns walletManager
        coEvery { gaslessDataProvider.getGaslessContractNonce(SOURCE_ADDRESS) } returns Result.Success(CHAIN_NONCE)
        coEvery { gaslessDataProvider.prepareEIP7702AuthorizationData(isV2 = true) } returns Result.Success(
            EIP7702AuthorizationData(
                chainId = 1,
                nonce = BigInteger.ZERO,
                data = ByteArray(size = 32) { 2 },
                executorAddress = EXECUTOR,
            ),
        )
        coEvery { pendingTransactionHandler.addPendingGaslessTransaction(any(), any()) } returns Unit
        coEvery { gaslessTransactionRepository.getTokenFeeReceiverAddress() } returns FEE_RECEIVER
        every { gaslessTransactionRepository.getChainIdForNetwork(usdc.network) } returns 1
        every { signerProvider(userWallet) } returns signer
        coEvery { signer.sign(any<List<ByteArray>>(), any()) } coAnswers {
            val hashes = firstArg<List<ByteArray>>()
            CompletionResult.Success(hashes.map { Secp256k1.ecdsaSignDigest(it, PRIVATE_KEY) })
        }
    }

    protected companion object {
        const val USDC_CONTRACT = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val SOURCE_ADDRESS = "0x7f56aab66955bc02cc6b2870d4cddc12b0221c55"
        const val EXECUTOR = "0x5b38da6a701c568545dcfcb03fcb875f56beddc4"
        const val FEE_RECEIVER = "0x3a1f7e2c9b4d5e6f80912a3b4c5d6e7f8091a2b3"
        const val TX_HASH = "0xhash"
        val PRIVATE_KEY = ByteArray(size = 32) { 1 }
        val CHAIN_NONCE: BigInteger = BigInteger.valueOf(41)
    }
}