package com.tangem.data.jointaccount.safe

import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent.Activation
import com.tangem.domain.jointaccount.model.SafeInnerCall
import java.math.BigInteger

/** Yield Mode calls written out by hand from the contract ABI, so the tests do not read the codec's own output */
internal object JointYieldFixtures {

    const val SAFE = "0x5afe000000000000000000000000000000000001"
    const val TOKEN = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    const val MODULE = "0x2222222222222222222222222222222222222222"
    const val FACTORY = "0x3333333333333333333333333333333333333333"
    const val RECIPIENT = "0x1111111111111111111111111111111111111111"
    val MAX_FEE: BigInteger = BigInteger("1000000")
    val AMOUNT: BigInteger = BigInteger("2500000")

    /** The refund of the test operations paid in [TOKEN]: 120 units per gas over 260 000 gas */
    val FEE: BigInteger = BigInteger("31200000")

    private const val UNLIMITED = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"

    val DEPLOY_CALL = call(to = FACTORY, data = "0xcbeda14c" + word(SAFE) + word(TOKEN) + word(MAX_FEE))
    val INIT_CALL = call(to = MODULE, data = "0xebd4b81c" + word(TOKEN) + word(MAX_FEE))
    val REACTIVATE_CALL = call(to = MODULE, data = "0xc478e956" + word(TOKEN) + word(MAX_FEE))
    val EXIT_CALL = call(to = MODULE, data = "0xc65e6dcf" + word(TOKEN))
    val SEND_CALL = call(to = MODULE, data = "0x0779afe6" + word(TOKEN) + word(RECIPIENT) + word(AMOUNT))
    val APPROVE_CALL = call(to = TOKEN, data = "0x095ea7b3" + word(MODULE) + UNLIMITED)
    val WITHDRAW_CALL = withdrawCall(amountWei = FEE)

    val DEPLOYMENT = enable(activation = Activation.Deploy(factoryAddress = FACTORY, ownerAddress = SAFE))
    val INITIALIZATION = enable(activation = Activation.Init)
    val DISABLING = JointYieldIntent.Disable(tokenContract = TOKEN, moduleAddress = MODULE)
    val APPROVAL = JointYieldIntent.Approve(tokenContract = TOKEN, moduleAddress = MODULE)
    val SENDING = JointYieldIntent.Send(
        tokenContract = TOKEN,
        moduleAddress = MODULE,
        recipient = RECIPIENT,
        amountWei = AMOUNT,
    )

    /** Closes an operation whose fee is paid with [TOKEN]; never an operation of its own */
    val FEE_WITHDRAWAL = JointYieldIntent.Withdraw(tokenContract = TOKEN, moduleAddress = MODULE, amountWei = FEE)

    /** Every operation next to the exact calls it is made of */
    val OPERATIONS: List<Pair<JointYieldIntent, List<SafeInnerCall>>> = listOf(
        DEPLOYMENT to listOf(DEPLOY_CALL, APPROVE_CALL),
        INITIALIZATION to listOf(INIT_CALL, APPROVE_CALL),
        reactivation(isApprovalIncluded = true) to listOf(REACTIVATE_CALL, APPROVE_CALL),
        reactivation(isApprovalIncluded = false) to listOf(REACTIVATE_CALL),
        DISABLING to listOf(EXIT_CALL),
        APPROVAL to listOf(APPROVE_CALL),
        SENDING to listOf(SEND_CALL),
    )

    fun enable(activation: Activation, maxNetworkFee: BigInteger = MAX_FEE) = JointYieldIntent.Enable(
        tokenContract = TOKEN,
        moduleAddress = MODULE,
        maxNetworkFee = maxNetworkFee,
        activation = activation,
    )

    fun reactivation(isApprovalIncluded: Boolean) =
        enable(activation = Activation.Reactivate(isApprovalIncluded = isApprovalIncluded))

    fun withdrawCall(amountWei: BigInteger, token: String = TOKEN, module: String = MODULE) =
        call(to = module, data = "0xf3fef3a3" + word(token) + word(amountWei))

    fun word(address: String): String = address.removePrefix("0x").padStart(length = 64, padChar = '0')

    fun word(number: BigInteger): String = number.toString(16).padStart(length = 64, padChar = '0')

    fun call(to: String, data: String) = SafeInnerCall(to = to, value = BigInteger.ZERO, data = data)
}