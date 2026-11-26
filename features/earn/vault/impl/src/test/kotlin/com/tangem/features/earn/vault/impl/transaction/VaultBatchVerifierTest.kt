package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.PROVISIONER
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
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStep
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.transferCalldata
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.transferToProvisionerCalldata
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal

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
                rule = model.rule,
                market = model.market,
                provisioner = model.provisioner,
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Right(Unit))
        }

        private fun provideTestModels() = listOf(
            AcceptedModel(
                name = "deposit approves WETH to the vault",
                rule = VaultBatchRule.DEPOSIT,
                steps = listOf(createDepositApprove(), createDeposit()),
            ),
            AcceptedModel(
                name = "deposit resets the approval first",
                rule = VaultBatchRule.DEPOSIT,
                steps = listOf(
                    createDepositApprove(amount = BigDecimal.ZERO),
                    createDepositApprove(),
                    createDeposit(),
                ),
            ),
            AcceptedModel(
                name = "deposit of a token approves the token itself",
                rule = VaultBatchRule.DEPOSIT,
                steps = listOf(createDepositApprove(to = USDC), createDeposit()),
                market = createMarket(isWrapNative = false, wrappedTokenAddress = null, contractAddress = USDC),
            ),
            AcceptedModel(
                name = "deposit with addresses in another case",
                rule = VaultBatchRule.DEPOSIT,
                steps = listOf(
                    createDepositApprove(to = WETH.uppercaseHex(), spender = VAULT),
                    createDeposit(to = PROVISIONER.uppercaseHex()),
                ),
                market = createMarket(wrappedTokenAddress = WETH),
            ),
            AcceptedModel(
                name = "deposit with the vault spender in another case",
                rule = VaultBatchRule.DEPOSIT,
                steps = listOf(createDepositApprove(spender = VAULT.uppercaseHex()), createDeposit()),
            ),
            AcceptedModel(
                name = "instant redeem",
                mode = EarnVaultMode.INSTANT,
                rule = VaultBatchRule.INSTANT_WITHDRAWAL,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM)),
            ),
            AcceptedModel(
                name = "instant withdraw",
                mode = EarnVaultMode.INSTANT,
                rule = VaultBatchRule.INSTANT_WITHDRAWAL,
                steps = listOf(createStep(type = EarnVaultStepType.WITHDRAW)),
            ),
            AcceptedModel(
                name = "queued request without approval",
                mode = EarnVaultMode.QUEUED,
                rule = VaultBatchRule.QUEUED_WITHDRAWAL,
                steps = listOf(createStep(type = EarnVaultStepType.REQUEST_REDEEM)),
            ),
            AcceptedModel(
                name = "queued request approves the vault units to the provisioner",
                mode = EarnVaultMode.QUEUED,
                rule = VaultBatchRule.QUEUED_WITHDRAWAL,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
            ),
            AcceptedModel(
                name = "queued approval on the vault in another case",
                mode = EarnVaultMode.QUEUED,
                rule = VaultBatchRule.QUEUED_WITHDRAWAL,
                steps = listOf(
                    createStep(to = VAULT.uppercaseHex(), data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
            ),
            AcceptedModel(
                name = "provisioner read in upper case",
                mode = EarnVaultMode.QUEUED,
                rule = VaultBatchRule.QUEUED_WITHDRAWAL,
                steps = listOf(
                    createStep(to = VAULT, data = approveCalldata(spender = PROVISIONER)),
                    createStep(type = EarnVaultStepType.REQUEST_REDEEM),
                ),
                provisioner = PROVISIONER.uppercaseHex(),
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
                rule = VaultBatchRule.DEPOSIT,
                market = model.market,
                provisioner = PROVISIONER,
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
                steps = listOf(createStep(to = WETH, data = approveSelectorOnly), createDeposit()),
                reason = "unexpected call",
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(to = WETH), createDeposit()),
                reason = "unexpected target $WETH",
                market = createMarket(isWrapNative = false, wrappedTokenAddress = WETH, contractAddress = USDC),
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(to = USDC), createDeposit()),
                reason = "unexpected target $USDC",
                market = createMarket(isWrapNative = true, wrappedTokenAddress = null, contractAddress = USDC),
            ),
            RejectedModel(
                steps = listOf(createDepositApprove(), createDeposit()),
                reason = "unexpected target $WETH",
                market = createMarket(isWrapNative = false, wrappedTokenAddress = WETH, contractAddress = null),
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
                rule = VaultBatchRule.forWithdrawal(model.mode),
                market = model.market,
                provisioner = PROVISIONER,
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
                rule = VaultBatchRule.DEPOSIT,
                market = createMarket(),
                provisioner = PROVISIONER,
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("unsupported mode QUEUED")))
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN withdrawal rule of another mode WHEN verify THEN rejected`(model: RejectedModel) {
            // Act
            val actual = verifier.verify(
                batch = createBatch(steps = model.steps, mode = model.mode),
                rule = model.rule,
                market = createMarket(),
                provisioner = PROVISIONER,
            )

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified(model.reason)))
        }

        private fun provideTestModels() = listOf(
            RejectedModel(
                mode = EarnVaultMode.QUEUED,
                rule = VaultBatchRule.INSTANT_WITHDRAWAL,
                steps = listOf(createStep(type = EarnVaultStepType.REDEEM)),
                reason = "unsupported mode QUEUED",
            ),
            RejectedModel(
                mode = EarnVaultMode.INSTANT,
                rule = VaultBatchRule.QUEUED_WITHDRAWAL,
                steps = listOf(createStep(type = EarnVaultStepType.REQUEST_REDEEM)),
                reason = "unsupported mode INSTANT",
            ),
        )
    }

    @Nested
    inner class ForWithdrawal {

        @ParameterizedTest
        @EnumSource(EarnVaultMode::class)
        fun `GIVEN batch mode WHEN forWithdrawal THEN rule of that mode`(mode: EarnVaultMode) {
            // Act
            val actual = VaultBatchRule.forWithdrawal(mode)

            // Assert
            val expected = when (mode) {
                EarnVaultMode.INSTANT -> VaultBatchRule.INSTANT_WITHDRAWAL
                EarnVaultMode.QUEUED -> VaultBatchRule.QUEUED_WITHDRAWAL
            }
            assertThat(actual).isEqualTo(expected)
        }
    }

    @Test
    fun `GIVEN batch without steps WHEN verify THEN rejected`() {
        // Act
        val actual = verifier.verify(
            batch = createBatch(steps = emptyList()),
            rule = VaultBatchRule.INSTANT_WITHDRAWAL,
            market = createMarket(),
            provisioner = PROVISIONER,
        )

        // Assert
        assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("missing final step")))
    }

    data class AcceptedModel(
        val name: String,
        val rule: VaultBatchRule,
        val steps: List<EarnVaultStep>,
        val mode: EarnVaultMode = EarnVaultMode.INSTANT,
        val market: EarnVaultMarket = createMarket(),
        val provisioner: String = PROVISIONER,
    ) {
        override fun toString(): String = name
    }

    data class RejectedModel(
        val steps: List<EarnVaultStep>,
        val reason: String,
        val mode: EarnVaultMode = EarnVaultMode.INSTANT,
        val rule: VaultBatchRule = VaultBatchRule.DEPOSIT,
        val market: EarnVaultMarket = createMarket(),
    ) {
        override fun toString(): String = reason
    }

    private companion object {
        fun String.uppercaseHex(): String = "0x" + removePrefix("0x").uppercase()
    }
}