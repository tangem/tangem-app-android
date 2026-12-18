package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.AMOUNT_UNITS
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.PROVISIONER
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.RECEIVER
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.STRANGER
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.USDC
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.VAULT
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.WETH
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.approveCalldata
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.approveSelectorOnly
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createBatch
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createDeposit
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createDepositApprove
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createMarket
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.addressWord
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStep
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.depositCall
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.provisionerCall
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.redeemCall
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.requestRedeemCall
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.uintWord
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.withErc8021Suffix
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.withdrawCall
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.transferCalldata
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.transferToProvisionerCalldata
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal
import java.math.BigInteger

internal class VaultBatchVerifierTest {

    private val verifier = VaultBatchVerifier()

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Accepted {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN batch within its rule WHEN verify THEN accepted`(model: AcceptedModel) {
            // Act
            val actual = verifier.verify(
                batch = createBatch(steps = model.steps, mode = model.mode),
                market = model.market,
                provisioner = model.provisioner,
                expectation = model.expectation,
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Right(Unit))
        }

        private fun provideTestModels() = listOf(
            AcceptedModel(
                name = "deposit approves WETH to the vault",
                steps = listOf(createDepositApprove(), createDeposit()),
            ),
            AcceptedModel(
                name = "deposit resets the approval first",
                steps = listOf(
                    createDepositApprove(amount = BigDecimal.ZERO),
                    createDepositApprove(),
                    createDeposit(),
                ),
            ),
            AcceptedModel(
                name = "deposit of a token approves the token itself",
                steps = listOf(createDepositApprove(to = USDC), createDeposit(data = depositCall(token = USDC))),
                market = createMarket(isWrapNative = false, wrappedTokenAddress = null, contractAddress = USDC),
            ),
            AcceptedModel(
                name = "deposit with addresses in another case",
                steps = listOf(
                    createDepositApprove(to = WETH.uppercaseHex(), spender = VAULT),
                    createDeposit(to = PROVISIONER.uppercaseHex()),
                ),
                market = createMarket(wrappedTokenAddress = WETH),
            ),
            AcceptedModel(
                name = "deposit with the vault spender in another case",
                steps = listOf(createDepositApprove(spender = VAULT.uppercaseHex()), createDeposit()),
            ),
            AcceptedModel(
                name = "instant redeem",
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM)),
                expectation = INSTANT_EXPECTATION,
            ),
            AcceptedModel(
                name = "instant withdraw",
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.WITHDRAW)),
                expectation = INSTANT_EXPECTATION,
            ),
            AcceptedModel(
                name = "instant redeem promising more than the floor",
                mode = EarnVaultMode.INSTANT,
                steps = listOf(
                    createStep(type = EarnVaultStepType.REDEEM, data = redeemCall(minOut = ABOVE_FLOOR)),
                ),
                expectation = INSTANT_EXPECTATION,
            ),
            AcceptedModel(
                name = "queued request promising less than any floor",
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM, data = requestRedeemCall(minOut = BigInteger.ONE)),
                ),
                expectation = QUEUED_EXPECTATION,
            ),
            AcceptedModel(
                name = "queued request without approval",
                mode = EarnVaultMode.QUEUED,
                steps = listOf(createStep(type = EarnVaultStepType.REQUEST_REDEEM)),
                expectation = QUEUED_EXPECTATION,
            ),
            AcceptedModel(
                name = "queued request approves the vault units to the provisioner",
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                expectation = QUEUED_EXPECTATION,
            ),
            AcceptedModel(
                name = "queued approval on the vault in another case",
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT.uppercaseHex(), data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                expectation = QUEUED_EXPECTATION,
            ),
            AcceptedModel(
                name = "provisioner read in upper case",
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                provisioner = PROVISIONER.uppercaseHex(),
                expectation = QUEUED_EXPECTATION,
            ),
            AcceptedModel(
                name = "queued request resets the approval first",
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER, amount = BigDecimal.ZERO)),
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                expectation = QUEUED_EXPECTATION,
            ),
            AcceptedModel(
                name = "deposit to the owner in another case",
                steps = listOf(createDepositApprove(), createDeposit()),
                expectation = VaultBatchExpectation.Deposit(owner = RECEIVER.uppercaseHex(), amount = AMOUNT_UNITS),
            ),
            AcceptedModel(
                name = "deposit calls carrying an ERC-8021 suffix",
                steps = listOf(
                    createStep(to = WETH, data = approveCalldata(spender = VAULT).withErc8021Suffix()),
                    createDeposit(data = depositCall().withErc8021Suffix()),
                ),
            ),
            AcceptedModel(
                name = "instant withdraw carrying an ERC-8021 suffix",
                mode = EarnVaultMode.INSTANT,
                steps = listOf(
                    createStep(type = EarnVaultStepType.WITHDRAW, data = withdrawCall().withErc8021Suffix()),
                ),
                expectation = INSTANT_EXPECTATION,
            ),
            AcceptedModel(
                name = "queued request carrying an ERC-8021 suffix",
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(
                        type = EarnVaultStepType.REQUEST_REDEEM,
                        data = requestRedeemCall().withErc8021Suffix(),
                    ),
                ),
                expectation = QUEUED_EXPECTATION,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DepositRejected {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN deposit outside its rule WHEN verify THEN rejected`(model: RejectedModel) {
            // Act
            val actual = verifier.verify(
                batch = createBatch(steps = model.steps),
                market = model.market,
                provisioner = PROVISIONER,
                expectation = model.expectation ?: DEPOSIT_EXPECTATION,
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified(model.reason)))
        }

        private fun provideTestModels() = listOf(
            RejectedModel(
                steps = listOf(createDepositApprove(), createStep(type = EarnVaultStepType.REDEEM)),
                reason = "missing final step",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove()),
                reason = "missing final step",
            ),
            RejectedModel(
                steps = listOf(createDeposit(), createDepositApprove()),
                reason = "missing final step",
            ),
            RejectedModel(
                steps = listOf(createDeposit(), createDeposit()),
                reason = "unexpected step type DEPOSIT",
            ),
            RejectedModel(
                steps = listOf(
                    createStep(to = WETH, data = transferToProvisionerCalldata),
                    createDeposit(),
                ),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(to = WETH, data = transferCalldata)),
                reason = "unexpected target $WETH",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(to = STRANGER)),
                reason = "unexpected target $STRANGER",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(to = VAULT), createDeposit()),
                reason = "unexpected target $VAULT",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(spender = STRANGER), createDeposit()),
                reason = "unexpected spender",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(amount = BigDecimal.ONE), createDeposit()),
                reason = "unexpected amount",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDepositApprove(), createDeposit()),
                reason = "unexpected amount",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDepositApprove(amount = BigDecimal.ZERO), createDeposit()),
                reason = "unexpected amount",
            ),
            RejectedModel(
                steps = listOf(createStep(to = WETH, data = approveSelectorOnly), createDeposit()),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(to = WETH), createDeposit(data = depositCall(token = USDC))),
                reason = "unexpected target $WETH",
                market = createMarket(isWrapNative = false, wrappedTokenAddress = WETH, contractAddress = USDC),
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(to = USDC), createDeposit(data = depositCall(token = USDC))),
                reason = "unexpected token",
                market = createMarket(isWrapNative = true, wrappedTokenAddress = null, contractAddress = USDC),
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit()),
                reason = "unexpected token",
                market = createMarket(isWrapNative = false, wrappedTokenAddress = WETH, contractAddress = null),
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = depositCall(token = USDC))),
                reason = "unexpected token",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = depositCall(receiver = STRANGER))),
                reason = "unexpected receiver",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = redeemCall())),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = depositCall() + ByteArray(size = 32))),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = depositCall().copyOf(newSize = 100))),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(
                    createDepositApprove(),
                    createDeposit(
                        data = provisionerCall(
                            "8b6099db",
                            "ff" + addressWord(WETH).drop(2),
                            uintWord(AMOUNT_UNITS),
                            uintWord(AMOUNT_UNITS),
                            addressWord(RECEIVER),
                        ),
                    ),
                ),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = depositCall(spent = BigInteger.TWO))),
                reason = "unexpected amount",
            ),
            RejectedModel(
                steps = listOf(
                    createDepositApprove(amount = (AMOUNT_UNITS + BigInteger.ONE).toBigDecimal()),
                    createDeposit(),
                ),
                reason = "unexpected amount",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(amount = null), createDeposit()),
                reason = "unexpected amount",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = depositCall(receiver = ZERO_ADDRESS))),
                reason = "unexpected call",
                expectation = VaultBatchExpectation.Deposit(owner = ZERO_ADDRESS, amount = AMOUNT_UNITS),
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit(data = depositCall(token = ZERO_ADDRESS))),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit()),
                reason = "unexpected amount",
                expectation = VaultBatchExpectation.Deposit(owner = RECEIVER, amount = ABOVE_FLOOR),
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit()),
                reason = "missing final step",
                expectation = INSTANT_EXPECTATION,
            ),
            RejectedModel(
                steps = listOf(createStep(type = EarnVaultStepType.WRAP, to = WETH), createDeposit()),
                reason = "unexpected step type WRAP",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WithdrawalRejected {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN withdrawal outside its rule WHEN verify THEN rejected`(model: RejectedModel) {
            // Act
            val actual = verifier.verify(
                batch = createBatch(steps = model.steps, mode = model.mode),
                market = model.market,
                provisioner = PROVISIONER,
                expectation = model.expectation ?: VaultBatchExpectation.withdrawal(
                    mode = model.mode,
                    owner = RECEIVER,
                    minAmount = AMOUNT_UNITS,
                ),
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified(model.reason)))
        }

        private fun provideTestModels() = listOf(
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createDepositApprove(), createStep(type = EarnVaultStepType.REDEEM)),
                reason = "unexpected step type APPROVE",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REQUEST_REDEEM)),
                reason = "missing final step",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM, to = WETH, data = transferCalldata)),
                reason = "unexpected target $WETH",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(createStep(type = EarnVaultStepType.REQUEST_REDEEM, to = VAULT)),
                reason = "unexpected target $VAULT",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM)),
                reason = "missing final step",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = STRANGER, data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                reason = "unexpected target $STRANGER",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(createStep(to = VAULT), createStep(type = EarnVaultStepType.REQUEST_REDEEM)),
                reason = "unexpected call",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = approveSelectorOnly),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                reason = "unexpected call",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = transferToProvisionerCalldata),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                reason = "unexpected call",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = STRANGER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                reason = "unexpected spender",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(
                        to = VAULT,
                        data = approveCalldata(spender = PROVISIONER, amount = ABOVE_FLOOR.toBigDecimal()),
                    ),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                reason = "unexpected amount",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER, amount = null)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                reason = "unexpected amount",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER, amount = BigDecimal.ONE)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                reason = "unexpected amount",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM, data = requestRedeemCall(receiver = STRANGER)),
                ),
                reason = "unexpected receiver",
            ),
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(createStep(type = EarnVaultStepType.REQUEST_REDEEM, data = redeemCall())),
                reason = "unexpected call",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM, data = redeemCall(receiver = STRANGER))),
                reason = "unexpected receiver",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM, data = redeemCall(token = USDC))),
                reason = "unexpected token",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(
                    createStep(type = EarnVaultStepType.REDEEM, data = redeemCall(minOut = BELOW_FLOOR)),
                ),
                reason = "unexpected amount",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(
                    createStep(
                        type = EarnVaultStepType.WITHDRAW,
                        data = withdrawCall(minOut = BELOW_FLOOR, spent = ABOVE_FLOOR),
                    ),
                ),
                reason = "unexpected amount",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.WITHDRAW, data = redeemCall())),
                reason = "unexpected call",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM)),
                reason = "missing final step",
                expectation = DEPOSIT_EXPECTATION,
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM)),
                reason = "unexpected amount",
                expectation = VaultBatchExpectation.InstantWithdrawal(owner = RECEIVER, minAmount = ABOVE_FLOOR),
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM, data = redeemCall(receiver = ZERO_ADDRESS))),
                reason = "unexpected call",
                expectation = VaultBatchExpectation.InstantWithdrawal(owner = ZERO_ADDRESS, minAmount = AMOUNT_UNITS),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ModeRejected {

        @Test
        fun `GIVEN queued deposit WHEN verify THEN rejected`() {
            // Arrange
            val batch = createBatch(steps = listOf(createDepositApprove(), createDeposit()), mode = EarnVaultMode.QUEUED)

            // Act
            val actual = verifier.verify(
                batch = batch,
                market = createMarket(),
                provisioner = PROVISIONER,
                expectation = DEPOSIT_EXPECTATION,
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("unsupported mode QUEUED")))
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN withdrawal expectation of another mode WHEN verify THEN rejected`(model: RejectedModel) {
            // Act
            val actual = verifier.verify(
                batch = createBatch(steps = model.steps, mode = model.mode),
                market = createMarket(),
                provisioner = PROVISIONER,
                expectation = requireNotNull(model.expectation),
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified(model.reason)))
        }

        private fun provideTestModels() = listOf(
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM)),
                reason = "unsupported mode QUEUED",
                expectation = INSTANT_EXPECTATION,
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                steps = listOf(createStep(type = EarnVaultStepType.REQUEST_REDEEM)),
                reason = "unsupported mode INSTANT",
                expectation = QUEUED_EXPECTATION,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Expectation {

        @ParameterizedTest
        @EnumSource(EarnVaultMode::class)
        fun `GIVEN batch mode WHEN withdrawal THEN expectation of that mode`(mode: EarnVaultMode) {
            // Act
            val actual = VaultBatchExpectation.withdrawal(mode = mode, owner = RECEIVER, minAmount = AMOUNT_UNITS)

            // Assert
            val expected = when (mode) {
                EarnVaultMode.INSTANT -> VaultBatchExpectation.InstantWithdrawal(
                    owner = RECEIVER,
                    minAmount = AMOUNT_UNITS,
                )
                EarnVaultMode.QUEUED -> VaultBatchExpectation.QueuedWithdrawal(owner = RECEIVER)
            }
            assertThat(actual).isEqualTo(expected)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN expectation WHEN rule THEN rule of its operation`(model: RuleModel) {
            // Act
            val actual = model.expectation.rule

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            RuleModel(expectation = DEPOSIT_EXPECTATION, expected = VaultBatchRule.DEPOSIT),
            RuleModel(expectation = INSTANT_EXPECTATION, expected = VaultBatchRule.INSTANT_WITHDRAWAL),
            RuleModel(expectation = QUEUED_EXPECTATION, expected = VaultBatchRule.QUEUED_WITHDRAWAL),
        )
    }

    @Test
    fun `GIVEN batch without steps WHEN verify THEN rejected`() {
        // Act
        val actual = verifier.verify(
            batch = createBatch(steps = emptyList()),
            market = createMarket(),
            provisioner = PROVISIONER,
            expectation = INSTANT_EXPECTATION,
        )

        // Assert
        assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("missing final step")))
    }

    data class AcceptedModel(
        val name: String,
        val steps: List<EarnVaultStep>,
        val mode: EarnVaultMode = EarnVaultMode.INSTANT,
        val market: EarnVaultMarket = createMarket(),
        val provisioner: String = PROVISIONER,
        val expectation: VaultBatchExpectation = DEPOSIT_EXPECTATION,
    ) {
        override fun toString(): String = name
    }

    data class RejectedModel(
        val steps: List<EarnVaultStep>,
        val reason: String,
        val mode: EarnVaultMode = EarnVaultMode.INSTANT,
        val market: EarnVaultMarket = createMarket(),
        val expectation: VaultBatchExpectation? = null,
    ) {
        override fun toString(): String = reason
    }

    data class RuleModel(val expectation: VaultBatchExpectation, val expected: VaultBatchRule)

    private companion object {
        val DEPOSIT_EXPECTATION = VaultBatchExpectation.Deposit(owner = RECEIVER, amount = AMOUNT_UNITS)
        val ABOVE_FLOOR: BigInteger = AMOUNT_UNITS + BigInteger.ONE
        val BELOW_FLOOR: BigInteger = AMOUNT_UNITS - BigInteger.ONE
        val INSTANT_EXPECTATION = VaultBatchExpectation.InstantWithdrawal(owner = RECEIVER, minAmount = AMOUNT_UNITS)
        val QUEUED_EXPECTATION = VaultBatchExpectation.QueuedWithdrawal(owner = RECEIVER)
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

        fun String.uppercaseHex(): String = "0x" + removePrefix("0x").uppercase()
    }
}