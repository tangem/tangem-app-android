package com.tangem.features.polymarket.impl.onboarding.story

import com.tangem.core.navigation.deeplink.DeeplinkLauncher
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.features.storiesv2.StoriesV2PendingAction
import com.tangem.features.storiesv2.StoryV2ActionTarget
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketOnboardingStoryActionHandlerTest {

    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val deeplinkLauncher: DeeplinkLauncher = mockk(relaxed = true)
    private val action: StoriesV2PendingAction = mockk(relaxed = true)

    private val handler = PolymarketOnboardingStoryActionHandler(
        urlOpener = urlOpener,
        deeplinkLauncher = deeplinkLauncher,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(urlOpener, deeplinkLauncher, action)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an action target WHEN the action is tapped THEN the story ends and the target is opened`(
        model: TargetModel,
    ) {
        // Arrange
        every { action.target } returns model.target

        // Act
        handler.handle(action)

        // Assert
        verify(exactly = 1) { action.end() }
        verify(exactly = 0) { action.resume() }
        verify(exactly = model.openedUrls.size) { urlOpener.openUrl(any()) }
        model.openedUrls.forEach { url -> verify(exactly = 1) { urlOpener.openUrl(url) } }
        verify(exactly = model.launchedLinks.size) { deeplinkLauncher.launch(any(), any()) }
        model.launchedLinks.forEach { link -> verify(exactly = 1) { deeplinkLauncher.launch(link) } }
    }

    @Test
    fun `GIVEN a deeplink target WHEN the action is tapped THEN the story ends before the link is launched`() {
        // Arrange
        every { action.target } returns StoryV2ActionTarget.Deeplink(uri = DEEPLINK)

        // Act
        handler.handle(action)

        // Assert
        verifyOrder {
            action.end()
            deeplinkLauncher.launch(DEEPLINK)
        }
    }

    private fun provideTestModels() = listOf(
        TargetModel(
            target = StoryV2ActionTarget.Web(url = WEB_URL),
            openedUrls = listOf(WEB_URL),
            launchedLinks = emptyList(),
        ),
        TargetModel(
            target = StoryV2ActionTarget.Deeplink(uri = DEEPLINK),
            openedUrls = emptyList(),
            launchedLinks = listOf(DEEPLINK),
        ),
        TargetModel(
            target = StoryV2ActionTarget.Screen(key = "hardware_wallet"),
            openedUrls = emptyList(),
            launchedLinks = emptyList(),
        ),
    )

    data class TargetModel(
        val target: StoryV2ActionTarget,
        val openedUrls: List<String>,
        val launchedLinks: List<String>,
    )

    private companion object {
        const val WEB_URL = "https://tangem.com/predictions"
        const val DEEPLINK = "tangem://predictions"
    }
}