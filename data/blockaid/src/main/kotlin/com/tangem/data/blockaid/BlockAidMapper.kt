package com.tangem.data.blockaid

import com.domain.blockaid.models.dapp.CheckDAppResult
import com.domain.blockaid.models.transaction.*
import com.domain.blockaid.models.transaction.simultation.AmountInfo
import com.domain.blockaid.models.transaction.simultation.ApproveInfo
import com.domain.blockaid.models.transaction.simultation.SimulationData
import com.domain.blockaid.models.transaction.simultation.TokenInfo
import com.tangem.blockchain.extensions.hexToBigInteger
import com.tangem.store.datasource.blockaid.models.request.EvmTransactionScanRequest
import com.tangem.store.datasource.blockaid.models.request.RpcData
import com.tangem.store.datasource.blockaid.models.request.SolanaTransactionScanRequest
import com.tangem.store.datasource.blockaid.models.response.*
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.math.BigInteger

private const val SUCCESS_STATUS = "Success"
private const val DOMAIN_CHECKED_STATUS = "hit"
private const val VALIDATION_SAFE_STATUS = "Benign"
private const val VALIDATION_WARNING_STATUS = "Warning"
private const val VALIDATION_MALICIOUS_STATUS = "Malicious"

private const val SOL_ASSET_SYMBOL = "SOL"

private val UINT256_MAX = BigInteger.valueOf(2).pow(256) - BigInteger.ONE

internal object BlockAidMapper {

    fun mapToDomain(from: DomainScanResponse): CheckDAppResult {
        return when {
            from.status != DOMAIN_CHECKED_STATUS -> CheckDAppResult.FAILED_TO_VERIFY
            from.isMalicious == true -> CheckDAppResult.UNSAFE
            else -> CheckDAppResult.SAFE
        }
    }

    fun mapToDomain(from: SolanaTransactionResponse): CheckTransactionResult {
        val validation = when (from.result.validation.resultType) {
            VALIDATION_SAFE_STATUS -> ValidationResult.SAFE
            VALIDATION_WARNING_STATUS -> ValidationResult.WARNING
            VALIDATION_MALICIOUS_STATUS -> ValidationResult.UNSAFE
            else -> ValidationResult.FAILED_TO_VALIDATE
        }
        val simulationResponse = from.result.simulation
        val simulation = if (simulationResponse == null) {
            SimulationResult.FailedToSimulate
        } else {
            mapToSolanaAssetsDiffs(simulationResponse.accountSummary.accountAssetsDiff)
        }
        return CheckTransactionResult(
            validation = validation,
            description = from.result.validation.description,
            simulation = simulation,
            classification = from.result.validation.classification,
        )
    }

    fun mapToDomain(from: TransactionScanResponse): CheckTransactionResult {
        return CheckTransactionResult(
            validation = when {
                from.validation.status != SUCCESS_STATUS -> ValidationResult.FAILED_TO_VALIDATE
                from.validation.resultType == VALIDATION_SAFE_STATUS -> ValidationResult.SAFE
                from.validation.resultType == VALIDATION_WARNING_STATUS -> ValidationResult.WARNING
                else -> ValidationResult.UNSAFE
            },
            simulation = from.simulation
                ?.takeIf { simulation -> simulation.status == SUCCESS_STATUS }
                ?.accountSummary
                ?.let(::mapSimulationSuccessResult)
                ?: SimulationResult.FailedToSimulate,
            description = from.validation.description,
            classification = from.validation.classification,
        )
    }

    private fun TransactionData.toMetadata(): TransactionMetadata {
        return domainUrl?.let { TransactionMetadata(domain = it) } ?: TransactionMetadata(isNonDapp = true)
    }

    fun mapToEvmRequest(from: TransactionData): EvmTransactionScanRequest {
        return EvmTransactionScanRequest(
            chain = from.chain.lowercase(),
            accountAddress = from.accountAddress,
            method = from.method,
            data = RpcData(
                method = from.method,
                params = parseParams((from.params as TransactionParams.Evm).params),
            ),
            metadata = from.toMetadata(),
        )
    }

    /**
     * Passes the raw JSON-RPC params through unchanged in shape. For `eth_sendTransaction` this is a
     * single tx object; for `eth_signTypedData_v4` / `personal_sign` / `eth_sign` it is a mixed array
     * (e.g. `[address, typedData]`). The previous implementation assumed every element was a tx object
     * and threw for message-signing methods, which made BlockAid always fail to validate them.
     */
    private fun parseParams(rawParams: String): List<Any> {
        val parsed = JSONTokener(rawParams).nextValue()
        return (parsed as? JSONArray)?.toPlainList().orEmpty()
    }

    private fun JSONArray.toPlainList(): List<Any> = (0 until length()).map { index -> get(index).toPlainValue() }

    private fun JSONObject.toPlainMap(): Map<String, Any> =
        keys().asSequence().associateWith { key -> get(key).toPlainValue() }

    private fun Any?.toPlainValue(): Any = when (val value = this) {
        is JSONObject -> value.toPlainMap()
        is JSONArray -> value.toPlainList()
        null, JSONObject.NULL -> ""
        else -> value // preserve String / Number / Boolean as-is so JSON types are not altered
    }

    fun mapToSolanaRequest(from: TransactionData): SolanaTransactionScanRequest {
        return SolanaTransactionScanRequest(
            blockchain = from.chain.lowercase(),
            accountAddress = from.accountAddress,
            metadata = from.toMetadata(),
            method = from.method,
            transactions = (from.params as TransactionParams.Solana).transactions,
        )
    }

    private fun mapSimulationSuccessResult(from: AccountSummaryResponse): SimulationResult {
        val approvals = mapApprovals(from.exposures.orEmpty())
        val transfers = mapTransfers(from.assetsDiffs.orEmpty())
        val data = when {
            approvals.isNotEmpty() -> SimulationData.Approve(
                items = approvals,
                send = transfers.send,
                receive = transfers.receive,
            )
            transfers.send.isNotEmpty() || transfers.receive.isNotEmpty() -> transfers
            else -> SimulationData.NoWalletChangesDetected
        }
        return SimulationResult.Success(data)
    }

    private fun mapToSolanaAssetsDiffs(assetsDiffs: List<SolanaTransactionAssetDiff>): SimulationResult {
        val sendInfo = assetsDiffs.mapNotNull { assetDiff ->
            val outTransfer = assetDiff.outTransfer ?: return@mapNotNull null
            val amount = outTransfer.amount?.toBigDecimalOrNull() ?: return@mapNotNull null
            AmountInfo.FungibleTokens(
                amount = amount,
                token = TokenInfo(
                    chainId = null,
                    logoUrl = assetDiff.asset.logoUrl,
                    symbol = assetDiff.asset.assetSymbol(),
                    decimals = assetDiff.asset.decimals ?: 0,
                ),
            )
        }
        val receiveInfo = assetsDiffs.mapNotNull { assetDiff ->
            val inTransfer = assetDiff.inTransfer ?: return@mapNotNull null
            val amount = inTransfer.amount?.toBigDecimalOrNull() ?: return@mapNotNull null
            AmountInfo.FungibleTokens(
                amount = amount,
                token = TokenInfo(
                    chainId = null,
                    logoUrl = assetDiff.asset.logoUrl,
                    symbol = assetDiff.asset.assetSymbol(),
                    decimals = assetDiff.asset.decimals ?: 0,
                ),
            )
        }

        return if (sendInfo.isNotEmpty() || receiveInfo.isNotEmpty()) {
            SimulationResult.Success(SimulationData.SendAndReceive(send = sendInfo, receive = receiveInfo))
        } else {
            SimulationResult.Success(SimulationData.NoWalletChangesDetected)
        }
    }

    private fun SolanaTransactionAsset.assetSymbol(): String {
        return if (type?.lowercase().equals(SOL_ASSET_SYMBOL, ignoreCase = true)) {
            symbol ?: SOL_ASSET_SYMBOL
        } else {
            symbol.orEmpty()
        }
    }

    private fun mapApprovals(exposures: List<Exposure>): List<ApproveInfo> {
        return exposures.flatMap { exposure ->
            if (exposure.assetType.isNFT()) {
                listOf(mapApproveNftTransaction(exposure))
            } else {
                mapTransaction(exposure)
            }
        }
    }

    private fun mapTransaction(exposure: Exposure): List<ApproveInfo.Amount> {
        val tokenInfo = TokenInfo(
            chainId = exposure.asset.chainId,
            logoUrl = exposure.asset.logoUrl,
            symbol = exposure.asset.symbol.orEmpty(),
            decimals = exposure.asset.decimals ?: 0,
        )
        return exposure.spenders.flatMap { (_, spender) ->
            val rawApproval = spender.approval?.hexToBigInteger()
            val isUnlimited = spender.isApprovedForAll == true || rawApproval == UINT256_MAX
            // Exposure is the balance currently at risk, not the allowance, so it's only a fallback
            val approval = rawApproval?.toBigDecimal()?.movePointLeft(tokenInfo.decimals)
            spender.exposure.map { detail ->
                ApproveInfo.Amount(
                    approvedAmount = approval ?: detail.value?.toBigDecimalOrNull() ?: 1.toBigDecimal(),
                    isUnlimited = isUnlimited,
                    tokenInfo = tokenInfo,
                )
            }
        }
    }

    private fun mapApproveNftTransaction(exposure: Exposure): ApproveInfo.NonFungibleToken {
        return ApproveInfo.NonFungibleToken(
            name = exposure.asset.name.orEmpty(),
            logoUrl = exposure.spenders.values.firstOrNull()
                ?.exposure?.firstOrNull()?.logoUrl ?: exposure.asset.logoUrl,
        )
    }

    private fun mapTransfers(assetDiffs: List<AssetDiff>): SimulationData.SendAndReceive {
        val sendInfo = arrayListOf<AmountInfo>()
        val receiveInfo = arrayListOf<AmountInfo>()

        assetDiffs.forEach { diff ->
            val token = TokenInfo(
                chainId = diff.asset.chainId,
                logoUrl = diff.asset.logoUrl,
                symbol = diff.asset.symbol.orEmpty(),
                decimals = diff.asset.decimals ?: 0,
            )
            diff.outTransfer.orEmpty().forEach { transfer ->
                if (diff.assetType.isNFT()) {
                    sendInfo.add(
                        AmountInfo.NonFungibleTokens(
                            name = diff.asset.name.orEmpty(),
                            logoUrl = token.logoUrl,
                        ),
                    )
                } else {
                    transfer.value?.toBigDecimalOrNull()?.let { amount ->
                        sendInfo.add(AmountInfo.FungibleTokens(amount = amount, token = token))
                    }
                }
            }
            diff.inTransfer.orEmpty().forEach { transfer ->
                if (diff.assetType.isNFT()) {
                    receiveInfo.add(
                        AmountInfo.NonFungibleTokens(
                            name = diff.asset.name.orEmpty(),
                            logoUrl = token.logoUrl,
                        ),
                    )
                } else {
                    transfer.value?.toBigDecimalOrNull()?.let { amount ->
                        receiveInfo.add(AmountInfo.FungibleTokens(amount = amount, token = token))
                    }
                }
            }
        }

        return SimulationData.SendAndReceive(send = sendInfo, receive = receiveInfo)
    }

    private fun String.isNFT(): Boolean {
        return this.lowercase() == "erc721" || this.lowercase() == "erc1155" || this.lowercase() == "nft"
    }
}