package com.tangem.features.moneyaccount.main.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.usecase.AcceptMoneyAccountTermsUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.moneyaccount.main.component.MoneyAccountTermsComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class MoneyAccountTermsModelTest {

    private val urlOpener: UrlOpener = mockk(relaxUnitFun = true)
    private val callback: MoneyAccountTermsComponent.ModelCallback = mockk(relaxUnitFun = true)
    private val acceptMoneyAccountTermsUseCase: AcceptMoneyAccountTermsUseCase = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(urlOpener, callback, acceptMoneyAccountTermsUseCase, uiMessageSender, analyticsEventHandler)
    }

    @Test
    fun `GIVEN terms sheet WHEN model created THEN eur terms screen opened sent`() = runTest {
        // Act
        val model = createModel()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(MoneyAccountAnalyticsEvents.AccountTermsScreenOpened(MoneyAccountCurrency.EUR))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN terms documents WHEN model created THEN documents shown in the same order`() = runTest {
        // Act
        val model = createModel()

        // Assert
        val documents = model.uiState.value.termsDocuments.map { it.id to it.name }
        assertThat(documents).containsExactly(
            "doc-1" to "Terms and Conditions",
            "doc-2" to "Privacy Policy",
        ).inOrder()
        model.onDestroy()
    }

    @Test
    fun `GIVEN terms documents WHEN document clicked THEN its url opened`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.uiState.value.termsDocuments[1].onClick()

        // Assert
        verify(exactly = 1) { urlOpener.openUrl("https://example.com/privacy") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN terms sheet WHEN provider clicked THEN provider site opened`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.uiState.value.onProviderClick()

        // Assert
        verify(exactly = 1) { urlOpener.openUrl("https://www.moonpay.com") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN terms sheet WHEN dismissed THEN callback notified`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.uiState.value.onDismiss()

        // Assert
        verify(exactly = 1) { callback.onTermsDismiss() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN terms accepted WHEN agree clicked THEN all document ids sent and sheet dismissed`() = runTest {
        // Arrange
        coEvery {
            acceptMoneyAccountTermsUseCase(USER_WALLET_ID, ORDER_ID, listOf("doc-1", "doc-2"))
        } returns Unit.right()
        val model = createModel()

        // Act
        model.uiState.value.onAgreeClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { acceptMoneyAccountTermsUseCase(USER_WALLET_ID, ORDER_ID, listOf("doc-1", "doc-2")) }
        verify(exactly = 1) { callback.onTermsDismiss() }
        verify(exactly = 0) { uiMessageSender.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN terms acceptance fails WHEN agree clicked THEN error shown and sheet kept open`() = runTest {
        // Arrange
        coEvery {
            acceptMoneyAccountTermsUseCase(USER_WALLET_ID, ORDER_ID, any())
        } returns TangemPayApiError.ServerUnavailable.left()
        val model = createModel()

        // Act
        model.uiState.value.onAgreeClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isAgreeInProgress).isFalse()
        verify(exactly = 1) { uiMessageSender.send(any<DialogMessage>()) }
        verify(exactly = 0) { callback.onTermsDismiss() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN acceptance in progress WHEN agree clicked again THEN request sent once`() = runTest {
        // Arrange
        coEvery { acceptMoneyAccountTermsUseCase(USER_WALLET_ID, ORDER_ID, any()) } returns Unit.right()
        val model = createModel()

        // Act
        model.uiState.value.onAgreeClick()
        model.uiState.value.onAgreeClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { acceptMoneyAccountTermsUseCase(USER_WALLET_ID, ORDER_ID, any()) }
        model.onDestroy()
    }

    private fun TestScope.createModel() = MoneyAccountTermsModel(
        paramsContainer = MutableParamsContainer(
            MoneyAccountTermsComponent.Params(
                userWalletId = USER_WALLET_ID,
                orderId = ORDER_ID,
                termsDocuments = listOf(
                    TermsDocument(id = "doc-1", displayName = "Terms and Conditions", url = "https://example.com/terms"),
                    TermsDocument(id = "doc-2", displayName = "Privacy Policy", url = "https://example.com/privacy"),
                ),
                callback = callback,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        urlOpener = urlOpener,
        acceptMoneyAccountTermsUseCase = acceptMoneyAccountTermsUseCase,
        uiMessageSender = uiMessageSender,
        analyticsEventHandler = analyticsEventHandler,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "0123456789ABCDEF")
        const val ORDER_ID = "order-1"
    }
}