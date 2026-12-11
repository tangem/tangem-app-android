package com.tangem.features.earn.vault.impl.transaction

import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.ApprovalERC20TokenCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.withGasLimit
import com.tangem.common.extensions.hexToBytes
import com.tangem.domain.earn.vault.models.EarnVaultBatch
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.test.mock.earn.MockEarnVault
import java.math.BigDecimal
import java.math.BigInteger

internal object VaultBatchTestFactory {

    const val VAULT = "0xabcdef1111111111111111111111111111111111"
    const val PROVISIONER = "0x22222222222222222222222222222222222abcde"
    const val STRANGER = "0x9999999999999999999999999999999999999999"
    const val WETH = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"
    const val USDC = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    private const val OWNER = "0xaddress"

    private const val DEPOSIT_CALLDATA = "6e553f65"
    private const val REDEEM_CALLDATA = "ba087652"
    private const val APPROVE_SELECTOR_ONLY = "095ea7b3"

    val depositCalldata: ByteArray = DEPOSIT_CALLDATA.hexToBytes()
    val redeemCalldata: ByteArray = REDEEM_CALLDATA.hexToBytes()
    val approveSelectorOnly: ByteArray = APPROVE_SELECTOR_ONLY.hexToBytes()

    private val defaultFee: Fee.Ethereum = Fee.Ethereum.Legacy(
        amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
        gasLimit = BigInteger.valueOf(240_000),
        gasPrice = BigInteger.valueOf(4_000_000_000),
    )

    val transferCalldata: ByteArray =
        ("a9059cbb" + "0".repeat(24) + STRANGER.removePrefix("0x") + "0".repeat(63) + "1").hexToBytes()

    val transferToProvisionerCalldata: ByteArray =
        ("a9059cbb" + "0".repeat(24) + PROVISIONER.removePrefix("0x") + "0".repeat(63) + "1").hexToBytes()

    fun approveCalldata(spender: String, amount: BigDecimal = BigDecimal.ONE): ByteArray =
        ApprovalERC20TokenCallData(
            spenderAddress = spender,
            amount = Amount(currencySymbol = "WETH", value = amount, decimals = 0),
        ).data

    fun createStep(
        type: EarnVaultStepType = EarnVaultStepType.APPROVE,
        to: String = PROVISIONER,
        data: ByteArray = redeemCalldata,
        gasLimit: BigInteger = BigInteger.valueOf(180_000),
    ) = EarnVaultStep(type = type, to = to, data = data, gasLimit = gasLimit, chainId = 1)

    @Suppress("LongParameterList")
    fun createStepTransaction(
        type: EarnVaultStepType = EarnVaultStepType.DEPOSIT,
        gasLimit: Long = 180_000,
        to: String = PROVISIONER,
        data: ByteArray = depositCalldata,
        value: BigDecimal? = BigDecimal.ZERO,
        fee: Fee.Ethereum? = defaultFee,
    ) = VaultStepTransaction(
        type = type,
        transaction = TransactionData.Uncompiled(
            amount = Amount(currencySymbol = "ETH", value = value, decimals = 18),
            fee = fee?.withGasLimit(BigInteger.valueOf(gasLimit)),
            sourceAddress = OWNER,
            destinationAddress = to,
            extras = EthereumTransactionExtras(
                callData = CompiledSmartContractCallData(data),
                gasLimit = BigInteger.valueOf(gasLimit),
                nonce = null,
            ),
        ),
    )

    fun createDepositApprove(to: String = WETH, spender: String = VAULT, amount: BigDecimal = BigDecimal.ONE) =
        createStep(type = EarnVaultStepType.APPROVE, to = to, data = approveCalldata(spender, amount))

    fun createDeposit(to: String = PROVISIONER, data: ByteArray = depositCalldata) =
        createStep(type = EarnVaultStepType.DEPOSIT, to = to, data = data)

    fun createBatch(steps: List<EarnVaultStep>, mode: EarnVaultMode = EarnVaultMode.INSTANT) =
        EarnVaultBatch(batchId = "3f7d1d0a-7b2c-4e0a-9f0e-2d1c8b7a6e5f", mode = mode, steps = steps)

    fun createMarket(
        isWrapNative: Boolean = true,
        wrappedTokenAddress: String? = WETH,
        contractAddress: String? = null,
        decimals: Int = 18,
    ): EarnVaultMarket {
        val market = MockEarnVault.createMarket(contractAddress = contractAddress, isWrapNative = isWrapNative)
        return market.copy(
            token = market.token.copy(decimals = decimals),
            vaultAddress = VAULT,
            wrappedTokenAddress = wrappedTokenAddress,
            wrapGasLimit = BigInteger.valueOf(60_000),
            unwrapGasLimit = BigInteger.valueOf(45_000),
        )
    }

    fun createVerifiedDeposit(
        owner: String,
        market: EarnVaultMarket = createMarket(),
        preparation: EarnVaultDepositPreparation = EarnVaultDepositPreparation(createBatch(emptyList()), BigDecimal.ONE),
    ) = VerifiedVaultBatch.Deposit(
        preparation = preparation,
        market = market,
        blockchain = Blockchain.Ethereum,
        owner = owner,
    )

    fun createVerifiedWithdrawal(owner: String, market: EarnVaultMarket = createMarket()) =
        VerifiedVaultBatch.Withdrawal(
            preparation = EarnVaultWithdrawPreparation(
                batch = createBatch(emptyList()),
                expectedAmount = BigDecimal.ONE,
                minAmount = BigDecimal.ONE,
                unwrapAmount = null,
            ),
            market = market,
            blockchain = Blockchain.Ethereum,
            owner = owner,
        )
}