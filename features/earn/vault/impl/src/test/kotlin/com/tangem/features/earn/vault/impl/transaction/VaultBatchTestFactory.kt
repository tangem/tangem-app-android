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
    const val RECEIVER = "0x3333333333333333333333333333333333333333"
    private const val OWNER = "0xaddress"

    /** The amount every default provisioner call spends and promises, in minimal units */
    val AMOUNT_UNITS: BigInteger = BigInteger.TEN.pow(18)

    /** A real ERC-8021 attribution tail: codes, their length 0x0c, schema 0x00 and the 0x8021 marker */
    const val ERC8021_SUFFIX = "7262774569664f74766c6e75" + "0c00" + "80218021802180218021802180218021"

    private const val DEPOSIT_SELECTOR = "8b6099db"
    private const val REDEEM_SELECTOR = "43bcfab6"
    private const val WITHDRAW_SELECTOR = "16762eed"
    private const val REQUEST_REDEEM_SELECTOR = "afcc944a"
    private const val WORD_HEX_LENGTH = 64

    private const val DEPOSIT_CALLDATA = "6e553f65"
    private const val REDEEM_CALLDATA = "ba087652"
    private const val APPROVE_SELECTOR_ONLY = "095ea7b3"

    val depositCalldata: ByteArray = DEPOSIT_CALLDATA.hexToBytes()
    val redeemCalldata: ByteArray = REDEEM_CALLDATA.hexToBytes()
    val approveSelectorOnly: ByteArray = APPROVE_SELECTOR_ONLY.hexToBytes()

    private const val HEX_RADIX = 16

    private val defaultFee: Fee.Ethereum = Fee.Ethereum.Legacy(
        amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
        gasLimit = BigInteger.valueOf(240_000),
        gasPrice = BigInteger.valueOf(4_000_000_000),
    )

    val transferCalldata: ByteArray =
        ("a9059cbb" + "0".repeat(24) + STRANGER.removePrefix("0x") + "0".repeat(63) + "1").hexToBytes()

    val transferToProvisionerCalldata: ByteArray =
        ("a9059cbb" + "0".repeat(24) + PROVISIONER.removePrefix("0x") + "0".repeat(63) + "1").hexToBytes()

    fun approveCalldata(spender: String, amount: BigDecimal? = AMOUNT_UNITS.toBigDecimal()): ByteArray =
        ApprovalERC20TokenCallData(
            spenderAddress = spender,
            amount = amount?.let { Amount(currencySymbol = "WETH", value = it, decimals = 0) },
        ).data

    fun depositCall(
        token: String = WETH,
        spent: BigInteger = AMOUNT_UNITS,
        minOut: BigInteger = AMOUNT_UNITS,
        receiver: String = RECEIVER,
    ): ByteArray = provisionerCall(
        DEPOSIT_SELECTOR,
        addressWord(token),
        uintWord(spent),
        uintWord(minOut),
        addressWord(receiver),
    )

    fun redeemCall(
        token: String = WETH,
        spent: BigInteger = AMOUNT_UNITS,
        minOut: BigInteger = AMOUNT_UNITS,
        receiver: String = RECEIVER,
    ): ByteArray = provisionerCall(
        REDEEM_SELECTOR,
        addressWord(token),
        uintWord(spent),
        uintWord(minOut),
        addressWord(receiver),
    )

    fun withdrawCall(
        token: String = WETH,
        minOut: BigInteger = AMOUNT_UNITS,
        spent: BigInteger = AMOUNT_UNITS,
        receiver: String = RECEIVER,
    ): ByteArray = provisionerCall(
        WITHDRAW_SELECTOR,
        addressWord(token),
        uintWord(minOut),
        uintWord(spent),
        addressWord(receiver),
    )

    fun requestRedeemCall(
        token: String = WETH,
        spent: BigInteger = AMOUNT_UNITS,
        minOut: BigInteger = AMOUNT_UNITS,
        receiver: String = RECEIVER,
    ): ByteArray = provisionerCall(
        REQUEST_REDEEM_SELECTOR,
        addressWord(token),
        uintWord(spent),
        uintWord(minOut),
        uintWord(BigInteger.ZERO),
        uintWord(BigInteger.ZERO),
        uintWord(BigInteger.ZERO),
        uintWord(BigInteger.ZERO),
        addressWord(receiver),
    )

    fun provisionerCall(selector: String, vararg words: String): ByteArray =
        (selector + words.joinToString(separator = "")).hexToBytes()

    fun addressWord(address: String): String = address.removePrefix("0x").padStart(WORD_HEX_LENGTH, '0')

    fun uintWord(value: BigInteger): String = value.toString(HEX_RADIX).padStart(WORD_HEX_LENGTH, '0')

    fun ByteArray.withErc8021Suffix(): ByteArray = this + ERC8021_SUFFIX.hexToBytes()

    /** The provisioner call of [type] with defaults matching [createMarket] and [RECEIVER] */
    fun defaultCallOf(type: EarnVaultStepType): ByteArray = when (type) {
        EarnVaultStepType.DEPOSIT -> depositCall()
        EarnVaultStepType.REDEEM -> redeemCall()
        EarnVaultStepType.WITHDRAW -> withdrawCall()
        EarnVaultStepType.REQUEST_REDEEM -> requestRedeemCall()
        else -> redeemCalldata
    }

    fun createStep(
        type: EarnVaultStepType = EarnVaultStepType.APPROVE,
        to: String = PROVISIONER,
        data: ByteArray = defaultCallOf(type),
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

    fun createDepositApprove(
        to: String = WETH,
        spender: String = VAULT,
        amount: BigDecimal? = AMOUNT_UNITS.toBigDecimal(),
    ) = createStep(type = EarnVaultStepType.APPROVE, to = to, data = approveCalldata(spender, amount))

    fun createDeposit(to: String = PROVISIONER, data: ByteArray = depositCall()) =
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
        preparation: EarnVaultDepositPreparation = EarnVaultDepositPreparation(
            batch = createBatch(emptyList()),
            amount = BigDecimal.ONE,
            amountUnits = AMOUNT_UNITS,
        ),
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
                minAmountUnits = AMOUNT_UNITS,
                unwrapAmount = null,
            ),
            market = market,
            blockchain = Blockchain.Ethereum,
            owner = owner,
        )
}