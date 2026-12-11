package com.tangem.feature.swap.domain.fee

import android.util.Base64
import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.Raise
import arrow.core.raise.catch
import arrow.core.raise.either
import com.tangem.blockchain.blockchains.solana.SolanaTransactionHelper
import com.tangem.blockchain.blockchains.tron.tokenmethods.TronTransferTokenCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchain.yieldsupply.providers.YieldModuleUpgradeUnavailableException
import com.tangem.blockchain.yieldsupply.providers.YieldModuleVersionIndeterminateException
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplySwapCallData
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.common.extensions.hexToBytes
import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.GaslessApproval
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.isGasless
import com.tangem.domain.transaction.usecase.CreateApprovalTransactionUseCase
import com.tangem.domain.transaction.models.tron.TronGaslessApprove
import com.tangem.domain.transaction.models.tron.TronGaslessSwap
import com.tangem.domain.transaction.usecase.CreateTransactionDataExtrasUseCase
import com.tangem.domain.transaction.usecase.CreateTransferTransactionUseCase
import com.tangem.domain.transaction.usecase.GetEthSpecificFeeUseCase
import com.tangem.domain.transaction.usecase.GetFeeUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForGaslessUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForTokenUseCase
import com.tangem.domain.transaction.usecase.gasless.GetTronGaslessFeeUseCase
import com.tangem.domain.transaction.usecase.gasless.IsTronGaslessSupportedUseCase
import com.tangem.domain.utils.convertToSdkAmount
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.yield.supply.usecase.WrapYieldSwapCallDataWithUpgradeUseCase
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.tron.toTransactionExtras
import com.tangem.feature.swap.domain.tron.toTronGaslessSwapOrNull
import com.tangem.feature.swap.domain.tron.transferInsteadOfTronSwap
import com.tangem.feature.swap.domain.tron.tronSwapPayload
import com.tangem.features.swap.SwapFeatureToggles
import com.tangem.lib.crypto.BlockchainUtils.SOLANA_TRANSACTION_SIZE_THRESHOLD_BYTES
import com.tangem.lib.crypto.BlockchainUtils.isPsbtSwapSupported
import com.tangem.lib.crypto.BlockchainUtils.isSolana
import com.tangem.lib.crypto.BlockchainUtils.isTron
import com.tangem.utils.extensions.orZero
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * Calculates the on-chain transaction fee for a DEX swap.
 *
 * [REDACTED_TASK_KEY] — extracted verbatim from `SwapInteractorImpl.loadFeeForDex`,
 * `getFeeDataForDexSwap` and `getFeeDataForSolanaDexSwap` so the DEX-fee strategy is testable in
 * isolation. The original methods are intentionally retained in `SwapInteractorImpl` until the
 * caller is migrated to delegate to this calculator (the migration is deferred — see plan).
 *
 * Strategy selection mirrors the source: Solana uses [TransactionData.Compiled] from the
 * Express-supplied `txData` and skips the gas patch; everything else uses
 * [TransactionData.Uncompiled] and applies the 12% gas-limit bump via [patchEthGasLimitForSwap]. A native-paid
 * swap out of the yield module takes the 40% bump of [patchEthGasLimitForYieldSwap] instead.
 *
 * If [GetFeeUseCase] throws `IllegalStateException` (e.g. payload too large to estimate), the
 * calculator falls back to [GetEthSpecificFeeUseCase] using the gas value carried by the Express
 * transaction model — same as the production path.
 *
 * @see DexFeeResult for the returned shape.
 */
@Suppress("LongParameterList", "LargeClass", "TooManyFunctions")
class DexSwapFeeCalculator(
    private val getFeeUseCase: GetFeeUseCase,
    private val getEthSpecificFeeUseCase: GetEthSpecificFeeUseCase,
    private val getFeeForTokenUseCase: GetFeeForTokenUseCase,
    private val getFeeForGaslessUseCase: GetFeeForGaslessUseCase,
    private val createTransactionExtrasUseCase: CreateTransactionDataExtrasUseCase,
    private val walletManagersFacade: WalletManagersFacade,
    private val patchEthGasLimitForSwap: PatchEthGasLimitForSwap,
    private val patchEthGasLimitForYieldSwap: PatchEthGasLimitForSwap,
    private val wrapYieldSwapCallDataWithUpgradeUseCase: WrapYieldSwapCallDataWithUpgradeUseCase,
    private val getTronGaslessFeeUseCase: GetTronGaslessFeeUseCase,
    private val isTronGaslessSupportedUseCase: IsTronGaslessSupportedUseCase,
    private val createApprovalTransactionUseCase: CreateApprovalTransactionUseCase,
    private val createTransferTransactionUseCase: CreateTransferTransactionUseCase,
    private val swapFeatureToggles: SwapFeatureToggles,
) {

    suspend fun calculate(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        selectedToken: CryptoCurrencyStatus? = null,
        permissionState: PermissionDataState = PermissionDataState.Empty,
        isGasless: Boolean = false,
    ): Either<GetFeeError, DexFeeResult> = either {
        val networkRawId = fromSwapCurrencyStatus.currency.network.rawId
        val nativeCoinDecimals = Blockchain.fromNetworkId(networkRawId)?.decimals()
            ?: raise(GetFeeError.UnknownError)
        val otherNativeFee = transaction.otherNativeFeeWei
            ?.movePointLeft(nativeCoinDecimals)
            ?: BigDecimal.ZERO

        when {
            isPsbtSwapSupported(networkRawId) -> calculatePsbtFee(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                transaction = transaction,
                nativeCoinDecimals = nativeCoinDecimals,
                otherNativeFee = otherNativeFee,
            )
            isSolana(networkRawId) -> calculateSolanaFee(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                transaction = transaction,
                otherNativeFee = otherNativeFee,
            )
            isTron(networkRawId) && isGasless -> calculateTronGaslessFee(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                transaction = transaction,
                selectedToken = selectedToken,
            )
            isTron(networkRawId) -> calculateTronFee(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                transaction = transaction,
                otherNativeFee = otherNativeFee,
            )
            isGasless -> calculateEvmGaslessFee(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                transaction = transaction,
                selectedToken = selectedToken,
                permissionState = permissionState,
            )
            else -> calculateEvmFee(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                transaction = transaction,
                selectedToken = selectedToken,
                permissionState = permissionState,
                otherNativeFee = otherNativeFee,
            )
        }
    }

    private suspend fun Raise<GetFeeError>.calculateEvmGaslessFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        selectedToken: CryptoCurrencyStatus?,
        permissionState: PermissionDataState,
    ): DexFeeResult {
        if (fromSwapCurrencyStatus.currency !is CryptoCurrency.Token) {
            raise(GetFeeError.GaslessError.NetworkIsNotSupported)
        }
        val network = fromSwapCurrencyStatus.currency.network
        val nativeAmount = requireNoNativeCoin(transaction, network)
        // State override is applied by the SDK only for a token amount — it takes the token contract from it
        val estimationAmount = if (permissionState is PermissionDataState.PermissionSettings) {
            transaction.fromAmount.value.convertToSdkAmount(fromSwapCurrencyStatus.status)
        } else {
            nativeAmount
        }

        val extras = createTransactionExtrasUseCase(data = transaction.txData, network = network)
            .getOrNull() ?: raise(GetFeeError.UnknownError)
        val transactionData = TransactionData.Uncompiled(
            amount = estimationAmount,
            destinationAddress = transaction.txTo,
            fee = null,
            sourceAddress = transaction.txFrom,
            extras = extras,
        )

        val approval = (permissionState as? PermissionDataState.PermissionSettings)
            ?.let { createGaslessApproval(fromSwapCurrencyStatus, transaction, it) }

        val fee = getEvmGaslessFee(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            transactionData = transactionData,
            selectedToken = selectedToken,
            approval = approval,
            sentAmount = null,
            nativeFeePatch = patchEthGasLimitForSwap,
        )
        return DexFeeResult(
            transactionFee = TransactionFeeResult.LoadedExtended(fee),
            otherNativeFee = BigDecimal.ZERO,
            gas = transaction.gas,
        )
    }

    /**
     * Gasless fee of a swap out of the yield module: the relayer calls `swap` on the module, which spends its own
     * protocol balance and approves the router itself, so no approve joins the batch.
     */
    suspend fun calculateYieldGasless(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        yieldModuleAddress: String,
        selectedToken: CryptoCurrencyStatus?,
    ): Either<GetFeeError, DexFeeResult> = either {
        val fromCurrency = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token
            ?: raise(GetFeeError.GaslessError.NetworkIsNotSupported)
        val network = fromCurrency.network
        requireNoNativeCoin(transaction, network)

        val walletAddress = fromSwapCurrencyStatus.status.value.networkAddress
            ?.defaultAddress
            ?.value
            ?: raise(GetFeeError.UnknownError)
        val spenderAddress = transaction.allowanceContract ?: raise(GetFeeError.UnknownError)

        val swapCallData = catch(
            block = {
                buildYieldSwapCallData(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    txTo = transaction.txTo,
                    dexCallData = transaction.txData,
                    amount = transaction.fromAmount.value,
                    spenderAddress = spenderAddress,
                )
            },
            catch = { error ->
                when (error) {
                    is YieldModuleUpgradeUnavailableException,
                    is YieldModuleVersionIndeterminateException,
                    -> raise(GetFeeError.GaslessError.ModuleUpdateUnavailable)
                    else -> raise(GetFeeError.GaslessError.DataError(error))
                }
            },
        )
        val extras = createTransactionExtrasUseCase(callData = swapCallData, network = network)
            .getOrNull() ?: raise(GetFeeError.UnknownError)
        val transactionData = TransactionData.Uncompiled(
            // A yield-supply amount names the sold token to the fee plan, and the SDK still calls the module
            amount = transaction.fromAmount.value.convertToSdkAmount(fromSwapCurrencyStatus.status),
            destinationAddress = yieldModuleAddress,
            fee = null,
            sourceAddress = walletAddress,
            extras = extras,
        )

        val fee = getEvmGaslessFee(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            transactionData = transactionData,
            selectedToken = selectedToken,
            approval = null,
            sentAmount = transaction.fromAmount.value,
            nativeFeePatch = patchEthGasLimitForYieldSwap,
        )
        DexFeeResult(
            transactionFee = TransactionFeeResult.LoadedExtended(fee),
            otherNativeFee = BigDecimal.ZERO,
            gas = transaction.gas,
        )
    }

    /** The gasless executor always calls with value = 0, and a bridge fee is paid in the native coin. */
    private fun Raise<GetFeeError>.requireNoNativeCoin(
        transaction: ExpressTransactionModel.DEX,
        network: Network,
    ): Amount {
        val txValue = transaction.txValue ?: raise(GetFeeError.UnknownError)
        val nativeAmount = createNativeAmountForDex(txValue, network)
        val isNativeCoinRequired = nativeAmount.value.orZero().signum() != 0 ||
            transaction.otherNativeFeeWei.orZero().signum() != 0
        if (isNativeCoinRequired) raise(GetFeeError.GaslessError.NetworkIsNotSupported)
        return nativeAmount
    }

    private suspend fun Raise<GetFeeError>.getEvmGaslessFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transactionData: TransactionData.Uncompiled,
        selectedToken: CryptoCurrencyStatus?,
        approval: GaslessApproval?,
        sentAmount: BigDecimal?,
        nativeFeePatch: PatchEthGasLimitForSwap,
    ): TransactionFeeExtended {
        val feeExtended = when (val feeToken = selectedToken?.currency) {
            is CryptoCurrency.Token -> getFeeForTokenUseCase(
                userWallet = fromSwapCurrencyStatus.userWallet,
                token = feeToken,
                transactionData = transactionData,
                sentAmount = sentAmount,
                approval = approval,
            )
            is CryptoCurrency.Coin, null -> getFeeForGaslessUseCase(
                userWallet = fromSwapCurrencyStatus.userWallet,
                network = fromSwapCurrencyStatus.currency.network,
                transactionData = transactionData,
                sentAmount = sentAmount,
                sentCurrencyStatus = fromSwapCurrencyStatus.status,
                approval = approval,
            )
        }.bind()

        // Paid in the native coin, the swap is a regular transaction and gets the native path's gas-limit margin
        return if (feeExtended.isGasless) {
            feeExtended
        } else {
            val patchedFee = nativeFeePatch(feeExtended.transactionFee)
            feeExtended.copy(transactionFee = patchedFee, nativeFee = patchedFee)
        }
    }

    private suspend fun Raise<GetFeeError>.createGaslessApproval(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        permission: PermissionDataState.PermissionSettings,
    ): GaslessApproval {
        val token = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token
            ?: raise(GetFeeError.GaslessError.NetworkIsNotSupported)
        val approvalTransaction = createApprovalTransactionUseCase(
            cryptoCurrencyStatus = fromSwapCurrencyStatus.status,
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            amount = when (permission.type) {
                ApproveType.LIMITED -> transaction.fromAmount.value
                ApproveType.UNLIMITED -> null
            },
            contractAddress = token.contractAddress,
            spenderAddress = permission.spenderAddress,
        ).getOrElse { raise(GetFeeError.DataError(it)) }

        return GaslessApproval(
            spenderAddress = permission.spenderAddress,
            approvalTransaction = approvalTransaction,
        )
    }

    /**
     * UTXO PSBT swaps arrive as a ready-made PSBT whose miner fee is implied by
     * sum(inputs) - sum(outputs); a single provider-fixed tier with no gas bump.
     */
    private suspend fun Raise<GetFeeError>.calculatePsbtFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        nativeCoinDecimals: Int,
        otherNativeFee: BigDecimal,
    ): DexFeeResult {
        val network = fromSwapCurrencyStatus.currency.network
        val feeSatoshi = walletManagersFacade.getPsbtFee(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = network,
            psbtBase64 = transaction.txData,
        ) ?: raise(GetFeeError.UnknownError)
        val feeAmount = Amount(
            currencySymbol = network.currencySymbol,
            value = feeSatoshi.movePointLeft(nativeCoinDecimals),
            decimals = nativeCoinDecimals,
        )
        return DexFeeResult(
            transactionFee = TransactionFeeResult.Loaded(TransactionFee.Single(normal = Fee.Common(feeAmount))),
            otherNativeFee = otherNativeFee,
            gas = null,
        )
    }

    private suspend fun Raise<GetFeeError>.calculateSolanaFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        otherNativeFee: BigDecimal,
    ): DexFeeResult {
        val transactionBytes = Base64.decode(transaction.txData, Base64.NO_WRAP)
        val formattedHash = getFormattedHash(transactionBytes)

        // TODO Update after new firmware [REDACTED_JIRA]
        if (formattedHash.size > SOLANA_TRANSACTION_SIZE_THRESHOLD_BYTES &&
            fromSwapCurrencyStatus.userWallet is UserWallet.Cold
        ) {
            raise(GetFeeError.BlockchainErrors.TooLargeSolanaTransactionError)
        }

        val solanaFee = getFeeDataForSolanaDexSwap(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            transactionBytes = transactionBytes,
        )
        return DexFeeResult(
            transactionFee = TransactionFeeResult.Loaded(solanaFee),
            otherNativeFee = otherNativeFee,
            gas = null,
        )
    }

    private suspend fun Raise<GetFeeError>.calculateEvmFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        selectedToken: CryptoCurrencyStatus?,
        permissionState: PermissionDataState,
        otherNativeFee: BigDecimal,
    ): DexFeeResult {
        val rawFeeResult = getFeeDataForDexSwap(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            transaction = transaction,
            selectedToken = selectedToken,
            permissionState = permissionState,
        ).bind()
        // Apply the 12% bump on EVM, mirroring SwapInteractorImpl.loadFeeForDex.
        // The original cast `(fee as TransactionFeeResult.Loaded)` only holds when
        // selectedToken == null; we defensively support LoadedExtended too so the calculator
        // also handles the gasless-token DEX branch (currently unreachable from production
        // callers, kept for symmetry with the CEX calculator).
        val patched: TransactionFeeResult = when (rawFeeResult) {
            is TransactionFeeResult.Loaded ->
                TransactionFeeResult.Loaded(patchEthGasLimitForSwap(rawFeeResult.fee))
            is TransactionFeeResult.LoadedExtended ->
                TransactionFeeResult.LoadedExtended(
                    rawFeeResult.fee.copy(
                        transactionFee = patchEthGasLimitForSwap(rawFeeResult.fee.transactionFee),
                    ),
                )
        }
        return DexFeeResult(
            transactionFee = patched,
            otherNativeFee = otherNativeFee,
            gas = transaction.gas,
        )
    }

    /**
     * TRON DEX swap fee.
     *
     * The provider ships a whole serialized transaction in `txData` rather than the plain call data
     * an EVM payload carries, and it is either a router call or a deposit transfer — [tronSwapPayload]
     * unpacks which, along with any memo to carry over. The extras it produces are what make the SDK
     * build (and energy-estimate) the right shape; no extras at all means a plain send.
     *
     * TRON has no EVM gas, so unlike [calculateEvmFee] there is no gas-limit bump and no
     * eth-specific fallback: the fee (bandwidth + energy) is estimated directly for a
     * [TransactionData.Uncompiled].
     */
    private suspend fun Raise<GetFeeError>.calculateTronFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        otherNativeFee: BigDecimal,
    ): DexFeeResult {
        val network = fromSwapCurrencyStatus.currency.network
        val txValue = transaction.txValue ?: raise(GetFeeError.UnknownError)
        val payload = transaction.tronSwapPayload() ?: raise(GetFeeError.UnknownError)
        val extras = payload.toTransactionExtras()

        val transactionData = TransactionData.Uncompiled(
            amount = createNativeAmountForDex(txValue, network),
            destinationAddress = transaction.txTo,
            fee = null,
            sourceAddress = transaction.txFrom,
            extras = extras,
        )
        val fee = getFeeUseCase(
            transactionData = transactionData,
            network = network,
            userWallet = fromSwapCurrencyStatus.userWallet,
        ).getOrNull() ?: raise(GetFeeError.UnknownError)

        return DexFeeResult(
            transactionFee = TransactionFeeResult.Loaded(fee),
            otherNativeFee = otherNativeFee,
            gas = null,
        )
    }

    private suspend fun Raise<GetFeeError>.calculateTronGaslessFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        selectedToken: CryptoCurrencyStatus?,
    ): DexFeeResult {
        val soldToken = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token
            ?: raise(GetFeeError.GaslessError.NetworkIsNotSupported)
        val hasBridgeFee = transaction.otherNativeFeeWei.orZero().signum() != 0
        if (hasBridgeFee) raise(GetFeeError.GaslessError.NetworkIsNotSupported)
        val feeToken = when (val selected = selectedToken?.currency) {
            is CryptoCurrency.Token -> selected
            is CryptoCurrency.Coin -> raise(GetFeeError.GaslessError.NetworkIsNotSupported)
            null -> soldToken.takeIf {
                isTronGaslessSupportedUseCase(soldToken.network, soldToken)
            } ?: raise(GetFeeError.GaslessError.NoSupportedTokensFound)
        }
        if (swapFeatureToggles.isTronGaslessTransferEnabled) {
            transaction.transferInsteadOfTronSwap(soldToken = soldToken)?.let { transfer ->
                return DexFeeResult(
                    transactionFee = TransactionFeeResult.LoadedExtended(
                        calculateTronGaslessTransferFee(fromSwapCurrencyStatus, transfer, feeToken),
                    ),
                    otherNativeFee = BigDecimal.ZERO,
                    gas = null,
                )
            }
        }
        val swap = transaction.toTronGaslessSwapOrNull(soldToken = soldToken)
            ?: raise(GetFeeError.GaslessError.NetworkIsNotSupported)

        val feeExtended = getTronGaslessFeeUseCase.forSwap(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            swap = swap,
            feeToken = feeToken,
        ).mapLeft { error ->
            // Only a sold token that also pays the compensation is pulled from the balance the service checks.
            if (error is GetFeeError.GaslessError.TronAllowanceTooHigh && feeToken.id == soldToken.id) {
                error.withReapproval(fromSwapCurrencyStatus, swap, feeToken)
            } else {
                error
            }
        }.bind()

        return DexFeeResult(
            transactionFee = TransactionFeeResult.LoadedExtended(feeExtended),
            otherNativeFee = BigDecimal.ZERO,
            gas = null,
        )
    }

    private suspend fun Raise<GetFeeError>.calculateTronGaslessTransferFee(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transfer: TronTransferTokenCallData,
        feeToken: CryptoCurrency.Token,
    ): TransactionFeeExtended {
        val soldCurrency = fromSwapCurrencyStatus.currency
        val amount = transfer.amount.value ?: raise(GetFeeError.UnknownError)
        val transactionData = createTransferTransactionUseCase(
            amount = amount.movePointLeft(soldCurrency.decimals).convertToSdkAmount(fromSwapCurrencyStatus.status),
            memo = null,
            destination = transfer.destination,
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = soldCurrency.network,
        ).mapLeft(GetFeeError::DataError).bind()

        return getTronGaslessFeeUseCase(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            transactionData = transactionData,
            feeToken = feeToken,
        ).bind()
    }

    /**
     * The service checks the allowance, not the swap amount, so lowering the amount alone never makes this swap
     * payable: the allowance has to be lowered by a new exact approval. It is sized to leave both compensations in
     * the balance — the swap one is known from the refusal, the approval one is quoted separately and assumed to be
     * the swap one when that quote fails, since a swap always costs more than its approval.
     *
     * The swap compensation is requoted on every estimate, so it gets a margin: without one a slightly dearer quote
     * after the approval refuses the swap again and asks for one more paid approval. The approval replaces only the
     * spender allowance; what the router may pull stays and is left in the balance as well.
     */
    private suspend fun GetFeeError.GaslessError.TronAllowanceTooHigh.withReapproval(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        swap: TronGaslessSwap,
        feeToken: CryptoCurrency.Token,
    ): GetFeeError.GaslessError.TronAllowanceTooHigh {
        val swapCompensation = required - allowance
        val approveCompensation = getTronGaslessFeeUseCase.forApprove(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            approve = TronGaslessApprove(
                fromAddress = swap.fromAddress,
                tokenContract = swap.tokenContract,
                amount = BigInteger.TEN.pow(feeToken.decimals),
                spenderAddress = swap.spenderAddress,
            ),
            feeToken = feeToken,
        ).fold(
            ifLeft = { swapCompensation },
            ifRight = { it.transactionFee.normal.amount.value ?: swapCompensation },
        )
        val otherAllowances = allowances
            .filterKeys { address -> address != swap.spenderAddress }
            .values
            .fold(BigDecimal.ZERO, BigDecimal::add)
        val reserved = swapCompensation * REAPPROVAL_SWAP_COMPENSATION_FACTOR + approveCompensation + otherAllowances
        val swapAmount = swap.amount.toBigDecimal().movePointLeft(feeToken.decimals)
        val amount = minOf(swapAmount, balance - reserved).setScale(feeToken.decimals, RoundingMode.DOWN)
        if (amount.signum() <= 0) return this

        return copy(reapproval = GetFeeError.TronReapproval(spenderAddress = swap.spenderAddress, amount = amount))
    }

    /**
     * Yield-mode DEX fee path: routes the swap through the user's yield module proxy.
     *
     * Native fee is computed for a [TransactionData.Uncompiled] addressed to [yieldModuleAddress],
     * carrying the wrapped call data produced by [buildYieldSwapCallData]. The swap withdraws from the lending
     * protocol first, so both the estimate and the fallback take the 40% yield bump, like a yield module send.
     *
     * Fallback to [GetEthSpecificFeeUseCase] (with the gas limit carried by the Express transaction
     * model) is applied whenever the estimation cannot be obtained:
     *  - the native balance is empty;
     *  - [yieldModuleAddress] is `null` — yield module address could not be resolved upstream;
     *  - the user's own address is unknown — it is the sender of the call to the module, and the
     *    estimation would otherwise be attributed to `txFrom`, which is the module itself here;
     *  - the estimation call fails or throws `IllegalStateException` (e.g. payload too large).
     *
     * An on-chain revert of the estimation (see [isExecutionReverted]) is raised instead of priced: the swap would
     * fail and the user would only lose the network fee.
     *
     * Yield-module errors ([YieldModuleUpgradeUnavailableException],
     * [YieldModuleVersionIndeterminateException]) are mapped to [ExpressDataError.UnknownError]
     * to keep the unified error surface a single type.
     */
    suspend fun calculateYield(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        yieldModuleAddress: String?,
    ): Either<GetFeeError, DexFeeResult> = either {
        val fromCurrency = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token
            ?: raise(GetFeeError.UnknownError)
        val network = fromCurrency.network

        val nativeBalance = walletManagersFacade.getNativeTokenBalance(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            networkId = network.rawId,
            derivationPath = network.derivationPath.value,
        )

        val walletAddress = fromSwapCurrencyStatus.status.value.networkAddress
            ?.defaultAddress
            ?.value

        if (nativeBalance.signum() == 0 || yieldModuleAddress == null || walletAddress == null) {
            val gasLimit = transaction.gas ?: raise(GetFeeError.UnknownError)
            return@either ethSpecificFeeFallback(fromSwapCurrencyStatus, gasLimit).bind()
        }

        val spenderAddress = transaction.allowanceContract ?: raise(GetFeeError.UnknownError)

        val estimation = try {
            val wrappedCallData = buildYieldSwapCallData(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                txTo = transaction.txTo,
                dexCallData = transaction.txData,
                amount = transaction.fromAmount.value,
                spenderAddress = spenderAddress,
            )
            val extras = createTransactionExtrasUseCase(
                callData = wrappedCallData,
                network = network,
            ).getOrNull() ?: raise(GetFeeError.UnknownError)

            val transactionData = TransactionData.Uncompiled(
                amount = createNativeAmountForDex("0", network),
                destinationAddress = yieldModuleAddress,
                fee = null,
                sourceAddress = walletAddress,
                extras = extras,
            )
            getFeeUseCase(
                transactionData = transactionData,
                network = network,
                userWallet = fromSwapCurrencyStatus.userWallet,
            )
        } catch (_: YieldModuleUpgradeUnavailableException) {
            raise(GetFeeError.UnknownError)
        } catch (_: YieldModuleVersionIndeterminateException) {
            raise(GetFeeError.UnknownError)
        } catch (_: IllegalStateException) {
            null
        }

        // Raised outside the try: a raise is a CancellationException, which the IllegalStateException catch swallows
        val rawFee = estimation?.getOrElse { error ->
            if (error.isExecutionReverted()) raise(error)
            null
        }

        if (rawFee == null) {
            val gasLimit = transaction.gas ?: raise(GetFeeError.UnknownError)
            return@either ethSpecificFeeFallback(fromSwapCurrencyStatus, gasLimit).bind()
        }

        val patched = patchEthGasLimitForYieldSwap(rawFee)
        DexFeeResult(
            transactionFee = TransactionFeeResult.Loaded(patched),
            otherNativeFee = BigDecimal.ZERO,
            gas = transaction.gas,
        )
    }

    /**
     * Wraps a DEX call data into a yield-supply swap call data, ready to be sent through the
     * user's yield module. Shared with [SwapInteractorImpl.createYieldSwapDexTransaction], which
     * is why this helper is exposed at the calculator level rather than kept private.
     */
    suspend fun buildYieldSwapCallData(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        txTo: String,
        dexCallData: String,
        amount: BigDecimal,
        spenderAddress: String,
    ): SmartContractCallData {
        val fromCurrency = fromSwapCurrencyStatus.currency as CryptoCurrency.Token
        val amountInWei = amount.movePointRight(fromCurrency.decimals).toBigInteger()
        val dexCallDataBytes = dexCallData.removePrefix("0x").hexToBytes()
        val swapCallData = EthereumYieldSupplySwapCallData(
            tokenIn = fromCurrency.contractAddress,
            amountIn = amountInWei,
            target = txTo,
            spender = spenderAddress,
            swapData = dexCallDataBytes,
        )
        return wrapYieldSwapCallDataWithUpgradeUseCase(
            userWalletId = fromSwapCurrencyStatus.userWalletId,
            network = fromCurrency.network,
            callData = swapCallData,
        )
    }

    private suspend fun ethSpecificFeeFallback(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        gasLimit: BigInteger,
    ): Either<GetFeeError, DexFeeResult> = either {
        val fee = getEthSpecificFeeUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            cryptoCurrency = fromSwapCurrencyStatus.currency,
            gasLimit = gasLimit,
        ).getOrNull() ?: raise(GetFeeError.UnknownError)
        val patched = patchEthGasLimitForYieldSwap(fee)
        DexFeeResult(
            transactionFee = TransactionFeeResult.Loaded(patched),
            otherNativeFee = BigDecimal.ZERO,
            gas = gasLimit,
        )
    }

    @Suppress("LongMethod")
    private suspend fun getFeeDataForDexSwap(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        selectedToken: CryptoCurrencyStatus?,
        permissionState: PermissionDataState,
    ): Either<GetFeeError, TransactionFeeResult> = either {
        catch(
            block = {
                val nativeBalance = walletManagersFacade.getNativeTokenBalance(
                    userWalletId = fromSwapCurrencyStatus.userWalletId,
                    networkId = fromSwapCurrencyStatus.currency.network.rawId,
                    derivationPath = fromSwapCurrencyStatus.currency.network.derivationPath.value,
                )

                val txAmountValue = transaction.txValue ?: error("unable to get txValue")
                val amountToSend = if (permissionState is PermissionDataState.PermissionSettings) {
                    transaction.fromAmount.value.convertToSdkAmount(fromSwapCurrencyStatus.status)
                } else {
                    createNativeAmountForDex(txAmountValue, fromSwapCurrencyStatus.currency.network)
                }

                // transaction.txValue is always native coin
                if (fromSwapCurrencyStatus.currency is CryptoCurrency.Coin && nativeBalance < amountToSend.value) {
                    error("It's impossible to calculate fee for nativeBalance.value < amountToSend.value")
                }

                val extras = createTransactionExtrasUseCase(
                    data = transaction.txData,
                    network = fromSwapCurrencyStatus.currency.network,
                ).getOrNull() ?: error("unable to create extras")

                val transactionData = TransactionData.Uncompiled(
                    amount = amountToSend,
                    destinationAddress = transaction.txTo,
                    fee = null,
                    sourceAddress = transaction.txFrom,
                    extras = extras,
                )
                if (selectedToken != null && selectedToken.currency is CryptoCurrency.Token) {
                    getFeeForTokenUseCase(
                        transactionData = transactionData,
                        token = selectedToken.currency,
                        userWallet = fromSwapCurrencyStatus.userWallet,
                    ).fold(
                        // The token branch normally yields LoadedExtended, but when the use case fails
                        // we mirror the exception path and fall back to the eth-specific Loaded fee.
                        ifLeft = { left -> ethSpecificFeeFallbackOrRaise(fromSwapCurrencyStatus, transaction, left) },
                        ifRight = { feeExtended -> TransactionFeeResult.LoadedExtended(feeExtended) },
                    )
                } else {
                    val isSimulateEstimation = permissionState is PermissionDataState.PermissionSettings
                    getFeeUseCase(
                        transactionData = transactionData,
                        network = fromSwapCurrencyStatus.currency.network,
                        userWallet = fromSwapCurrencyStatus.userWallet,
                        spenderAddress = (permissionState as? PermissionDataState.PermissionSettings)?.spenderAddress,
                        isSimulateEstimation = isSimulateEstimation,
                    ).fold(
                        ifLeft = { left -> ethSpecificFeeFallbackOrRaise(fromSwapCurrencyStatus, transaction, left) },
                        ifRight = { fee -> TransactionFeeResult.Loaded(fee) },
                    )
                }
            },
            catch = { error ->
                ethSpecificFeeFallbackOrRaise(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    transaction = transaction,
                    // gas may be null — surface DataError so the provider becomes a SwapError.
                    gasNullError = GetFeeError.DataError(error),
                )
            },
        )
    }

    /**
     * Eth-specific fee fallback shared by the inner `catch`'s exception branch and the
     * `Either.Left` branches of [getFeeForTokenUseCase]/[getFeeUseCase] in [getFeeDataForDexSwap].
     *
     * When [ExpressTransactionModel.DEX.gas] is `null` there is no gas limit to feed
     * [GetEthSpecificFeeUseCase], so [gasNullError] is raised instead. For the exception path
     * [gasNullError] wraps the thrown [Throwable] as [GetFeeError.DataError]; for the
     * `Either.Left` path it is the original left [GetFeeError].
     *
     * The fallback is skipped and [gasNullError] raised as-is for [GetFeeError.EstimateOverrideError]
     * and for an on-chain revert (see [isExecutionReverted]) — both mean the transaction would fail.
     *
     * Always returns a [TransactionFeeResult.Loaded] (never `LoadedExtended`), matching the
     * legacy exception-catch behaviour.
     */
    private suspend fun Raise<GetFeeError>.ethSpecificFeeFallbackOrRaise(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transaction: ExpressTransactionModel.DEX,
        gasNullError: GetFeeError,
    ): TransactionFeeResult {
        if (gasNullError is GetFeeError.EstimateOverrideError || gasNullError.isExecutionReverted()) {
            raise(gasNullError)
        }

        val gasLimit = transaction.gas ?: raise(gasNullError)
        val fee = getEthSpecificFeeUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            cryptoCurrency = fromSwapCurrencyStatus.currency,
            gasLimit = gasLimit,
        ).bind()
        return TransactionFeeResult.Loaded(fee)
    }

    /**
     * A revert means the route itself fails on-chain, so pricing it from the Express gas limit would offer a
     * fee for a transaction that cannot succeed.
     */
    private fun GetFeeError.isExecutionReverted(): Boolean {
        val sdkError = (this as? GetFeeError.DataError)?.cause
        val unwrapped = (sdkError as? BlockchainSdkError.WrappedThrowable)?.cause ?: sdkError
        return unwrapped is BlockchainSdkError.Ethereum.ExecutionReverted
    }

    private suspend fun Raise<GetFeeError>.getFeeDataForSolanaDexSwap(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        transactionBytes: ByteArray,
    ): TransactionFee {
        val transactionData = TransactionData.Compiled(
            value = TransactionData.Compiled.Data.Bytes(transactionBytes),
        )

        return getFeeUseCase(
            transactionData = transactionData,
            network = fromSwapCurrencyStatus.currency.network,
            userWallet = fromSwapCurrencyStatus.userWallet,
        ).bind()
    }

    private fun createNativeAmountForDex(txValueAmount: String, network: Network): Amount {
        val nativeDecimals = Blockchain.fromNetworkId(network.rawId)?.decimals()
            ?: error("Blockchain not found")
        val decimalValue = txValueAmount.toBigDecimalOrNull()?.movePointLeft(nativeDecimals)
            ?: error("txValue parse error")
        return Amount(
            currencySymbol = network.currencySymbol,
            value = decimalValue,
            decimals = nativeDecimals,
        )
    }

    // TODO create usecase [REDACTED_TASK_KEY] (parity with SwapInteractorImpl.getFormattedHash)
    private fun getFormattedHash(hash: ByteArray): ByteArray {
        return try {
            SolanaTransactionHelper.removeSignaturesPlaceholders(hash)
        } catch (e: Exception) {
            TangemLogger.e("Failed to format the hash: ${e.message.orEmpty()}", e)
            hash
        }
    }

    private companion object {
        val REAPPROVAL_SWAP_COMPENSATION_FACTOR = BigDecimal("1.1")
    }
}