package com.tangem.domain.stories

import com.google.common.truth.Truth.assertThat
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class ShouldShowStoriesInteractorTest {

    private val storiesRepository: StoriesRepository = mockk()
    private val getStoryContentUseCase: GetStoryContentUseCase = mockk()

    private val interactor = ShouldShowStoriesInteractor(
        storiesRepository = storiesRepository,
        getStoryContentUseCase = getStoryContentUseCase,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(storiesRepository, getStoryContentUseCase)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsNotShownYet {

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `GIVEN the stored flag WHEN isNotShownYet THEN returns it without loading the content`(isReady: Boolean) =
            runTest {
                // Arrange
                coEvery { storiesRepository.isReadyToShowStoriesSync(STORY_ID) } returns isReady

                // Act
                val actual = interactor.isNotShownYet(STORY_ID)

                // Assert
                assertThat(actual).isEqualTo(isReady)
                coVerify(exactly = 0) { getStoryContentUseCase.invokeSync(any(), any()) }
            }
    }

    private companion object {
        const val STORY_ID = "polymarket-onboarding"
    }
}