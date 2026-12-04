package com.tangem.core.analytics.handlers.appsflyer

import com.tangem.core.analytics.api.AppsFlyerResponseHandler
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

internal class AppsFlyerLogClientTest {

    @Test
    fun `GIVEN response handlers WHEN the mock client is created THEN it reports the response at once`() {
        // Arrange
        val responseHandler: AppsFlyerResponseHandler = mockk(relaxUnitFun = true)

        // Act
        AppsFlyerLogClient(responseHandlers = setOf(responseHandler))

        // Assert
        verify(exactly = 1) { responseHandler.onResponded() }
    }
}