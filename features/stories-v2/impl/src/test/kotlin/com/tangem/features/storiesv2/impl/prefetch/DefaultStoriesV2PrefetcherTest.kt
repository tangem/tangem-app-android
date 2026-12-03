package com.tangem.features.storiesv2.impl.prefetch

import com.google.common.truth.Truth.assertThat
import com.tangem.features.storiesv2.StoryV2Type
import com.tangem.features.storiesv2.impl.content.StoryV2Composition
import com.tangem.features.storiesv2.impl.content.StoryV2ContentLoad
import com.tangem.features.storiesv2.impl.content.StoryV2ContentRepository
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultStoriesV2PrefetcherTest {

    private val contentRepository: StoryV2ContentRepository = mockk()
    private val prefetcher = DefaultStoriesV2Prefetcher(
        contentRepository = contentRepository,
        appScope = mockk<AppCoroutineScope>(),
        dispatchers = mockk<CoroutineDispatcherProvider>(),
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a load outcome WHEN awaitPrefetch THEN only a ready story counts`(model: LoadModel) = runTest {
        // Arrange
        coEvery { contentRepository.load(StoryV2Type.PREDICTIONS_ONBOARDING) } returns model.load

        // Act
        val isReady = prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING)

        // Assert
        assertThat(isReady).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        LoadModel(load = StoryV2ContentLoad.Ready(mockk<StoryV2Composition>()), expected = true),
        LoadModel(load = StoryV2ContentLoad.Unavailable, expected = false),
        LoadModel(load = StoryV2ContentLoad.AlreadyShown, expected = false),
        LoadModel(load = StoryV2ContentLoad.Failed, expected = false),
    )

    internal data class LoadModel(val load: StoryV2ContentLoad, val expected: Boolean)
}