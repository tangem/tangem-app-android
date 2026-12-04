package com.tangem.features.earn.vault.impl.session

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultWithdrawRowsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN mode and period WHEN vaultWithdrawRows THEN period row and notice`(model: RowsModel) {
        // Act
        val actual = vaultWithdrawRows(model.mode, model.withdrawalHours, EXPECTED_AMOUNT)

        // Assert
        assertThat(actual).isEqualTo(
            VaultWithdrawRows(
                rows = listOf(
                    EarnRow(
                        label = resourceReference(R.string.earn_withdrawal_result_period),
                        value = EarnValue.Text(model.period),
                    ),
                ),
                period = model.period,
                notice = model.notice,
            ),
        )
    }

    private fun provideTestModels(): List<RowsModel> {
        val instant = resourceReference(R.string.earn_product_details_usually_instant)
        return listOf(
            RowsModel(
                mode = EarnVaultMode.INSTANT,
                withdrawalHours = WITHDRAWAL_HOURS,
                period = instant,
                notice = resourceReference(
                    R.string.earn_vault_withdrawal_instant_notice,
                    wrappedList(EXPECTED_AMOUNT),
                ),
            ),
            RowsModel(
                mode = EarnVaultMode.QUEUED,
                withdrawalHours = WITHDRAWAL_HOURS,
                period = pluralReference(
                    R.plurals.earn_vault_withdrawal_period_up_to,
                    WITHDRAWAL_HOURS,
                    wrappedList(WITHDRAWAL_HOURS),
                ),
                notice = pluralReference(
                    R.plurals.earn_vault_withdrawal_queued_notice,
                    WITHDRAWAL_HOURS,
                    wrappedList(WITHDRAWAL_HOURS),
                ),
            ),
            RowsModel(mode = EarnVaultMode.QUEUED, withdrawalHours = 0, period = instant, notice = null),
        )
    }

    data class RowsModel(
        val mode: EarnVaultMode,
        val withdrawalHours: Int,
        val period: TextReference,
        val notice: TextReference?,
    )

    private companion object {
        const val WITHDRAWAL_HOURS = 48
        const val EXPECTED_AMOUNT = "1.5 ETH"
    }
}