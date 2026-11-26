package com.tangem.features.feed.deeplink

import android.net.Uri
import com.tangem.common.routing.deeplink.DeeplinkConst.INTERVAL_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.ORDER_KEY
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PreselectedMarketsOrder
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MarketsDeepLinkHandlerTest {

    private val router: Router = mockk(relaxed = true)

    private val handler = MarketsDeepLinkHandler()

    @BeforeEach
    fun resetMocks() {
        clearMocks(router)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN query params WHEN handled THEN markets open with the parsed order and interval`(model: HandleModel) {
        // Arrange
        val request = DeepLinkRequest(
            uri = mockk<Uri>(),
            queryParams = model.queryParams,
            scope = mockk<CoroutineScope>(),
            isFromOnNewIntent = false,
            router = router,
        )

        // Act
        handler.handle(request)

        // Assert
        verify(exactly = 1) { router.push(model.expectedRoute, any()) }
    }

    internal data class HandleModel(val queryParams: Map<String, String>, val expectedRoute: FeedFeatureEntry.Markets)

    private fun provideTestModels() = listOf(
        HandleModel(queryParams = emptyMap(), expectedRoute = FeedFeatureEntry.Markets()),
        HandleModel(
            queryParams = mapOf(ORDER_KEY to "gainers", INTERVAL_KEY to "1w"),
            expectedRoute = FeedFeatureEntry.Markets(
                preselectedOrder = PreselectedMarketsOrder.Gainers,
                preselectedInterval = PreselectedMarketsInterval.W1,
            ),
        ),
        HandleModel(
            queryParams = mapOf(ORDER_KEY to "trending"),
            expectedRoute = FeedFeatureEntry.Markets(preselectedOrder = PreselectedMarketsOrder.Trending),
        ),
        // Unknown values are dropped instead of failing the deep link
        HandleModel(
            queryParams = mapOf(ORDER_KEY to "unknown", INTERVAL_KEY to "1y"),
            expectedRoute = FeedFeatureEntry.Markets(),
        ),
    )
}