package com.tangem.data.jointaccount.verifier

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.jointaccount.model.JointOperationSignError.VerificationFailed
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.data.jointaccount.safe.DefaultJointBatchPayloadCodec
import com.tangem.data.jointaccount.safe.DefaultJointTransferPayloadCodec
import com.tangem.data.jointaccount.safe.DefaultJointYieldPayloadCodec
import com.tangem.data.jointaccount.safe.JointYieldFixtures
import com.tangem.data.jointaccount.safe.DefaultSafeAddressCalculator
import com.tangem.data.jointaccount.safe.SafeTxTypedDataBuilder
import com.tangem.data.jointaccount.signing.DefaultJointSignatureRecoverer
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.JointYieldIntent.Activation
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.verifier.JointOperationVerifier
import com.tangem.domain.models.StatusSource
import com.tangem.test.core.ProvideTestModels
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.web3j.crypto.ECKeyPair
import org.web3j.crypto.Sign
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointOperationVerifierTest {

    private val verifier = JointOperationVerifier(
        payloadCodec = DefaultJointTransferPayloadCodec(),
        batchCodec = DefaultJointBatchPayloadCodec(),
        yieldCodec = DefaultJointYieldPayloadCodec(),
        safeAddressCalculator = DefaultSafeAddressCalculator(),
        signatureRecoverer = DefaultJointSignatureRecoverer(),
    )

    @Test
    fun `GIVEN operation matching what the user sees WHEN verify THEN the signature is allowed`() = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx()),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(),
        )

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    /**
     * `execTransaction` guards the refund with `if (gasPrice > 0)`, so a signed zero pays nothing at all — the
     * safest value there is, and refusing it would refuse an operation that costs the Safe no refund.
     */
    @Test
    fun `GIVEN a zero gas price WHEN verify THEN the signature is allowed because no refund is paid`() = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx().copy(gasPrice = BigInteger.ZERO)),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(),
        )

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    @Test
    fun `GIVEN the zero receiver spelled without the prefix WHEN verify THEN the refund is still refused`() = runTest {
        // Arrange
        val rawZero = ZERO_ADDRESS.removePrefix(prefix = "0x")

        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx().copy(refundReceiver = rawZero)),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(refundReceiver = rawZero),
        )

        // Assert
        assertThat(actual).isEqualTo(
            VerificationFailed(reason = VerificationFailed.Reason.REFUND_MISMATCH).left(),
        )
    }

    /** The fee recipient is only checked for being an address by creation, and the zero address is one */
    @Test
    fun `GIVEN the configured fee recipient is itself zero WHEN verify THEN the refund is still refused`() = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx().copy(refundReceiver = ZERO_ADDRESS)),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(refundReceiver = ZERO_ADDRESS),
        )

        // Assert
        assertThat(actual).isEqualTo(
            VerificationFailed(reason = VerificationFailed.Reason.REFUND_MISMATCH).left(),
        )
    }

    @Test
    fun `GIVEN refund in the smart gas token it was priced in WHEN verify THEN the signature is allowed`() = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx().copy(gasToken = TOKEN, gasPrice = BigInteger("120"))),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(gasToken = USDC_GAS_TOKEN),
        )

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    @Test
    fun `GIVEN token gas price above the ceiling in that token WHEN verify THEN the refund is refused`() = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx().copy(gasToken = TOKEN, gasPrice = BigInteger("1201"))),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(gasToken = USDC_GAS_TOKEN),
        )

        // Assert
        assertThat(actual).isEqualTo(VerificationFailed(reason = VerificationFailed.Reason.REFUND_MISMATCH).left())
    }

    /** 30 gwei at 0.25 USDC per coin is 0.0075 base units per gas: ×20 is 0.15, rounded up to 1, not 20 */
    @Test
    fun `GIVEN a sub-unit token gas price WHEN verify THEN the ceiling is rounded once after scaling`() = runTest {
        // Arrange
        val cheapGasToken = USDC_GAS_TOKEN.copy(nativeToTokenRate = BigDecimal("0.25"))

        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx().copy(gasToken = TOKEN, gasPrice = BigInteger.valueOf(2))),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(gasToken = cheapGasToken),
        )

        // Assert
        assertThat(actual).isEqualTo(VerificationFailed(reason = VerificationFailed.Reason.REFUND_MISMATCH).left())
    }

    @Test
    fun `GIVEN erc20 operation matching what the user sees WHEN verify THEN the signature is allowed`() = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = erc20SafeTx()),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Erc20(tokenContract = TOKEN, recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(),
        )

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    @Test
    fun `GIVEN calldata with an uppercase 0X prefix WHEN verify THEN it is normalized like lowercase`() = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = jointAccount(),
            ownerAddress = ALICE,
            operation = operation(safeTx = nativeSafeTx(data = "0X")),
            displayed = JointOperationIntent.Transfer(
                transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            ),
            refundBounds = refundBounds(),
        )

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    @ParameterizedTest
    @ProvideTestModels
    fun negativeBranches(model: NegativeModel) = runTest {
        // Act
        val actual = verifier.verify(
            jointAccount = model.jointAccount,
            operation = operation(safeTx = model.safeTx),
            displayed = JointOperationIntent.Transfer(transfer = model.displayed),
            refundBounds = model.refundBounds,
            ownerAddress = model.ownerAddress,
        )

        // Assert
        assertThat(actual).isEqualTo(VerificationFailed(reason = model.expectedReason).left())
    }

    internal data class NegativeModel(
        val name: String,
        val jointAccount: JointAccount,
        val safeTx: SafeTx,
        val displayed: JointTransferIntent,
        val refundBounds: JointOperationVerifier.RefundBounds = refundBounds(),
        val ownerAddress: String = ALICE,
        val expectedReason: VerificationFailed.Reason,
    ) {
        override fun toString(): String = name
    }

    private fun provideTestModels() = listOf(
        NegativeModel(
            name = "calldata longer than any allowed form is rejected before the other checks",
            jointAccount = jointAccount(safeAddress = null),
            safeTx = erc20SafeTx().let { it.copy(data = it.data + "00") },
            displayed = JointTransferIntent.Erc20(tokenContract = TOKEN, recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.FORBIDDEN_FORM,
        ),
        NegativeModel(
            name = "safe address is not the composition's CREATE2",
            jointAccount = jointAccount(safeAddress = FOREIGN_SAFE),
            safeTx = nativeSafeTx(),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.SAFE_ADDRESS_MISMATCH,
        ),
        NegativeModel(
            name = "safe address is the composition's SafeL2 one",
            jointAccount = jointAccount(safeAddress = COMPUTED_SAFE_L2),
            safeTx = nativeSafeTx(),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.SAFE_ADDRESS_MISMATCH,
        ),
        NegativeModel(
            name = "no safe address on the account",
            jointAccount = jointAccount(safeAddress = null),
            safeTx = nativeSafeTx(),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.SAFE_ADDRESS_MISMATCH,
        ),
        NegativeModel(
            name = "own owner address is not among the members",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx(),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            ownerAddress = MALLORY,
            expectedReason = VerificationFailed.Reason.NOT_A_MEMBER,
        ),
        NegativeModel(
            name = "native amount differs from what the user sees",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx(),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT + BigInteger.ONE),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.PAYLOAD_MISMATCH,
        ),
        NegativeModel(
            name = "native recipient differs from what the user sees",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx(),
            displayed = JointTransferIntent.Native(recipient = MALLORY, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.PAYLOAD_MISMATCH,
        ),
        NegativeModel(
            name = "erc20 calldata sends to someone else",
            jointAccount = jointAccount(),
            safeTx = erc20SafeTx(calldataRecipient = MALLORY),
            displayed = JointTransferIntent.Erc20(tokenContract = TOKEN, recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.PAYLOAD_MISMATCH,
        ),
        NegativeModel(
            name = "displayed erc20 amount cannot be encoded — mismatch, not a crash",
            jointAccount = jointAccount(),
            safeTx = erc20SafeTx(),
            displayed = JointTransferIntent.Erc20(
                tokenContract = TOKEN,
                recipient = RECIPIENT,
                amountWei = BigInteger.ONE.shiftLeft(256),
            ),
            expectedReason = VerificationFailed.Reason.PAYLOAD_MISMATCH,
        ),
        NegativeModel(
            name = "the refund would go to someone other than the fee recipient",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx().copy(refundReceiver = MALLORY),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            expectedReason = VerificationFailed.Reason.REFUND_MISMATCH,
        ),
        NegativeModel(
            name = "the refund would be paid to whoever executes the operation",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx().copy(refundReceiver = ZERO_ADDRESS),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            expectedReason = VerificationFailed.Reason.REFUND_MISMATCH,
        ),
        NegativeModel(
            name = "a gas price that is no uint256 at all",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx().copy(gasPrice = BigInteger.ONE.negate()),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            expectedReason = VerificationFailed.Reason.REFUND_MISMATCH,
        ),
        NegativeModel(
            name = "the refund would be paid in a token the operation was not priced in",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx().copy(gasToken = TOKEN),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            expectedReason = VerificationFailed.Reason.REFUND_MISMATCH,
        ),
        NegativeModel(
            name = "baseGas is not one of the two values creation can put there",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx().copy(baseGas = BigInteger("9000000")),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            expectedReason = VerificationFailed.Reason.REFUND_MISMATCH,
        ),
        NegativeModel(
            name = "gasPrice is absurd next to the network price",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx().copy(gasPrice = NETWORK_GAS_PRICE * BigInteger.valueOf(21)),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            expectedReason = VerificationFailed.Reason.REFUND_MISMATCH,
        ),
        NegativeModel(
            name = "operation targets the safe itself",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx(to = COMPUTED_SAFE),
            displayed = JointTransferIntent.Native(recipient = COMPUTED_SAFE, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.FORBIDDEN_FORM,
        ),
        NegativeModel(
            name = "calldata is neither empty nor an erc20 transfer",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx(data = "0xdeadbeef", value = BigInteger.ZERO),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.PAYLOAD_MISMATCH,
        ),
        NegativeModel(
            name = "delegatecall is never signed",
            jointAccount = jointAccount(),
            safeTx = nativeSafeTx(operation = 1),
            displayed = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
            refundBounds = refundBounds(),
            expectedReason = VerificationFailed.Reason.FORBIDDEN_FORM,
        ),
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BaseGas {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a base gas WHEN verify THEN only the values of the operation's network are allowed`(
            model: BaseGasModel,
        ) = runTest {
            // Act
            val actual = verifier.verify(
                jointAccount = jointAccount(),
                operation = operation(
                    safeTx = nativeSafeTx().copy(baseGas = BigInteger.valueOf(model.baseGas)),
                    chainId = model.chainId,
                ),
                displayed = JointOperationIntent.Transfer(
                    transfer = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT),
                ),
                ownerAddress = ALICE,
                refundBounds = refundBounds(),
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            BaseGasModel(chainId = POLYGON, baseGas = 110_000),
            BaseGasModel(chainId = POLYGON, baseGas = 410_000),
            BaseGasModel(chainId = POLYGON, baseGas = 210_000, expected = refundRefused),
            BaseGasModel(chainId = POLYGON, baseGas = 510_000, expected = refundRefused),
            BaseGasModel(chainId = OPTIMISM, baseGas = 210_000),
            BaseGasModel(chainId = OPTIMISM, baseGas = 510_000),
[REDACTED_AUTHOR]
            BaseGasModel(chainId = OPTIMISM, baseGas = 110_000),
            BaseGasModel(chainId = OPTIMISM, baseGas = 410_000),
            BaseGasModel(chainId = OPTIMISM, baseGas = 310_000, expected = refundRefused),
            BaseGasModel(chainId = BASE, baseGas = 210_000),
            BaseGasModel(chainId = BASE, baseGas = 510_000),
            BaseGasModel(chainId = BASE, baseGas = 110_000),
            BaseGasModel(chainId = BASE, baseGas = 310_000, expected = refundRefused),
        )

        private val refundRefused = refused(VerificationFailed.Reason.REFUND_MISMATCH)
    }

    internal data class BaseGasModel(
        val chainId: Long,
        val baseGas: Long,
        val expected: Either<JointOperationSignError, Unit> = Unit.right(),
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldMode {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a Yield Mode operation WHEN verify THEN only the one this Safe may sign is allowed`(
            model: YieldModel,
        ) = runTest {
            // Act
            val actual = verifier.verify(
                jointAccount = jointAccount(),
                operation = operation(safeTx = model.safeTx),
                displayed = JointOperationIntent.Yield(yield = model.displayed),
                ownerAddress = ALICE,
                refundBounds = refundBounds(),
                yieldBounds = model.bounds,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels(): List<YieldModel> = allowedModels() + boundsModels() + formModels()

        private fun allowedModels() = OWN_YIELD_OPERATIONS.map { (displayed, calls) ->
            YieldModel(name = "allowed: $displayed", displayed = displayed, safeTx = yieldSafeTx(calls))
        } + YieldModel(
            name = "allowed: a fee of any size while the ceiling is unknown",
            displayed = JointYieldFixtures.INITIALIZATION,
            safeTx = yieldSafeTx(listOf(JointYieldFixtures.INIT_CALL, JointYieldFixtures.APPROVE_CALL)),
            bounds = yieldBounds(maxNetworkFee = null),
        )

        private fun boundsModels() = listOf(
            YieldModel(
                name = "no bounds to compare the operation against",
                displayed = JointYieldFixtures.DISABLING,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.EXIT_CALL)),
                bounds = null,
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            YieldModel(
                name = "the approval would go to a module of someone else",
                displayed = JointYieldFixtures.APPROVAL,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.APPROVE_CALL)),
                bounds = yieldBounds(moduleAddress = MALLORY),
                expected = refused(VerificationFailed.Reason.YIELD_MODULE_MISMATCH),
            ),
            YieldModel(
                name = "the module would be deployed by a foreign factory",
                displayed = OWN_DEPLOYMENT,
                safeTx = yieldSafeTx(listOf(OWN_DEPLOY_CALL, JointYieldFixtures.APPROVE_CALL)),
                bounds = yieldBounds(factoryAddress = RECIPIENT),
                expected = refused(VerificationFailed.Reason.YIELD_DEPLOYMENT_MISMATCH),
            ),
            YieldModel(
                name = "the module would be deployed for another owner",
                displayed = JointYieldFixtures.DEPLOYMENT,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.DEPLOY_CALL, JointYieldFixtures.APPROVE_CALL)),
                expected = refused(VerificationFailed.Reason.YIELD_DEPLOYMENT_MISMATCH),
            ),
            YieldModel(
                name = "the fee is one unit above the ceiling",
                displayed = JointYieldFixtures.INITIALIZATION,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.INIT_CALL, JointYieldFixtures.APPROVE_CALL)),
                bounds = yieldBounds(maxNetworkFee = JointYieldFixtures.MAX_FEE - BigInteger.ONE),
                expected = refused(VerificationFailed.Reason.YIELD_FEE_OUT_OF_RANGE),
            ),
            YieldModel(
                name = "the fee is zero",
                displayed = JointYieldFixtures.enable(activation = Activation.Init, maxNetworkFee = BigInteger.ZERO),
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.INIT_CALL, JointYieldFixtures.APPROVE_CALL)),
                expected = refused(VerificationFailed.Reason.YIELD_FEE_OUT_OF_RANGE),
            ),
        )

        private fun formModels() = listOf(
            YieldModel(
                name = "the batch is run by a contract other than MultiSendCallOnly",
                displayed = JointYieldFixtures.INITIALIZATION,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.INIT_CALL, JointYieldFixtures.APPROVE_CALL))
                    .copy(to = MALLORY),
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            YieldModel(
                name = "the batch carries a value",
                displayed = JointYieldFixtures.INITIALIZATION,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.INIT_CALL, JointYieldFixtures.APPROVE_CALL))
                    .copy(value = BigInteger.ONE),
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            YieldModel(
                name = "a single call is run as a delegate call of the module",
                displayed = JointYieldFixtures.DISABLING,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.EXIT_CALL))
                    .copy(operation = SafeTx.OPERATION_DELEGATE_CALL),
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            YieldModel(
                name = "the token is the Safe itself",
                displayed = JointYieldIntent.Approve(
                    tokenContract = COMPUTED_SAFE,
                    moduleAddress = JointYieldFixtures.MODULE,
                ),
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.APPROVE_CALL.copy(to = COMPUTED_SAFE))),
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            YieldModel(
                name = "a single call is wrapped into a batch",
                displayed = JointYieldFixtures.DISABLING,
                safeTx = batchSafeTx(listOf(JointYieldFixtures.EXIT_CALL)),
                expected = refused(VerificationFailed.Reason.PAYLOAD_MISMATCH),
            ),
            YieldModel(
                name = "the batch carries an approval the screen does not show",
                displayed = JointYieldFixtures.reactivation(isApprovalIncluded = false),
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.REACTIVATE_CALL, JointYieldFixtures.APPROVE_CALL)),
                expected = refused(VerificationFailed.Reason.PAYLOAD_MISMATCH),
            ),
            YieldModel(
                name = "the batch carries a third call, which no Yield Mode operation is long enough for",
                displayed = JointYieldFixtures.INITIALIZATION,
                safeTx = yieldSafeTx(
                    listOf(JointYieldFixtures.INIT_CALL, JointYieldFixtures.APPROVE_CALL, JointYieldFixtures.EXIT_CALL),
                ),
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            YieldModel(
                name = "the sent amount differs from what the user sees",
                displayed = JointYieldFixtures.SENDING.copy(amountWei = JointYieldFixtures.AMOUNT + BigInteger.ONE),
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.SEND_CALL)),
                expected = refused(VerificationFailed.Reason.PAYLOAD_MISMATCH),
            ),
            YieldModel(
                name = "a withdraw is not an operation of its own",
                displayed = JointYieldFixtures.FEE_WITHDRAWAL,
                safeTx = yieldSafeTx(listOf(JointYieldFixtures.WITHDRAW_CALL)),
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            YieldModel(
                name = "the calldata is longer than any Yield Mode operation",
                displayed = OWN_DEPLOYMENT,
                safeTx = yieldSafeTx(listOf(OWN_DEPLOY_CALL, JointYieldFixtures.APPROVE_CALL))
                    .let { safeTx -> safeTx.copy(data = safeTx.data + "00") },
                bounds = null,
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FeeWithdraw {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an operation closed by a withdraw of the fee WHEN verify THEN only the refund may be withdrawn`(
            model: FeeWithdrawModel,
        ) = runTest {
            // Act
            val actual = verifier.verify(
                jointAccount = jointAccount(),
                operation = operation(safeTx = model.safeTx),
                displayed = model.displayed,
                ownerAddress = ALICE,
                refundBounds = refundBounds(gasToken = model.gasToken),
                yieldBounds = model.bounds,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            FeeWithdrawModel(name = "allowed: a coin transfer", displayed = nativeTransfer()),
            FeeWithdrawModel(
                name = "allowed: a token transfer",
                displayed = JointOperationIntent.Transfer(transfer = ERC20_TRANSFER, feeWithdraw = FEE_WITHDRAWAL),
                safeTx = feeSafeTx(ERC20_TRANSFER_CALL, JointYieldFixtures.WITHDRAW_CALL),
            ),
            FeeWithdrawModel(
                name = "allowed: a token sent through its module",
                displayed = JointOperationIntent.Yield(yield = JointYieldFixtures.SENDING, feeWithdraw = FEE_WITHDRAWAL),
                safeTx = feeSafeTx(JointYieldFixtures.SEND_CALL, JointYieldFixtures.WITHDRAW_CALL),
            ),
            FeeWithdrawModel(
                name = "allowed: less than the whole refund",
                displayed = nativeTransfer(amountWei = BigInteger.ONE),
                safeTx = feeSafeTx(NATIVE_TRANSFER_CALL, JointYieldFixtures.withdrawCall(amountWei = BigInteger.ONE)),
            ),
            FeeWithdrawModel(
                name = "no bounds to compare the module against",
                displayed = nativeTransfer(),
                bounds = null,
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            FeeWithdrawModel(
                name = "the withdraw goes through a module of someone else",
                displayed = nativeTransfer(),
                bounds = yieldBounds(moduleAddress = MALLORY),
                expected = refused(VerificationFailed.Reason.YIELD_MODULE_MISMATCH),
            ),
            FeeWithdrawModel(
                name = "one unit above the refund",
                displayed = nativeTransfer(amountWei = JointYieldFixtures.FEE + BigInteger.ONE),
                safeTx = feeSafeTx(
                    NATIVE_TRANSFER_CALL,
                    JointYieldFixtures.withdrawCall(amountWei = JointYieldFixtures.FEE + BigInteger.ONE),
                ),
                expected = refused(VerificationFailed.Reason.REFUND_MISMATCH),
            ),
            FeeWithdrawModel(
                name = "the refund is paid in the coin",
                displayed = nativeTransfer(),
                safeTx = batchSafeTx(listOf(NATIVE_TRANSFER_CALL, JointYieldFixtures.WITHDRAW_CALL)),
                gasToken = SafeGasToken.Coin,
                expected = refused(VerificationFailed.Reason.REFUND_MISMATCH),
            ),
            FeeWithdrawModel(
                name = "the withdraw is not on the screen",
                displayed = JointOperationIntent.Transfer(transfer = NATIVE_TRANSFER),
                expected = refused(VerificationFailed.Reason.FORBIDDEN_FORM),
            ),
            FeeWithdrawModel(
                name = "the withdrawn amount differs from what was read",
                displayed = nativeTransfer(amountWei = BigInteger.TEN),
                expected = refused(VerificationFailed.Reason.PAYLOAD_MISMATCH),
            ),
        )

        private fun nativeTransfer(amountWei: BigInteger = JointYieldFixtures.FEE) = JointOperationIntent.Transfer(
            transfer = NATIVE_TRANSFER,
            feeWithdraw = FEE_WITHDRAWAL.copy(amountWei = amountWei),
        )
    }

    internal data class FeeWithdrawModel(
        val name: String,
        val displayed: JointOperationIntent,
        val safeTx: SafeTx = feeSafeTx(NATIVE_TRANSFER_CALL, JointYieldFixtures.WITHDRAW_CALL),
        val gasToken: SafeGasToken = USDC_GAS_TOKEN,
        val bounds: JointOperationVerifier.YieldBounds? = yieldBounds(),
        val expected: Either<JointOperationSignError, Unit> = Unit.right(),
    ) {
        override fun toString(): String = name
    }

    internal data class YieldModel(
        val name: String,
        val displayed: JointYieldIntent,
        val safeTx: SafeTx,
        val bounds: JointOperationVerifier.YieldBounds? = yieldBounds(),
        val expected: Either<JointOperationSignError, Unit> = Unit.right(),
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val POLYGON = 137L
        const val OPTIMISM = 10L
        const val BASE = 8453L
        const val ALICE = "0x7e5f4552091a69125d5DfCb7b8C2659029395Bdf"
        const val BOB = "0x2B5AD5c4795c026514f8317c7a215E218DcCD6cF"
        const val MALLORY = "0x3333333333333333333333333333333333333333"
        const val RECIPIENT = "0x1111111111111111111111111111111111111111"
        const val TOKEN = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val FOREIGN_SAFE = "0x5afe000000000000000000000000000000000001"
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

        /** What creation puts into an operation: the zero address would be an instruction to pay `tx.origin` */
        const val FEE_RECIPIENT = "0xfee0000000000000000000000000000000000001"
        val AMOUNT: BigInteger = BigInteger("1000000000000000000")

        /** The fixtures carry ×2 of this, the cap creation applies */
        val NETWORK_GAS_PRICE: BigInteger = BigInteger("30000000000")

        /** 2 000 USDC per coin: 30 gwei of the network is 60 USDC base units per gas */
        val USDC_GAS_TOKEN = SafeGasToken.Token(
            address = TOKEN,
            decimals = 6,
            coinDecimals = 18,
            nativeToTokenRate = BigDecimal("2000"),
        )

        val COMPUTED_SAFE: String = DefaultSafeAddressCalculator()
            .compute(owners = listOf(ALICE, BOB), threshold = 2)
            .getOrNull()!!

        val COMPUTED_SAFE_L2: String = DefaultSafeAddressCalculator()
            .compute(owners = listOf(ALICE, BOB), threshold = 2, singleton = "0xEdd160fEBBD92E350D4D398fb636302fccd67C7e")
            .getOrNull()!!

        fun jointAccount(safeAddress: String? = COMPUTED_SAFE): JointAccount = JointAccount(
            cryptoAccountId = "4B2F1C8A9E7D6053A1B4C7E2F8D9A0B3C5E7F1A2D4B6C8E0F2A4B6C8D0E2F4A6",
            membersCount = 2,
            threshold = 2,
            safeAddress = safeAddress,
            status = JointAccount.Status.ACTIVE,
            members = listOf(
                JointAccount.Member(name = "Alice", address = ALICE.lowercase(), role = JointAccount.Role.CREATOR),
                JointAccount.Member(name = "Bob", address = BOB.lowercase(), role = JointAccount.Role.MEMBER),
            ),
            source = StatusSource.ACTUAL,
        )

        /** Matches what the fixtures carry, so a test that is not about the refund passes it unchanged */
        fun refundBounds(
            refundReceiver: String = FEE_RECIPIENT,
            networkGasPrice: BigInteger = NETWORK_GAS_PRICE,
            gasToken: SafeGasToken = SafeGasToken.Coin,
        ) = JointOperationVerifier.RefundBounds(
            refundReceiver = refundReceiver,
            networkGasPrice = networkGasPrice,
            gasToken = gasToken,
        )

        /** Carries the initiator's own approval, signed with the key behind [ALICE] over the very [safeTx] */
        fun operation(safeTx: SafeTx, chainId: Long = 137): JointOperation = JointOperation(
            operationId = "3f1a2b4c-5d6e-7f80-91a2-b3c4d5e6f708",
            chainId = chainId,
            safeTx = safeTx,
            status = JointOperation.Status.AWAITING_SIGNATURES,
            initiator = ALICE.lowercase(),
            signatures = listOf(
                JointOperation.MemberSignature(
                    address = ALICE.lowercase(),
                    state = JointOperation.MemberSignature.State.SIGNED,
                    at = "2026-09-07T10:00:00Z",
                    signature = aliceSignature(safeTx, chainId),
                ),
            ),
        )

        /** A [SafeTx] no digest can be built for gets no signature either; the verifier refuses it before the votes */
        private fun aliceSignature(safeTx: SafeTx, chainId: Long): String? {
            val digest = runCatching {
                SafeTxTypedDataBuilder.digest(safeTx = safeTx, chainId = chainId, verifyingContract = COMPUTED_SAFE)
            }.getOrNull() ?: return null
            val signature = Sign.signMessage(digest, ECKeyPair.create(BigInteger.ONE), false)
            return "0x" + (signature.r + signature.s + signature.v).joinToString(separator = "") { "%02x".format(it) }
        }

        fun nativeSafeTx(
            to: String = RECIPIENT,
            value: BigInteger = AMOUNT,
            data: String = "0x",
            operation: Int = SafeTx.OPERATION_CALL,
        ): SafeTx = SafeTx(
            to = to,
            value = value,
            data = data,
            operation = operation,
            safeTxGas = BigInteger("150000"),
            baseGas = BigInteger("110000"),
            gasPrice = BigInteger("60000000000"),
            gasToken = ZERO_ADDRESS,
            refundReceiver = FEE_RECIPIENT,
            nonce = BigInteger.ZERO,
        )

        val OWN_DEPLOYMENT = JointYieldFixtures.enable(
            activation = Activation.Deploy(factoryAddress = JointYieldFixtures.FACTORY, ownerAddress = COMPUTED_SAFE),
        )

        /** `deployYieldModule(owner, token, maxNetworkFee)` for the Safe of this test, written out by hand */
        val OWN_DEPLOY_CALL = JointYieldFixtures.call(
            to = JointYieldFixtures.FACTORY,
            data = "0xcbeda14c" +
                JointYieldFixtures.word(COMPUTED_SAFE.lowercase()) +
                JointYieldFixtures.word(JointYieldFixtures.TOKEN) +
                JointYieldFixtures.word(JointYieldFixtures.MAX_FEE),
        )

        /** The fixture operations with the deployment made for the Safe of this test */
        val OWN_YIELD_OPERATIONS: List<Pair<JointYieldIntent, List<SafeInnerCall>>> =
            JointYieldFixtures.OPERATIONS.map { (displayed, calls) ->
                if (displayed == JointYieldFixtures.DEPLOYMENT) {
                    OWN_DEPLOYMENT to listOf(OWN_DEPLOY_CALL, JointYieldFixtures.APPROVE_CALL)
                } else {
                    displayed to calls
                }
            }

        fun yieldBounds(
            moduleAddress: String = JointYieldFixtures.MODULE,
            factoryAddress: String = JointYieldFixtures.FACTORY,
            maxNetworkFee: BigInteger? = JointYieldFixtures.MAX_FEE,
        ) = JointOperationVerifier.YieldBounds(
            moduleAddress = moduleAddress,
            factoryAddress = factoryAddress,
            maxNetworkFee = maxNetworkFee,
        )

        fun refused(reason: VerificationFailed.Reason): Either<JointOperationSignError, Unit> =
            VerificationFailed(reason = reason).left()

        /** One call travels as itself, several as one batch */
        fun yieldSafeTx(calls: List<SafeInnerCall>): SafeTx {
            val singleCall = calls.singleOrNull() ?: return batchSafeTx(calls)

            return nativeSafeTx(to = singleCall.to, value = singleCall.value, data = singleCall.data)
        }

        fun batchSafeTx(calls: List<SafeInnerCall>): SafeTx {
            val batch = requireNotNull(DefaultJointBatchPayloadCodec().encode(calls))

            return nativeSafeTx(
                to = batch.to,
                value = batch.value,
                data = batch.data,
                operation = SafeTx.OPERATION_DELEGATE_CALL,
            )
        }

        val FEE_WITHDRAWAL = JointYieldFixtures.FEE_WITHDRAWAL
        val NATIVE_TRANSFER = JointTransferIntent.Native(recipient = RECIPIENT, amountWei = AMOUNT)
        val NATIVE_TRANSFER_CALL = SafeInnerCall(to = RECIPIENT, value = AMOUNT, data = "0x")
        val ERC20_TRANSFER = JointTransferIntent.Erc20(tokenContract = TOKEN, recipient = RECIPIENT, amountWei = AMOUNT)
        val ERC20_TRANSFER_CALL = requireNotNull(DefaultJointTransferPayloadCodec().encode(ERC20_TRANSFER))

        /** A batch whose refund is paid in [TOKEN]: 120 units per gas, [JointYieldFixtures.FEE] at most */
        fun feeSafeTx(vararg calls: SafeInnerCall): SafeTx =
            batchSafeTx(calls.toList()).copy(gasToken = TOKEN, gasPrice = BigInteger("120"))

        fun transferCalldata(recipient: String, amount: BigInteger): String = requireNotNull(
            DefaultJointTransferPayloadCodec().encode(
                JointTransferIntent.Erc20(
                    tokenContract = "0x" + "1".repeat(n = 40),
                    recipient = recipient,
                    amountWei = amount,
                ),
            ),
        ).data

        fun erc20SafeTx(calldataRecipient: String = RECIPIENT): SafeTx = nativeSafeTx(
            to = TOKEN,
            value = BigInteger.ZERO,
            data = transferCalldata(recipient = calldataRecipient, amount = AMOUNT),
        )
    }
}