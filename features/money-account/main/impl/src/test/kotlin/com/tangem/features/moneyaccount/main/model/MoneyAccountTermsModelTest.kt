package com.tangem.features.moneyaccount.main.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.moneyaccount.main.component.MoneyAccountTermsComponent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class MoneyAccountTermsModelTest {

    private val urlOpener: UrlOpener = mockk(relaxUnitFun = true)
    private val callback: MoneyAccountTermsComponent.ModelCallback = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(urlOpener, callback)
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
    fun `GIVEN terms sheet WHEN dismissed THEN callback notified`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.uiState.value.onDismiss()

        // Assert
        verify(exactly = 1) { callback.onTermsDismiss() }
        model.onDestroy()
    }

    private fun TestScope.createModel() = MoneyAccountTermsModel(
        paramsContainer = MutableParamsContainer(
            MoneyAccountTermsComponent.Params(
                userWalletId = USER_WALLET_ID,
                orderId = "order-1",
                termsDocuments = listOf(
                    TermsDocument(id = "doc-1", displayName = "Terms and Conditions", url = "https://example.com/terms"),
                    TermsDocument(id = "doc-2", displayName = "Privacy Policy", url = "https://example.com/privacy"),
                ),
                callback = callback,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        urlOpener = urlOpener,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "0123456789ABCDEF")
    }
}