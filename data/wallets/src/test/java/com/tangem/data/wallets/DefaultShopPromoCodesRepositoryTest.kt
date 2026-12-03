package com.tangem.data.wallets

import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class DefaultShopPromoCodesRepositoryTest {

    private lateinit var repository: DefaultShopPromoCodesRepository

    @BeforeEach
    fun setUp() {
        val appPreferencesStore = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
        )
        repository = DefaultShopPromoCodesRepository(appPreferencesStore = appPreferencesStore)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SaveExtraPromoCodes {

        @Test
        fun `GIVEN no stored codes WHEN save both THEN both returned`() = runTest {
            // Act
            repository.saveExtraPromoCodes(ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP"))

            // Assert
            assertThat(repository.getExtraPromoCodes())
                .isEqualTo(ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP"))
        }

        @Test
        fun `GIVEN both codes stored WHEN save new extra only THEN extra replaced and delivery kept`() = runTest {
            // Arrange
            repository.saveExtraPromoCodes(ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP"))

            // Act
            repository.saveExtraPromoCodes(ShopExtraPromoCodes(extra = "EXTRA5"))

            // Assert
            assertThat(repository.getExtraPromoCodes())
                .isEqualTo(ShopExtraPromoCodes(extra = "EXTRA5", delivery = "FREESHIP"))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetExtraPromoCodes {

        @Test
        fun `GIVEN nothing saved WHEN get THEN no codes`() = runTest {
            // Act
            val actual = repository.getExtraPromoCodes()

            // Assert
            assertThat(actual).isEqualTo(ShopExtraPromoCodes())
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RemoveExtraPromoCodes {

        @Test
        fun `GIVEN sent codes still stored WHEN remove them THEN no codes left`() = runTest {
            // Arrange
            val sent = ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP")
            repository.saveExtraPromoCodes(sent)

            // Act
            repository.removeExtraPromoCodes(sent)

            // Assert
            assertThat(repository.getExtraPromoCodes()).isEqualTo(ShopExtraPromoCodes())
        }

        @Test
        fun `GIVEN extra replaced while the shop loaded WHEN remove sent codes THEN the new extra survives`() =
            runTest {
                // Arrange
                val sent = ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP")
                repository.saveExtraPromoCodes(sent)
                repository.saveExtraPromoCodes(ShopExtraPromoCodes(extra = "EXTRA5"))

                // Act
                repository.removeExtraPromoCodes(sent)

                // Assert
                assertThat(repository.getExtraPromoCodes()).isEqualTo(ShopExtraPromoCodes(extra = "EXTRA5"))
            }

        @Test
        fun `GIVEN delivery code arrived after sending extra WHEN remove sent codes THEN delivery kept`() = runTest {
            // Arrange
            val sent = ShopExtraPromoCodes(extra = "SEEDLESS")
            repository.saveExtraPromoCodes(sent)
            repository.saveExtraPromoCodes(ShopExtraPromoCodes(delivery = "FREESHIP"))

            // Act
            repository.removeExtraPromoCodes(sent)

            // Assert
            assertThat(repository.getExtraPromoCodes()).isEqualTo(ShopExtraPromoCodes(delivery = "FREESHIP"))
        }
    }
}