package com.tangem.features.polymarket.impl.main.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.DefaultPredictionPositionsUpdater
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketPositionsCount
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM.Subtitle
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM.Value
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketMyPredictionsLoaderTest {

    private val repository: PolymarketPositionsRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val addresses: PolymarketAddresses = mockk()
    private val positionsUpdater = DefaultPredictionPositionsUpdater()
    private val userWalletId = UserWalletId("011")

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN counts response WHEN resumed THEN subtitle maps active, resolved and hasMore`(model: SubtitleModel) =
        runTest {
            // Arrange
            val loader = createLoader()
            coEvery { repository.getPositionsCount(addresses) } returns model.count.right()
            coEvery { repository.getPositionsValue(addresses) } returns model.value.right()

            // Act
            loader.resume(backgroundScope, userWalletId)
            runCurrent()

            // Assert
            assertThat(loader.state.value).isEqualTo(
                PolymarketMyPredictionsRowUM(
                    subtitle = model.expectedSubtitle,
                    value = Value.Amount(model.expectedValue),
                ),
            )
        }

    @Test
    fun `GIVEN first load fails WHEN resumed THEN subtitle and value become unavailable`() = runTest {
        // Arrange
        val loader = createLoader()
        coEvery { repository.getPositionsCount(addresses) } returns PolymarketPositionsError.Network.left()
        coEvery { repository.getPositionsValue(addresses) } returns PolymarketPositionsError.Network.left()

        // Act
        loader.resume(backgroundScope, userWalletId)
        runCurrent()

        // Assert
        assertThat(loader.state.value).isEqualTo(
            PolymarketMyPredictionsRowUM(
                subtitle = Subtitle.Unavailable,
                value = Value.Unavailable,
            ),
        )
    }

    @Test
    fun `GIVEN loaded summary WHEN a later poll fails THEN last known values are kept`() = runTest {
        // Arrange
        val loader = createLoader()
        coEvery { repository.getPositionsCount(addresses) } returnsMany listOf(
            PolymarketPositionsCount(active = 2, resolved = 1, hasMore = false).right(),
            PolymarketPositionsError.Network.left(),
        )
        coEvery { repository.getPositionsValue(addresses) } returnsMany listOf(
            BigDecimal("583.00").right(),
            PolymarketPositionsError.Network.left(),
        )

        // Act
        loader.resume(backgroundScope, userWalletId)
        runCurrent()
        advanceTimeBy(20.seconds)
        runCurrent()

        // Assert
        assertThat(loader.state.value).isEqualTo(
            PolymarketMyPredictionsRowUM(
                subtitle = Subtitle.Counts(active = "2", resolved = "1"),
                value = Value.Amount("$583.00"),
            ),
        )
    }

    @Test
    fun `GIVEN count succeeds and value fails on first load WHEN resumed THEN count shows and value is unavailable`() =
        runTest {
        // Arrange
        val loader = createLoader()
        coEvery { repository.getPositionsCount(addresses) } returns
            PolymarketPositionsCount(active = 3, resolved = 0, hasMore = false).right()
        coEvery { repository.getPositionsValue(addresses) } returns PolymarketPositionsError.Network.left()

        // Act
        loader.resume(backgroundScope, userWalletId)
        runCurrent()

        // Assert
        assertThat(loader.state.value).isEqualTo(
            PolymarketMyPredictionsRowUM(
                subtitle = Subtitle.Counts(active = "3", resolved = null),
                value = Value.Unavailable,
            ),
        )
    }

    @Test
    fun `GIVEN paused loader WHEN time passes THEN polling stops and restarts immediately on resume`() = runTest {
        // Arrange
        val loader = createLoader()
        coEvery { repository.getPositionsCount(addresses) } returns
            PolymarketPositionsCount(active = 1, resolved = 0, hasMore = false).right()
        coEvery { repository.getPositionsValue(addresses) } returns BigDecimal("10.00").right()

        // Act
        loader.resume(backgroundScope, userWalletId)
        runCurrent()
        loader.pause()
        advanceTimeBy(60.seconds)
        runCurrent()
        loader.resume(backgroundScope, userWalletId)
        runCurrent()

        // Assert
        coVerify(exactly = 2) { repository.getPositionsCount(addresses) }
        coVerify(exactly = 2) { repository.getPositionsValue(addresses) }
    }

    @Test
    fun `GIVEN resumed loader WHEN positions change notification arrives THEN reloads immediately with indexing retries`() =
        runTest {
            // Arrange
            val loader = createLoader()
            coEvery { repository.getPositionsCount(addresses) } returns
                PolymarketPositionsCount(active = 1, resolved = 0, hasMore = false).right()
            coEvery { repository.getPositionsValue(addresses) } returns BigDecimal("10.00").right()
            loader.resume(backgroundScope, userWalletId)
            runCurrent()

            // Act
            positionsUpdater.triggerUpdate(userWalletId)
            runCurrent()
            advanceTimeBy(2.seconds)
            runCurrent()

            // Assert
            coVerify(exactly = 3) { repository.getPositionsCount(addresses) }
            coVerify(exactly = 3) { repository.getPositionsValue(addresses) }
        }

    @Test
    fun `GIVEN resumed loader WHEN manual refresh runs THEN re-reads immediately`() = runTest {
        // Arrange
        val loader = createLoader()
        coEvery { repository.getPositionsCount(addresses) } returnsMany listOf(
            PolymarketPositionsCount(active = 1, resolved = 0, hasMore = false).right(),
            PolymarketPositionsCount(active = 2, resolved = 1, hasMore = false).right(),
        )
        coEvery { repository.getPositionsValue(addresses) } returnsMany listOf(
            BigDecimal("10.00").right(),
            BigDecimal("42.50").right(),
        )
        loader.resume(backgroundScope, userWalletId)
        runCurrent()

        // Act
        loader.refresh(backgroundScope, userWalletId)

        // Assert
        assertThat(loader.state.value).isEqualTo(
            PolymarketMyPredictionsRowUM(
                subtitle = Subtitle.Counts(active = "2", resolved = "1"),
                value = Value.Amount("$42.50"),
            ),
        )
    }

    @Test
    fun `GIVEN missing stored addresses WHEN resumed THEN row falls back to unavailable`() = runTest {
        // Arrange
        val loader = createLoader(storedAddresses = null)

        // Act
        loader.resume(backgroundScope, userWalletId)
        runCurrent()

        // Assert
        assertThat(loader.state.value).isEqualTo(
            PolymarketMyPredictionsRowUM(
                subtitle = Subtitle.Unavailable,
                value = Value.Unavailable,
            ),
        )
    }

    @Test
    fun `GIVEN paused loader WHEN refresh is called THEN nothing is requested`() = runTest {
        // Arrange
        val loader = createLoader()

        // Act
        loader.refresh(backgroundScope, userWalletId)

        // Assert
        coVerify(exactly = 0) { repository.getPositionsCount(any()) }
        coVerify(exactly = 0) { repository.getPositionsValue(any()) }
    }

    @Test
    fun `GIVEN resumed loader WHEN positions update arrives THEN indexing retries follow full schedule before polling`() =
        runTest {
            // Arrange
            val loader = createLoader()
            coEvery { repository.getPositionsCount(addresses) } returns
                PolymarketPositionsCount(active = 1, resolved = 0, hasMore = false).right()
            coEvery { repository.getPositionsValue(addresses) } returns BigDecimal("10.00").right()
            loader.resume(backgroundScope, userWalletId)
            runCurrent()

            // Act
            positionsUpdater.triggerUpdate(userWalletId)
            runCurrent() // #2 (immediate)
            advanceTimeBy(2.seconds)
            runCurrent() // #3 (+2s)
            advanceTimeBy(4.seconds)
            runCurrent() // #4 (+4s)
            advanceTimeBy(8.seconds)
            runCurrent() // #5 (+8s)
            advanceTimeBy(16.seconds)
            runCurrent() // #6 (+16s)
            advanceTimeBy(19.seconds)
            runCurrent() // still waiting for 20s poll
            advanceTimeBy(1.seconds)
            runCurrent() // #7 (+20s poll)

            // Assert
            coVerify(exactly = 7) { repository.getPositionsCount(addresses) }
        }

    @Test
    fun `GIVEN manual refresh in flight WHEN positions update arrives mid-refresh THEN refresh completes with replacement read`() =
        runTest {
            // Arrange
            val loader = createLoader()
            val blockedRefresh = CompletableDeferred<PolymarketPositionsCount>()
            val replacementCount = PolymarketPositionsCount(active = 4, resolved = 1, hasMore = false)
            var countCalls = 0
            coEvery { repository.getPositionsCount(addresses) } coAnswers {
                when (++countCalls) {
                    1 -> PolymarketPositionsCount(active = 1, resolved = 0, hasMore = false).right()
                    2 -> blockedRefresh.await().right()
                    else -> replacementCount.right()
                }
            }
            coEvery { repository.getPositionsValue(addresses) } returns BigDecimal("25.00").right()
            loader.resume(backgroundScope, userWalletId)
            runCurrent()

            // Act
            val refreshResult = async { loader.refresh(backgroundScope, userWalletId) }
            runCurrent()
            positionsUpdater.triggerUpdate(userWalletId)
            runCurrent()
            refreshResult.await()

            // Assert
            assertThat(loader.state.value).isEqualTo(
                PolymarketMyPredictionsRowUM(
                    subtitle = Subtitle.Counts(active = "4", resolved = "1"),
                    value = Value.Amount("$25.00"),
                ),
            )
        }

    @Test
    fun `GIVEN manual refresh in flight WHEN loader pauses mid-refresh THEN refresh returns without throwing`() =
        runTest {
            // Arrange
            val loader = createLoader()
            val blockedRefresh = CompletableDeferred<PolymarketPositionsCount>()
            var countCalls = 0
            coEvery { repository.getPositionsCount(addresses) } coAnswers {
                if (++countCalls == 1) {
                    PolymarketPositionsCount(active = 1, resolved = 0, hasMore = false).right()
                } else {
                    blockedRefresh.await().right()
                }
            }
            coEvery { repository.getPositionsValue(addresses) } returns BigDecimal("10.00").right()
            loader.resume(backgroundScope, userWalletId)
            runCurrent()

            // Act
            val refreshResult = async { loader.refresh(backgroundScope, userWalletId) }
            runCurrent()
            loader.pause()
            runCurrent()
            val error = runCatching { refreshResult.await() }.exceptionOrNull()

            // Assert
            assertThat(error).isNull()
        }

    @Test
    fun `GIVEN load in flight WHEN paused before completion THEN cancelled load does not overwrite state`() = runTest {
        // Arrange
        val loader = createLoader()
        val blockedCount = CompletableDeferred<PolymarketPositionsCount>()
        coEvery { repository.getPositionsCount(addresses) } coAnswers { blockedCount.await().right() }
        coEvery { repository.getPositionsValue(addresses) } returns BigDecimal("10.00").right()

        // Act
        loader.resume(backgroundScope, userWalletId)
        runCurrent()
        loader.pause()
        blockedCount.complete(PolymarketPositionsCount(active = 5, resolved = 0, hasMore = false))
        runCurrent()

        // Assert
        assertThat(loader.state.value).isEqualTo(PolymarketMyPredictionsRowUM())
    }

    private fun TestScope.createLoader(
        storedAddresses: PolymarketAddresses? = addresses,
    ): PolymarketMyPredictionsLoader {
        coEvery { deriveAddresses.stored(userWalletId) } returns storedAddresses
        return PolymarketMyPredictionsLoader(
            repository = repository,
            deriveAddresses = deriveAddresses,
            updateListener = positionsUpdater,
            dispatchers = createTestingCoroutineDispatcherProvider(),
        )
    }

    data class SubtitleModel(
        val count: PolymarketPositionsCount,
        val value: BigDecimal,
        val expectedSubtitle: Subtitle,
        val expectedValue: String,
    )

    private companion object {
        @JvmStatic
        fun provideTestModels() = listOf(
            SubtitleModel(
                count = PolymarketPositionsCount(active = 0, resolved = 0, hasMore = false),
                value = BigDecimal.ZERO,
                expectedSubtitle = Subtitle.Empty,
                expectedValue = "$0.00",
            ),
            SubtitleModel(
                count = PolymarketPositionsCount(active = 0, resolved = 0, hasMore = true),
                value = BigDecimal.ZERO,
                expectedSubtitle = Subtitle.Empty,
                expectedValue = "$0.00",
            ),
            SubtitleModel(
                count = PolymarketPositionsCount(active = 2, resolved = 2, hasMore = false),
                value = BigDecimal("583.00"),
                expectedSubtitle = Subtitle.Counts(active = "2", resolved = "2"),
                expectedValue = "$583.00",
            ),
            SubtitleModel(
                count = PolymarketPositionsCount(active = 5, resolved = 0, hasMore = false),
                value = BigDecimal("42.10"),
                expectedSubtitle = Subtitle.Counts(active = "5", resolved = null),
                expectedValue = "$42.10",
            ),
            SubtitleModel(
                count = PolymarketPositionsCount(active = 0, resolved = 3, hasMore = false),
                value = BigDecimal("15.00"),
                expectedSubtitle = Subtitle.Counts(active = null, resolved = "3"),
                expectedValue = "$15.00",
            ),
            SubtitleModel(
                count = PolymarketPositionsCount(active = 198, resolved = 2, hasMore = true),
                value = BigDecimal("1250.50"),
                expectedSubtitle = Subtitle.Counts(active = "198+", resolved = "2"),
                expectedValue = "$1,250.50",
            ),
            SubtitleModel(
                count = PolymarketPositionsCount(active = 0, resolved = 200, hasMore = true),
                value = BigDecimal("99.99"),
                expectedSubtitle = Subtitle.Counts(active = null, resolved = "200+"),
                expectedValue = "$99.99",
            ),
        )
    }
}