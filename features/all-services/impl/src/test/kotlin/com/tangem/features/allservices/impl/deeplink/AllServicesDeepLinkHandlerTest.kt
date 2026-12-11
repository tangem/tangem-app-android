package com.tangem.features.allservices.impl.deeplink

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.features.allservices.api.AllServicesCategory
import com.tangem.features.allservices.api.AllServicesFeatureEntry
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AllServicesDeepLinkHandlerTest {

    private val router: Router = mockk(relaxed = true)
    private val toggles: AllServicesFeatureToggles = mockk()

    private val handler = AllServicesDeepLinkHandler(allServicesFeatureToggles = toggles)

    @BeforeEach
    fun resetMocks() {
        clearMocks(router, toggles)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the All Services toggle WHEN isEnabled is read THEN it follows the toggle`(isToggleEnabled: Boolean) {
        // Arrange
        every { toggles.isAllServicesEnabled } returns isToggleEnabled

        // Act
        val actual = handler.isEnabled

        // Assert
        assertThat(actual).isEqualTo(isToggleEnabled)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a category param WHEN handled THEN the catalog opens scrolled to it`(model: CategoryModel) {
        // Act
        val stack = handleOver(stack = listOf(OtherEntry), queryParams = model.queryParams)

        // Assert
        assertThat(stack).containsExactly(OtherEntry, AllServicesFeatureEntry(category = model.expected)).inOrder()
    }

    @Test
    fun `GIVEN the catalog is open under another screen WHEN handled THEN that copy is replaced by the new one`() {
        // Arrange
        val opened = listOf(OtherEntry, AllServicesFeatureEntry(), AnotherEntry)

        // Act
        val stack = handleOver(stack = opened, queryParams = mapOf("category" to "invest"))

        // Assert
        assertThat(stack)
            .containsExactly(OtherEntry, AllServicesFeatureEntry(category = AllServicesCategory.Invest))
            .inOrder()
    }

    private fun handleOver(stack: List<Route>, queryParams: Map<String, String>): List<Route> {
        val transformer = slot<(List<Route>) -> List<Route>>()
        every { router.navigate(transformer = capture(transformer), onComplete = any()) } returns Unit

        handler.handle(createRequest(queryParams))

        verify(exactly = 1) { router.navigate(transformer = any(), onComplete = any()) }
        return transformer.captured(stack)
    }

    private fun createRequest(queryParams: Map<String, String>) = DeepLinkRequest(
        uri = mockk<Uri>(),
        queryParams = queryParams,
        scope = mockk<CoroutineScope>(),
        isFromOnNewIntent = false,
        router = router,
    )

    data class CategoryModel(val queryParams: Map<String, String>, val expected: AllServicesCategory?)

    private fun provideTestModels() = listOf(
        CategoryModel(queryParams = emptyMap(), expected = null),
        CategoryModel(queryParams = mapOf("category" to "account"), expected = AllServicesCategory.Account),
        CategoryModel(queryParams = mapOf("category" to "payments"), expected = AllServicesCategory.Payments),
        CategoryModel(queryParams = mapOf("category" to "earn"), expected = AllServicesCategory.Earn),
        CategoryModel(queryParams = mapOf("category" to "invest"), expected = AllServicesCategory.Invest),
        CategoryModel(queryParams = mapOf("category" to "EARN"), expected = AllServicesCategory.Earn),
        CategoryModel(queryParams = mapOf("category" to "staking"), expected = null),
        CategoryModel(queryParams = mapOf("category" to ""), expected = null),
    )

    private data object OtherEntry : FeatureEntry
    private data object AnotherEntry : FeatureEntry
}