package com.tangem.features.walletconnect.transaction.ui.blockaid

import com.domain.blockaid.models.transaction.CheckTransactionResult
import com.domain.blockaid.models.transaction.SimulationResult
import com.domain.blockaid.models.transaction.ValidationResult
import com.domain.blockaid.models.transaction.simultation.AmountInfo
import com.domain.blockaid.models.transaction.simultation.ApproveInfo
import com.domain.blockaid.models.transaction.simultation.SimulationData
import com.domain.blockaid.models.transaction.simultation.TokenInfo
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.tokens.model.Amount
import com.tangem.domain.walletconnect.model.WcApprovedAmount
import com.tangem.features.walletconnect.transaction.entity.approve.WcSpendAllowanceUM
import com.tangem.features.walletconnect.transaction.entity.blockaid.WcEstimatedWalletChangeUM
import com.tangem.features.walletconnect.transaction.entity.blockaid.WcEstimatedWalletChangesUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import com.tangem.core.ui.R as CoreUiR

internal class WcSendAndReceiveBlockAidUiConverterTest {

    private val converter = WcSendAndReceiveBlockAidUiConverter()

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NotDecodedApprove {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN fungible approve WHEN convert THEN approve row shows allowance and spender`(
            model: FungibleApproveModel,
        ) {
            // Arrange
            val input = createInput(SimulationData.Approve(items = listOf(model.approve)))

            // Act
            val actual = converter.convert(input)

            // Assert
            val expected = WcEstimatedWalletChangesUM(items = persistentListOf(approveRow(model.expectedDescription)))
            assertThat(actual.estimatedWalletChanges).isEqualTo(expected)
            assertThat(actual.spendAllowance).isNull()
        }

        private fun provideTestModels() = listOf(
            FungibleApproveModel(
                approve = usdcApprove(approvedAmount = null, isUnlimited = true),
                expectedDescription = combinedReference(
                    wrappedList(resourceReference(R.string.wc_common_unlimited), stringReference(" USDC")),
                ),
            ),
            FungibleApproveModel(
                approve = usdcApprove(approvedAmount = BigDecimal.TEN, isUnlimited = false),
                expectedDescription = stringReference("${BigDecimal.TEN.format { crypto("", usdc.decimals) }} USDC"),
            ),
            FungibleApproveModel(
                approve = usdcApprove(approvedAmount = null, isUnlimited = false),
                expectedDescription = stringReference("USDC"),
            ),
        )

        @Test
        fun `GIVEN approves of several tokens WHEN convert THEN every token has its own row`() {
            // Arrange
            val usdt = TokenInfo(chainId = 1, logoUrl = "usdt", symbol = "USDT", decimals = 6)
            val usdtApprove = ApproveInfo.Amount(
                approvedAmount = null,
                isUnlimited = true,
                tokenInfo = usdt,
                spenderAddress = SPENDER,
            )
            val simulation = SimulationData.Approve(
                items = listOf(usdcApprove(approvedAmount = BigDecimal.TEN, isUnlimited = false), usdtApprove),
            )

            // Act
            val actual = converter.convert(createInput(simulation))

            // Assert
            val expected = WcEstimatedWalletChangesUM(
                items = persistentListOf(
                    approveRow(stringReference("${BigDecimal.TEN.format { crypto("", usdc.decimals) }} USDC")),
                    approveRow(
                        description = combinedReference(
                            wrappedList(resourceReference(R.string.wc_common_unlimited), stringReference(" USDT")),
                        ),
                        tokenIconUrl = usdt.logoUrl,
                    ),
                ),
            )
            assertThat(actual.estimatedWalletChanges).isEqualTo(expected)
        }

        @Test
        fun `GIVEN approve with outgoing transfer WHEN convert THEN approve row precedes send row`() {
            // Arrange
            val ethToken = TokenInfo(chainId = 1, logoUrl = "eth", symbol = "ETH", decimals = 18)
            val simulation = SimulationData.Approve(
                items = listOf(usdcApprove(approvedAmount = null, isUnlimited = false)),
                send = listOf(AmountInfo.FungibleTokens(amount = BigDecimal("5"), token = ethToken)),
            )

            // Act
            val actual = converter.convert(createInput(simulation))

            // Assert
            val expected = WcEstimatedWalletChangesUM(
                items = persistentListOf(
                    approveRow(stringReference("USDC")),
                    WcEstimatedWalletChangeUM(
                        iconRes = CoreUiR.drawable.ic_send_new_24,
                        title = resourceReference(R.string.common_send),
                        description = stringReference(
                            "${StringsSigns.MINUS} ${BigDecimal("5").format { crypto("", 18) }} ETH",
                        ),
                        tokenIconUrl = "eth",
                    ),
                ),
            )
            assertThat(actual.estimatedWalletChanges).isEqualTo(expected)
        }

        @Test
        fun `GIVEN nft approve WHEN convert THEN nft approve row and no spend allowance`() {
            // Arrange
            val simulation = SimulationData.Approve(
                items = listOf(ApproveInfo.NonFungibleToken(name = "Punk", logoUrl = "punk")),
            )

            // Act
            val actual = converter.convert(createInput(simulation))

            // Assert
            val expected = WcEstimatedWalletChangesUM(
                items = persistentListOf(
                    WcEstimatedWalletChangeUM(
                        iconRes = CoreUiR.drawable.img_approvale_new_24,
                        title = TextReference.Res(R.string.common_approve),
                        description = stringReference("Punk"),
                        tokenIconUrl = "punk",
                    ),
                ),
            )
            assertThat(actual.estimatedWalletChanges).isEqualTo(expected)
            assertThat(actual.spendAllowance).isNull()
        }

        private fun approveRow(description: TextReference, tokenIconUrl: String? = usdc.logoUrl) =
            WcEstimatedWalletChangeUM(
                iconRes = CoreUiR.drawable.img_approvale_new_24,
                title = TextReference.Res(R.string.common_approve),
                description = description,
                tokenIconUrl = tokenIconUrl,
                subtitle = combinedReference(
                    wrappedList(resourceReference(R.string.common_to), stringReference(" 0xa2d0379b...98a32201")),
                ),
            )
    }

    @Test
    fun `GIVEN fungible approve and decoded calldata WHEN convert THEN only editable spend allowance is shown`() {
        // Arrange
        val simulation = SimulationData.Approve(items = listOf(usdcApprove(approvedAmount = null, isUnlimited = true)))
        val approvedAmount = WcApprovedAmount(
            amount = Amount(currencySymbol = usdc.symbol, value = BigDecimal.TEN, decimals = usdc.decimals),
            logoUrl = usdc.logoUrl,
            chainId = null,
        )

        // Act
        val actual = converter.convert(createInput(simulation, approvedAmount))

        // Assert
        val expected = WcSpendAllowanceUM(
            amountValue = BigDecimal.TEN,
            isUnlimited = false,
            amountText = TextReference.Str(BigDecimal.TEN.amountText()),
            tokenSymbol = usdc.symbol,
            tokenImageUrl = usdc.logoUrl,
            networkIconRes = null,
            onLearnMoreClicked = onLearnMoreClick,
        )
        assertThat(actual.spendAllowance).isEqualTo(expected)
        assertThat(actual.estimatedWalletChanges).isNull()
    }

    internal data class FungibleApproveModel(val approve: ApproveInfo.Amount, val expectedDescription: TextReference)

    private fun createInput(simulation: SimulationData, approvedAmount: WcApprovedAmount? = null) =
        WcSendAndReceiveBlockAidUiConverter.Input(
            result = CheckTransactionResult(
                validation = ValidationResult.SAFE,
                description = null,
                simulation = SimulationResult.Success(simulation),
            ),
            approvedAmount = approvedAmount,
            onApproveLearnMoreClick = onLearnMoreClick,
        )

    private companion object {
        const val SPENDER = "0xa2d0379bf274a2a5f92b300e5cba236f98a32201"
        val onLearnMoreClick: () -> Unit = {}
        val usdc = TokenInfo(chainId = 1, logoUrl = "usdc", symbol = "USDC", decimals = 6)

        fun usdcApprove(approvedAmount: BigDecimal?, isUnlimited: Boolean) = ApproveInfo.Amount(
            approvedAmount = approvedAmount,
            isUnlimited = isUnlimited,
            tokenInfo = usdc,
            spenderAddress = SPENDER,
        )
    }
}