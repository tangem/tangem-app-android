package com.tangem.features.jointaccount.main.model

import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import com.tangem.features.jointaccount.main.JointAccountMembersComponent
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class JointAccountMembersFlowModelTest {

    private val router: Router = mockk(relaxed = true)
    private val alert: JointAccountCompromisedAlert = mockk(relaxed = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(router, alert)
    }

    @Test
    fun `GIVEN compromised account WHEN reported THEN the flow closes with the alert shown`() {
        // Arrange
        val model = createModel()

        // Act
        model.onCompromised()

        // Assert
        verify(exactly = 1) { router.pop(any()) }
        verify(exactly = 1) { alert.show(userWalletId = USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN compromise seen by both screens WHEN reported twice THEN left once with one alert`() {
        // Arrange
        val model = createModel()

        // Act
        model.onCompromised()
        model.onCompromised()

        // Assert
        verify(exactly = 1) { router.pop(any()) }
        verify(exactly = 1) { alert.show(userWalletId = any()) }
    }

    private fun createModel() = JointAccountMembersFlowModel(
        paramsContainer = MutableParamsContainer(
            JointAccountMembersComponent.Params(userWalletId = USER_WALLET_ID, cryptoAccountId = null),
        ),
        dispatchers = TestingCoroutineDispatcherProvider(),
        router = router,
        jointAccountCompromisedAlert = alert,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}