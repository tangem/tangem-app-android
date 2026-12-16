package com.tangem.tap.common.analytics

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.tangem.core.analytics.api.AnalyticsUserPropertiesHandler
import com.tangem.google.GoogleServicesHelper
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GoogleServicesUserPropertySetterTest {

    private val context: Context = mockk()
    private val userPropertiesHandler: AnalyticsUserPropertiesHandler = mockk(relaxed = true)

    private val setter = GoogleServicesUserPropertySetter(context, userPropertiesHandler)

    @BeforeAll
    fun mockHelper() {
        mockkObject(GoogleServicesHelper)
    }

    @AfterAll
    fun unmockHelper() {
        unmockkObject(GoogleServicesHelper)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(userPropertiesHandler)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN Google services status WHEN set THEN its value is set as user property`(model: SetModel) {
        // Arrange
        every { GoogleServicesHelper.getGoogleServicesStatus(context) } returns model.status

        // Act
        setter.set()

        // Assert
        verify(exactly = 1) { userPropertiesHandler.setUserProperties(mapOf("google_services" to model.expected)) }
    }

    data class SetModel(val status: Int, val expected: String)

    private fun provideTestModels() = listOf(
        SetModel(status = ConnectionResult.SUCCESS, expected = "available"),
        SetModel(status = ConnectionResult.SERVICE_MISSING, expected = "missing"),
        SetModel(status = ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED, expected = "update_required"),
        SetModel(status = ConnectionResult.SERVICE_UPDATING, expected = "updating"),
        SetModel(status = ConnectionResult.SERVICE_DISABLED, expected = "disabled"),
        SetModel(status = ConnectionResult.SERVICE_INVALID, expected = "invalid"),
        SetModel(status = ConnectionResult.INTERNAL_ERROR, expected = "unknown"),
    )
}