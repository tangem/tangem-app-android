package com.tangem.data.collectibles.vault

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.config.ApiEnvironment
import com.tangem.core.remote.config.ApiEnvironmentConfig
import com.tangem.core.remote.config.managers.ApiConfigsManager
import com.tangem.grow.datasource.config.Collectibles
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class CollectiblesGachaVaultProgramIdProviderTest {

    @Test
    fun `GIVEN Collectibles on PROD WHEN get THEN returns the prod program`() = runTest {
        // Arrange
        val provider = CollectiblesGachaVaultProgramIdProvider(createApiConfigsManager(ApiEnvironment.PROD))

        // Act
        val actual = provider.get()

        // Assert
        assertThat(actual).isEqualTo(PROD_PROGRAM_ID)
    }

    @Test
    fun `GIVEN Collectibles on DEV WHEN get THEN returns the dev program`() = runTest {
        // Arrange
        val provider = CollectiblesGachaVaultProgramIdProvider(createApiConfigsManager(ApiEnvironment.DEV))

        // Act
        val actual = provider.get()

        // Assert
        assertThat(actual).isEqualTo(DEV_PROGRAM_ID)
    }

    private fun createApiConfigsManager(environment: ApiEnvironment): ApiConfigsManager = mockk {
        every { initializedState } returns MutableStateFlow(true)
        every { getEnvironmentConfig(Collectibles.ID) } returns ApiEnvironmentConfig(
            environment = environment,
            baseUrl = "https://collectibles.test/",
        )
    }

    private companion object {
        const val PROD_PROGRAM_ID = "AQEdKVxXZ8UCVP9WNEoiVgnCMpDy5JcQgbSnvVU5sbLk"
        const val DEV_PROGRAM_ID = "AQEdKVxXZ8UCVP9WNEoiVgnCMpDy5JcQgbSnvVU5sbLk"
    }
}