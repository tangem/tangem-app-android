package com.tangem.features.earn.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnEntryStart
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.earn.product.api.navigation.EarnFinishedTxRoute
import com.tangem.features.earn.product.api.navigation.EarnFlowRoute
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.navigation.EarnPickerRoute
import com.tangem.features.earn.product.api.navigation.EarnRoute
import com.tangem.features.earn.product.api.session.EarnActionInput
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnEntryInitialRouteTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN entry start WHEN toInitialRoute THEN initial route matches`(model: InitialRouteModel) {
        // Act
        val actual = model.start.toInitialRoute(flowActionOf = { productId, actionId ->
            UNWRAP.takeIf { productId == VAULT && actionId == UNWRAP.id }
        })

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        InitialRouteModel(
            start = EarnEntryStart.Picker(),
            expected = EarnPickerRoute(preselected = null, shouldRedirectToActive = false),
        ),
        InitialRouteModel(
            start = EarnEntryStart.Picker(preselected = LENDING),
            expected = EarnPickerRoute(preselected = LENDING, shouldRedirectToActive = false),
        ),
        InitialRouteModel(
            start = EarnEntryStart.Info(productId = LENDING),
            expected = EarnInfoRoute(productId = LENDING),
        ),
        InitialRouteModel(
            start = EarnEntryStart.Flow(productId = VAULT, actionId = UNWRAP.id),
            expected = EarnFlowRoute(productId = VAULT, action = UNWRAP),
        ),
        InitialRouteModel(
            start = EarnEntryStart.Flow(productId = VAULT, actionId = "unknown"),
            expected = EarnInfoRoute(productId = VAULT),
        ),
        InitialRouteModel(
            start = EarnEntryStart.FinishedTx(transactionId = "tx-1"),
            expected = EarnFinishedTxRoute(transactionId = "tx-1"),
        ),
        InitialRouteModel(
            start = EarnEntryStart.Product(productId = VAULT),
            expected = EarnPickerRoute(preselected = VAULT, shouldRedirectToActive = true),
        ),
        InitialRouteModel(
            start = EarnEntryStart.Auto,
            expected = EarnPickerRoute(preselected = null, shouldRedirectToActive = true),
        ),
    )

    internal data class InitialRouteModel(val start: EarnEntryStart, val expected: EarnRoute) {
        override fun toString(): String = start.toString()
    }

    private companion object {
        val LENDING = EarnProductId("lending")
        val VAULT = EarnProductId("vault:gteth")
        val UNWRAP = object : EarnFlowAction {
            override val id: String = "unwrap"
            override val label: TextReference = TextReference.EMPTY
            override val input: EarnActionInput = EarnActionInput.None
            override val isGaslessAllowed: Boolean = false
            override fun title(productTitle: TextReference): TextReference = label
            override fun toString(): String = id
        }
    }
}