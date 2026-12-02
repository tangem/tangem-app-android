package com.tangem.data.walletmanager.utils

import com.tangem.blockchain.blockchains.ethereum.tokenmethods.ApprovalERC20TokenCallData
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.blockchain.blockchains.tron.tokenmethods.TronApprovalTokenCallData
import com.tangem.blockchain.blockchains.tron.tokenmethods.TronTransferTokenCallData
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.extensions.formatHex
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.TransactionType
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyEnterCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyExitCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyInitTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyReactivateTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyUpgradeToAndCallCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyWithdrawNativeCallData
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.common.extensions.hexToBytes
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkAmount
import com.tangem.domain.models.network.SdkAmountType
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.usecase.GetCachedTokenInfoUseCase
import com.tangem.domain.walletmanager.model.SmartContractMethod
import com.tangem.utils.converter.Converter
import com.tangem.utils.extensions.isZero
import java.math.BigDecimal

internal class SdkTransactionTypeConverter(
    smartContractMethods: Map<String, SmartContractMethod>,
    private val yieldSupplyAddresses: Set<String>,
    gaslessFeeAddresses: Set<String>,
    jointRefundReceiver: String? = null,
    private val currency: CryptoCurrency,
    private val networkTokens: Set<CryptoCurrency.Token> = emptySet(),
    private val getCachedTokenInfoUseCase: GetCachedTokenInfoUseCase,
    safeAddress: String? = null,
) : Converter<TransactionHistoryItem, TxInfo.TransactionType> {

    private val safeExecutionDecoder = SafeExecutionTypeDecoder(
        currency = currency,
        networkTokens = networkTokens,
        safeAddress = safeAddress,
        jointRefundReceiver = jointRefundReceiver,
    )

    /** The SDK reports a selector prefixed or bare depending on the source; the asset is keyed prefixed. */
    private val smartContractMethods: Map<String, SmartContractMethod> =
        smartContractMethods.mapKeys { (selector, _) -> selector.toSelectorKey() }

    private val gaslessFeeAddressesLowercase: Set<String> = gaslessFeeAddresses.map { it.lowercase() }.toSet()

    private val isTron: Boolean by lazy {
        val blockchain = currency.network.toBlockchain()
        blockchain == Blockchain.Tron || blockchain == Blockchain.TronTestnet
    }

    override fun convert(value: TransactionHistoryItem): TxInfo.TransactionType {
        safeExecutionDecoder.refund(value)?.let { return it }

        return when (val type = value.type) {
            is TransactionType.ContractMethod -> getTypeForContractMethod(type, value)
            is TransactionType.ContractMethodName -> {
                getTransactionType(
                    methodName = type.name,
                    callData = type.callData,
                    historyItem = value,
                )
            }
            is TransactionType.Transfer -> getTypeForTransfer(value)
            is TransactionType.SolanaStakingTransactionType.Stake -> {
                TxInfo.TransactionType.Staking.Stake
            }
            is TransactionType.SolanaStakingTransactionType.Unstake -> {
                TxInfo.TransactionType.Staking.Unstake
            }
            is TransactionType.SolanaStakingTransactionType.Withdraw -> {
                TxInfo.TransactionType.Staking.Withdraw
            }
            is TransactionType.TronStakingTransactionType.FreezeBalanceV2Contract -> {
                TxInfo.TransactionType.Staking.Stake
            }
            is TransactionType.TronStakingTransactionType.UnfreezeBalanceV2Contract -> {
                TxInfo.TransactionType.Staking.Unstake
            }
            is TransactionType.TronStakingTransactionType.VoteWitnessContract -> {
                TxInfo.TransactionType.Staking.Vote(type.validatorAddress)
            }
            is TransactionType.TronStakingTransactionType.WithdrawBalanceContract -> {
                TxInfo.TransactionType.Staking.ClaimRewards
            }
            is TransactionType.TronStakingTransactionType.WithdrawExpireUnfreezeContract -> {
                TxInfo.TransactionType.Staking.Withdraw
            }
            is TransactionType.AccountActivation -> TxInfo.TransactionType.AccountActivation
        }
    }

    private fun getTypeForContractMethod(
        type: TransactionType.ContractMethod,
        historyItem: TransactionHistoryItem,
    ): TxInfo.TransactionType {
        val yieldModuleCallData = type.callData?.let(::decodeYieldModuleCallInsideUpgrade)
        val selector = yieldModuleCallData?.methodId ?: type.id
        return getTransactionType(
            methodName = smartContractMethods[selector.toSelectorKey()]?.name,
            callData = yieldModuleCallData?.dataHex ?: type.callData,
            historyItem = historyItem,
        )
    }

    private fun decodeYieldModuleCallInsideUpgrade(callData: String): SmartContractCallData? {
        val innerCallData = EthereumYieldSupplyUpgradeToAndCallCallData.decode(callData)?.innerCallData
        return innerCallData?.takeIf { smartContractMethods[it.methodId.toSelectorKey()]?.info == YIELD_MODULE_INFO }
    }

    @Suppress("CyclomaticComplexMethod")
    private fun getTransactionType(
        methodName: String?,
        callData: String?,
        historyItem: TransactionHistoryItem,
    ): TxInfo.TransactionType {
        val destination = historyItem.destinationType
        val source = historyItem.sourceType
        var result = when (methodName) {
            "transfer" -> decodeTokenTransfer(callData, destination) ?: TxInfo.TransactionType.Transfer
            "approve" -> decodeApprove(callData, destination)
            "swap" -> TxInfo.TransactionType.Swap
            "buyVoucher",
            "buyVoucherPOL",
            "delegate",
            "pooledStake",
            -> TxInfo.TransactionType.Staking.Stake
            "sellVoucher_new",
            "sellVoucher_newPOL",
            "undelegate",
            "pooledUnstake",
            -> TxInfo.TransactionType.Staking.Unstake
            "unstakeClaimTokens_new",
            "unstakeClaimTokens_newPOL",
            "claim",
            -> TxInfo.TransactionType.Staking.Withdraw
            "withdrawRewards",
            "withdrawRewardsPOL",
            -> TxInfo.TransactionType.Staking.ClaimRewards
            "redelegate" -> TxInfo.TransactionType.Staking.Restake
            "yieldSend" -> decodeYieldSend(source)
            "enterProtocolByOwner" -> callData?.let { data ->
                TxInfo.TransactionType.YieldSupply.Enter(
                    EthereumYieldSupplyEnterCallData.decode(data)?.tokenContractAddress.orEmpty(),
                )
            }
            "withdrawAndDeactivate" -> callData?.let { data ->
                TxInfo.TransactionType.YieldSupply.Exit(
                    EthereumYieldSupplyExitCallData.decode(data)?.tokenContractAddress.orEmpty(),
                )
            }
            "deployYieldModule" -> TxInfo.TransactionType.YieldSupply.DeployContract(
                (destination as? TransactionHistoryItem.DestinationType.Single)?.addressType?.address.orEmpty(),
            )
            "initYieldToken" -> callData?.let { data ->
                TxInfo.TransactionType.YieldSupply.InitializeToken(
                    EthereumYieldSupplyInitTokenCallData.decode(data)?.tokenContractAddress.orEmpty(),
                )
            }
            "reactivateToken" -> callData?.let { data ->
                TxInfo.TransactionType.YieldSupply.ReactivateToken(
                    EthereumYieldSupplyReactivateTokenCallData.decode(data)?.tokenContractAddress.orEmpty(),
                )
            }
            "supplyTopUp" -> TxInfo.TransactionType.YieldSupply.Topup
            "claimMerklRewardsOwner",
            "claimMerklRewards",
            -> TxInfo.TransactionType.IncentiveClaim
            "gaslessTransaction" -> getTypeForGaslessMethod(destination, source, methodName)
            "execTransaction",
            "aggregate3",
            -> safeExecutionDecoder.decode(callData = callData, item = historyItem)
            else -> decodeLending(methodName, callData) ?: fallbackOperation(methodName)
        } ?: fallbackOperation(methodName)

        // A call decoded into a protocol interaction (yield supply for now, other protocols may join) describes what
        // the token did. In the coin's own history the same call moved nothing and cost only the fee, so it drops
        // back to a plain operation — which the history then renders as a network-fee row, still carrying the type it
        // gave up so that row can name what the fee was paid for.
        val protocolCall = result as? TxInfo.TransactionType.YieldSupply
        val isCoinFeeOnly = currency is CryptoCurrency.Coin &&
            historyItem.amount.value?.isZero() == true &&
            protocolCall != null
        if (isCoinFeeOnly) {
            result = fallbackOperation(methodName, recognized = protocolCall)
        }
        return result
    }

    private fun decodeLending(methodName: String?, callData: String?): TxInfo.TransactionType.Lending? =
        when (methodName) {
            "enterProtocolByOwnerWithNative" -> TxInfo.TransactionType.Lending.Deposit
            "withdrawNative" -> TxInfo.TransactionType.Lending.Withdraw(
                isEntire = false,
                requestedAmount = decodeWithdrawNative(callData),
            )
            "withdrawAndDeactivateNative" -> TxInfo.TransactionType.Lending.Withdraw(
                isEntire = true,
                requestedAmount = null,
            )
            else -> null
        }

    private fun decodeWithdrawNative(callData: String?): BigDecimal? = callData
        ?.let { data -> EthereumYieldSupplyWithdrawNativeCallData.decode(data, currency.network.toBlockchain()) }
        ?.amount
        ?.value

    private fun fallbackOperation(
        methodName: String?,
        recognized: TxInfo.TransactionType? = null,
    ): TxInfo.TransactionType {
        return if (methodName == null) {
            TxInfo.TransactionType.UnknownOperation
        } else {
            TxInfo.TransactionType.Operation(
                name = methodName.replaceFirstChar { it.titlecase() },
                recognized = recognized,
            )
        }
    }

    private fun decodeYieldSend(source: TransactionHistoryItem.SourceType): TxInfo.TransactionType.YieldSupply.Send {
        val sourceAddresses = when (source) {
            is TransactionHistoryItem.SourceType.Multiple -> source.addresses.map { it.lowercase() }.toSet()
            is TransactionHistoryItem.SourceType.Single -> setOf(source.address.lowercase())
        }

        val isYieldSupplyWithdraw =
            yieldSupplyAddresses.intersect(sourceAddresses).isNotEmpty()

        return TxInfo.TransactionType.YieldSupply.Send(
            isYieldSupplyWithdraw = isYieldSupplyWithdraw,
        )
    }

    private fun decodeApprove(
        callData: String?,
        destination: TransactionHistoryItem.DestinationType,
    ): TxInfo.TransactionType.Approve? {
        val data = callData ?: return null
        val (spender, rawAllowance) = data.decodeApprovalCallData() ?: return null

        return TxInfo.TransactionType.Approve(
            amount = toAllowance(rawAllowance = rawAllowance, destination = destination),
            address = spender,
        )
    }

    /** Tron encodes the spender as its own 21-byte address, where an EVM chain pads a 20-byte one. */
    private fun String.decodeApprovalCallData(): Pair<String, BigDecimal?>? = if (isTron) {
        TronApprovalTokenCallData(this)?.let { it.spenderAddress to it.amount?.value }
    } else {
        ApprovalERC20TokenCallData(hexToBytes())?.let { it.spenderAddress to it.amount?.value }
    }

    /**
     * A token transfer reaches the coin history only because the wallet paid the gas for it, so it is reported as the
     * fee it cost. In the token's own history the same transaction *is* the transfer and stays one (`null` here).
     */
    private fun decodeTokenTransfer(
        callData: String?,
        destination: TransactionHistoryItem.DestinationType,
    ): TxInfo.TransactionType.NetworkFee? {
        if (currency !is CryptoCurrency.Coin) return null
        val data = callData ?: return null
        val (recipient, rawAmount) = data.decodeTransferCallData() ?: return null

        return TxInfo.TransactionType.NetworkFee(
            amount = destination.resolveToken()?.toSdkAmount(rawValue = rawAmount),
            address = recipient,
        )
    }

    /** Tron encodes the recipient as its own 21-byte address, where an EVM chain pads a 20-byte one. */
    private fun String.decodeTransferCallData(): Pair<String, BigDecimal?>? = if (isTron) {
        TronTransferTokenCallData(this)?.let { it.destination to it.amount.value }
    } else {
        TransferERC20TokenCallData(this)?.let { it.destination to it.amount.value }
    }

    /**
     * The SDK decodes the allowance raw, in the token's smallest units (`null` for an unlimited one), and knows
     * nothing about the token itself. The viewed [currency] is the fallback for a token the wallet does not track.
     */
    private fun toAllowance(rawAllowance: BigDecimal?, destination: TransactionHistoryItem.DestinationType): SdkAmount {
        val token = destination.resolveToken() ?: return SdkAmount(
            currencySymbol = currency.symbol,
            value = rawAllowance?.movePointLeft(currency.decimals),
            decimals = currency.decimals,
            type = when (currency) {
                is CryptoCurrency.Coin -> SdkAmountType.Coin
                is CryptoCurrency.Token -> SdkAmountType.Token(
                    contractAddress = currency.contractAddress,
                    id = currency.id.rawCurrencyId?.value,
                )
            },
        )
        return token.toSdkAmount(rawValue = rawAllowance)
    }

    /** A token call is sent to the token's own contract, so the destination identifies it among [networkTokens]. */
    private fun TransactionHistoryItem.DestinationType.resolveToken(): CryptoCurrency.Token? {
        val contractAddress = (this as? TransactionHistoryItem.DestinationType.Single)?.addressType?.address
            ?: return null
        val result = networkTokens.find { it.contractAddress.equals(contractAddress, ignoreCase = true) }
        if (result == null) {
            val tokenId = ExpressAsset.ID(
                networkId = currency.network.rawId,
                contractAddress = contractAddress,
            )
            getCachedTokenInfoUseCase.fetchMissing(setOf(tokenId))
        }
        return result
    }

    private fun String.toSelectorKey(): String = lowercase().formatHex()

    /**
     * A gasless transfer on Tron pays for itself with a second transfer of the same token, sent to the fee collector
     * in a transaction of its own — nothing but the recipient tells the two apart. EVM needs no such guess: there both
     * legs are one `gaslessTransaction` call and reach [getTypeForGaslessMethod], which matches the method as well as
     * the address. A lone address match is the weaker signal, and [gaslessFeeAddresses] spans every network, so it is
     * trusted only where it is all there is: a Tron transfer of the token the fee was paid in.
     */
    private fun getTypeForTransfer(historyItem: TransactionHistoryItem): TxInfo.TransactionType {
        if (!isTron || currency !is CryptoCurrency.Token) return TxInfo.TransactionType.Transfer

        val destination = historyItem.destinationType as? TransactionHistoryItem.DestinationType.Single
            ?: return TxInfo.TransactionType.Transfer

        val isFeeTransfer = historyItem.isOutgoing &&
            gaslessFeeAddressesLowercase.contains(destination.addressType.address.lowercase())

        return if (isFeeTransfer) TxInfo.TransactionType.GaslessFee else TxInfo.TransactionType.Transfer
    }

    private fun getTypeForGaslessMethod(
        destination: TransactionHistoryItem.DestinationType,
        source: TransactionHistoryItem.SourceType,
        methodName: String,
    ): TxInfo.TransactionType {
        return when {
            destination is TransactionHistoryItem.DestinationType.Single &&
                gaslessFeeAddressesLowercase.contains(destination.addressType.address.lowercase())
            -> TxInfo.TransactionType.GaslessFee
            source is TransactionHistoryItem.SourceType.Single &&
                yieldSupplyAddresses.contains(source.address.lowercase())
            -> TxInfo.TransactionType.YieldSupply.Send(isYieldSupplyWithdraw = true)

            currency is CryptoCurrency.Token &&
                destination is TransactionHistoryItem.DestinationType.Single
            -> TxInfo.TransactionType.Transfer

            else -> fallbackOperation(methodName)
        }
    }

    private companion object {
        const val YIELD_MODULE_INFO = "yieldModule"
    }
}

/** A withdrawal call carries no value of its own: what it moves is the amount it asked for, when that is known */
internal fun TxInfo.TransactionType.movedAmount(reported: BigDecimal?): BigDecimal? =
    (this as? TxInfo.TransactionType.Lending.Withdraw)?.requestedAmount ?: reported