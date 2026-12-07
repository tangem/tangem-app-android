package com.tangem.core.ui.components

import androidx.compose.ui.graphics.Color
import com.google.accompanist.systemuicontroller.SystemUiController
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class SystemBarsIconsControllerTest {

    private val systemUiController: SystemUiController = mockk(relaxed = true)

    private lateinit var controller: SystemBarsIconsController

    @BeforeEach
    fun setUp() {
        clearMocks(systemUiController)
        controller = SystemBarsIconsController(systemUiController)
    }

    @Test
    fun `GIVEN screen holds icons WHEN theme applied THEN system bars are not written`() {
        // Arrange
        controller.setIcons(darkIcons = false, isNavigationBarContrastEnforced = false)
        clearMocks(systemUiController)

        // Act
        controller.applyTheme(isDarkTheme = false)

        // Assert
        verify(exactly = 0) { systemUiController.setSystemBarsColor(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN screen released its icons WHEN theme applied THEN theme icons are written`() {
        // Arrange
        controller.setIcons(darkIcons = false, isNavigationBarContrastEnforced = false)
        controller.restoreIcons(isDarkTheme = false)
        clearMocks(systemUiController)

        // Act
        controller.applyTheme(isDarkTheme = false)

        // Assert
        verify(exactly = 1) {
            systemUiController.setSystemBarsColor(
                color = Color.Transparent,
                darkIcons = true,
                isNavigationBarContrastEnforced = false,
                transformColorForLightContent = any(),
            )
        }
    }
}