package com.tangem.data.jointaccount.safe

import com.tangem.blockchain.blockchains.ethereum.EthereumUtils.isNotZeroAddress
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.ApprovalERC20TokenCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.HEX_PREFIX
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.extensions.formatHex
import com.tangem.blockchain.extensions.isValidHex
import com.tangem.blockchain.yieldsupply.providers.ethereum.factory.EthereumYieldSupplyDeployCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyExitCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyInitTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyReactivateTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplySendCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyWithdrawCallData
import com.tangem.common.extensions.hexToBytes
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent.Activation
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.utils.logging.TangemLogger
import java.math.BigInteger
import javax.inject.Inject

/**
 * Every call is the blockchain SDK's call data in both directions; amounts cross that boundary raw, over
 * [Blockchain.Unknown], as in [DefaultJointTransferPayloadCodec].
 */
internal class DefaultJointYieldPayloadCodec @Inject constructor() : JointYieldPayloadCodec {

    override fun encode(intent: JointYieldIntent): List<SafeInnerCall>? = when (intent) {
        is JointYieldIntent.Enable -> intent.enablingCalls()
        is JointYieldIntent.Disable -> call(
            to = intent.moduleAddress,
            callData = EthereumYieldSupplyExitCallData(tokenContractAddress = intent.tokenContract),
        )?.let(::listOf)
        is JointYieldIntent.Approve -> intent.approvalCall()?.let(::listOf)
        is JointYieldIntent.Send -> intent.sendCall()?.let(::listOf)
        is JointYieldIntent.Withdraw -> intent.withdrawCall()?.let(::listOf)
    }

    /**
     * The SDK reads `initYieldToken`, `reactivateToken`, `withdrawAndDeactivate` and `approve` leniently — bytes
     * after the arguments and a dirty address word pass. So a reading counts only when encoding it gives the very
     * same calls back, which also ties the approval to the token and the module of the first call.
     */
    override fun decode(calls: List<SafeInnerCall>): JointYieldIntent? {
        val normalizedCalls = calls.map { call -> call.copy(to = call.to.lowercase(), data = call.data.lowercase()) }
        val intent = when (normalizedCalls.size) {
            1 -> readSingleCall(call = normalizedCalls.first())
            2 -> readEnabling(activation = normalizedCalls.first(), approval = normalizedCalls.last())
            else -> null
        }

        return intent?.takeIf { encode(it) == normalizedCalls }
    }

    private fun JointYieldIntent.Enable.enablingCalls(): List<SafeInnerCall>? {
        val activationCall = activationCall() ?: return null
        if (!activation.isApprovalIncluded()) return listOf(activationCall)

        return approvalCall()?.let { approvalCall -> listOf(activationCall, approvalCall) }
    }

    private fun JointYieldIntent.Enable.activationCall(): SafeInnerCall? {
        if (maxNetworkFee.bitLength() > MAX_FEE_BITS) return null
        val maxFee = maxNetworkFee.asRawAmount()

        return when (val activation = activation) {
            is Activation.Deploy -> call(
                to = activation.factoryAddress,
                callData = EthereumYieldSupplyDeployCallData(
                    address = activation.ownerAddress,
                    tokenContractAddress = tokenContract,
                    maxNetworkFee = maxFee,
                ),
            )
            Activation.Init -> call(
                to = moduleAddress,
                callData = EthereumYieldSupplyInitTokenCallData(
                    tokenContractAddress = tokenContract,
                    maxNetworkFee = maxFee,
                ),
            )
            is Activation.Reactivate -> call(
                to = moduleAddress,
                callData = EthereumYieldSupplyReactivateTokenCallData(
                    tokenContractAddress = tokenContract,
                    maxNetworkFee = maxFee,
                ),
            )
        }
    }

    private fun Activation.isApprovalIncluded(): Boolean = when (this) {
        is Activation.Deploy,
        Activation.Init,
        -> true
        is Activation.Reactivate -> isApprovalIncluded
    }

    private fun JointYieldIntent.approvalCall(): SafeInnerCall? = call(
        to = tokenContract,
        callData = ApprovalERC20TokenCallData(spenderAddress = moduleAddress, amount = null),
    )

    private fun JointYieldIntent.Send.sendCall(): SafeInnerCall? {
        if (amountWei.signum() <= 0 || amountWei.bitLength() > UINT256_BITS) return null

        return call(
            to = moduleAddress,
            callData = EthereumYieldSupplySendCallData(
                tokenContractAddress = tokenContract,
                destinationAddress = recipient,
                amount = amountWei.asRawAmount(),
            ),
        )
    }

    private fun JointYieldIntent.Withdraw.withdrawCall(): SafeInnerCall? {
        if (amountWei.signum() <= 0 || amountWei.bitLength() > UINT256_BITS) return null

        return call(
            to = moduleAddress,
            callData = EthereumYieldSupplyWithdrawCallData(
                tokenContractAddress = tokenContract,
                amount = amountWei.asRawAmount(),
            ),
        )
    }

    /** `null` for a target or arguments the SDK does not validate, so nothing out of shape reaches its encoding */
    private fun call(to: String, callData: SmartContractCallData): SafeInnerCall? {
        val isValid = Blockchain.Ethereum.validateAddress(to) && to.isNotZeroAddress() &&
            callData.validate(Blockchain.Ethereum)
        if (!isValid) return null

        val data = try {
            callData.dataHex
        } catch (e: IllegalArgumentException) {
            TangemLogger.e("Failed to encode a validated ${callData::class.simpleName}", e)
            return null
        } catch (e: IllegalStateException) {
            TangemLogger.e("Failed to encode a validated ${callData::class.simpleName}", e)
            return null
        }

        return SafeInnerCall(to = to.lowercase(), value = BigInteger.ZERO, data = data.formatHex().lowercase())
    }

    private fun readSingleCall(call: SafeInnerCall): JointYieldIntent? {
        val data = call.data

        return EthereumYieldSupplyExitCallData.decode(data)?.let { exit ->
            JointYieldIntent.Disable(tokenContract = exit.tokenContractAddress, moduleAddress = call.to)
        }
            ?: EthereumYieldSupplySendCallData.decode(data)?.let { send ->
                JointYieldIntent.Send(
                    tokenContract = send.tokenContractAddress,
                    moduleAddress = call.to,
                    recipient = send.destinationAddress,
                    amountWei = send.amount.raw() ?: return null,
                )
            }
            ?: EthereumYieldSupplyWithdrawCallData.decode(data)?.let { withdraw ->
                JointYieldIntent.Withdraw(
                    tokenContract = withdraw.tokenContractAddress,
                    moduleAddress = call.to,
                    amountWei = withdraw.amount.raw() ?: return null,
                )
            }
            ?: EthereumYieldSupplyReactivateTokenCallData.decode(data)?.let { reactivation ->
                JointYieldIntent.Enable(
                    tokenContract = reactivation.tokenContractAddress,
                    moduleAddress = call.to,
                    maxNetworkFee = reactivation.maxNetworkFee.raw() ?: return null,
                    activation = Activation.Reactivate(isApprovalIncluded = false),
                )
            }
            ?: readApprovedSpender(call)?.let { spender ->
                JointYieldIntent.Approve(tokenContract = call.to, moduleAddress = spender)
            }
    }

    private fun readEnabling(activation: SafeInnerCall, approval: SafeInnerCall): JointYieldIntent? {
        val spender = readApprovedSpender(approval) ?: return null
        val data = activation.data

        return EthereumYieldSupplyDeployCallData.decode(data)?.let { deployment ->
            JointYieldIntent.Enable(
                tokenContract = deployment.tokenContractAddress,
                moduleAddress = spender,
                maxNetworkFee = deployment.maxNetworkFee.raw() ?: return null,
                activation = Activation.Deploy(factoryAddress = activation.to, ownerAddress = deployment.address),
            )
        }
            ?: EthereumYieldSupplyInitTokenCallData.decode(data)?.let { initialization ->
                JointYieldIntent.Enable(
                    tokenContract = initialization.tokenContractAddress,
                    moduleAddress = activation.to,
                    maxNetworkFee = initialization.maxNetworkFee.raw() ?: return null,
                    activation = Activation.Init,
                )
            }
            ?: EthereumYieldSupplyReactivateTokenCallData.decode(data)?.let { reactivation ->
                JointYieldIntent.Enable(
                    tokenContract = reactivation.tokenContractAddress,
                    moduleAddress = activation.to,
                    maxNetworkFee = reactivation.maxNetworkFee.raw() ?: return null,
                    activation = Activation.Reactivate(isApprovalIncluded = true),
                )
            }
    }

    /** The spender of an unlimited `approve`; a limited one is not a Yield Mode call */
    private fun readApprovedSpender(call: SafeInnerCall): String? {
        val hex = call.data.removePrefix(prefix = HEX_PREFIX)
        if (!hex.isValidHex()) return null

        return ApprovalERC20TokenCallData(compiledData = hex.hexToBytes())
            ?.takeIf { approval -> approval.amount == null }
            ?.spenderAddress
            ?.lowercase()
    }

    private fun BigInteger.asRawAmount(): Amount = Amount(value = toBigDecimal(), blockchain = Blockchain.Unknown)

    private fun Amount.raw(): BigInteger? = value?.toBigInteger()

    private companion object {
        /** `maxNetworkFee` of the Yield Module methods is a `uint240` */
        const val MAX_FEE_BITS = 240
        const val UINT256_BITS = 256
    }
}