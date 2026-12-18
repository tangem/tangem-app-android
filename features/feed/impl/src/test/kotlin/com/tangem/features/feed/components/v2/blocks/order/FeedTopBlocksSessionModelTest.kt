package com.tangem.features.feed.components.v2.blocks.order

import com.google.common.truth.Truth.assertThat
import com.tangem.features.feed.components.v2.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class FeedTopBlocksSessionModelTest {

    private val store: FeedFirstProductCardStore = mockk(relaxUnitFun = true)

    @BeforeEach
    fun setUp() {
        clearMocks(store)
    }

    @Test
    fun `GIVEN the last session led with Earn WHEN created THEN the order starts after it`() = runTest {
        // Arrange
        coEvery { store.get() } returns "earn"

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.productCardKeys.value)
            .containsExactly("predictions", "collectibles", "referral", "tangem_pay", "earn")
            .inOrder()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the last session cannot be read WHEN created THEN the fixed order is used`() = runTest {
        // Arrange
        coEvery { store.get() } throws IllegalStateException("corrupted")

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.productCardKeys.value)
            .containsExactly("tangem_pay", "earn", "predictions", "collectibles", "referral")
            .inOrder()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a first card shown WHEN another leads later in the session THEN only the first is saved`() = runTest {
        // Arrange
        coEvery { store.get() } returns "tangem_pay"
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onFirstProductCardShown("earn")
        model.onFirstProductCardShown("earn")
        model.onFirstProductCardShown("predictions")
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { store.set("earn") }
        coVerify(exactly = 0) { store.set("predictions") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the same card leads again WHEN shown THEN nothing is saved`() = runTest {
        // Arrange — a single visible card leads every session
        coEvery { store.get() } returns "referral"
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onFirstProductCardShown("referral")
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { store.set(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a new session WHEN the hint is used twice THEN only the first use runs it`() = runTest {
        // Arrange
        coEvery { store.get() } returns null
        val model = createModel(testScope = this)

        // Act
        val uses = listOf(model.useAutoScrollHint(), model.useAutoScrollHint())

        // Assert
        assertThat(uses).containsExactly(true, false).inOrder()
        model.onDestroy()
    }

    private fun createModel(testScope: TestScope) = FeedTopBlocksSessionModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        firstProductCardStore = store,
    )
}