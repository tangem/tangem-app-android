package com.tangem.features.tangempay.orderCard.impl.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.orderCard.api.TangemPayOrderCardIntent
import com.tangem.features.tangempay.orderCard.impl.TangemPayOrderCardSuccessComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class TangemPayOrderCardSuccessModelTest : TangemPayModelTestBase() {

    private val onFinish: () -> Unit = mockk(relaxed = true)

    @Test
    fun `GIVEN the issue intent WHEN model created THEN the button label is Show card`() = runTest {
        // Act
        val model = createModel(intent = TangemPayOrderCardIntent.Issue)

        // Assert
        assertThat(model.state.value.buttonText)
            .isEqualTo(resourceReference(R.string.tangempay_order_success_show_card))
        model.onDestroy()
    }

    @Test
    fun `GIVEN the reissue intent WHEN model created THEN the button label is Close`() = runTest {
        // Act
        val model = createModel(intent = reissueIntent())

        // Assert
        assertThat(model.state.value.buttonText).isEqualTo(resourceReference(R.string.common_close))
        model.onDestroy()
    }

    @Test
    fun `GIVEN any intent WHEN the button is clicked THEN the order flow is finished`() = runTest {
        // Arrange
        val model = createModel(intent = reissueIntent())

        // Act
        model.state.value.onFinishClick()

        // Assert
        verify(exactly = 1) { onFinish() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN delivery date toggle off WHEN model created THEN the email note is shown`() = runTest {
        // Act
        val model = createModel(intent = TangemPayOrderCardIntent.Issue, isPlasticDeliveryDateEnabled = false)

        // Assert
        assertThat(model.state.value.email).isEqualTo(EMAIL)
        model.onDestroy()
    }

    @Test
    fun `GIVEN delivery date toggle on WHEN model created THEN the email note is hidden`() = runTest {
        // Act
        val model = createModel(intent = reissueIntent(), isPlasticDeliveryDateEnabled = true)

        // Assert
        assertThat(model.state.value.email).isNull()
        model.onDestroy()
    }

    private fun reissueIntent() = TangemPayOrderCardIntent.ReissuePlastic(
        sourceProductInstanceId = "pi_1",
        sourceCardId = "card_1",
        deliveryEtaMaxBusinessDays = ETA_DAYS,
    )

    private fun TestScope.createModel(
        intent: TangemPayOrderCardIntent,
        isPlasticDeliveryDateEnabled: Boolean = false,
    ) = TangemPayOrderCardSuccessModel(
        paramsContainer = MutableParamsContainer(
            TangemPayOrderCardSuccessComponent.Params(
                deliveryEtaMaxBusinessDays = ETA_DAYS,
                email = EMAIL,
                intent = intent,
                onFinish = onFinish,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        analytics = analytics,
        tangemPayFeatureToggles = mockk {
            every { this@mockk.isPlasticDeliveryDateEnabled } returns isPlasticDeliveryDateEnabled
        },
    )

    private companion object {
        const val ETA_DAYS = 20
        const val EMAIL = "panampalmer@gmail.com"
    }
}