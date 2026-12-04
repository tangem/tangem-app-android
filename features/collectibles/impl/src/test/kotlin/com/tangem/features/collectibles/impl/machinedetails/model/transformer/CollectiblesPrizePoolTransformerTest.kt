package com.tangem.features.collectibles.impl.machinedetails.model.transformer

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchListState
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.features.collectibles.impl.createNft
import com.tangem.features.collectibles.impl.createNftsBatchListState
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesPrizePoolTransformerTest {

    private val content = CollectiblesMachineDetailsUM.Content(
        onCloseClick = {},
        title = stringReference("Elite pack"),
        imageUrl = null,
        tiers = persistentListOf(),
        details = persistentListOf(),
        prizePool = CollectiblesMachineDetailsUM.PrizePoolUM.Loading,
        footer = CollectiblesMachineDetailsUM.FooterUM(
            isTurboEnabled = false,
            onTurboCheckedChange = {},
            onTurboInfoClick = {},
            expectedValue = stringReference("$53.95"),
            buyButton = CollectiblesMachineDetailsUM.BuyButtonUM(
                textRef = stringReference("Open for 50 USDC"),
                isEnabled = true,
                isLoading = false,
            ),
            onBuyClick = {},
        ),
    )

    @ParameterizedTest
    @ProvideTestModels
    fun transform(model: TestModel) {
        // Arrange
        val transformer = CollectiblesPrizePoolTransformer(
            batchListState = model.batchListState,
            onReloadClick = {},
            onNextPageRetryClick = {},
            onPrizeClick = {},
        )

        // Act
        val actual = transformer.transform(content)

        // Assert
        assertThat((actual as CollectiblesMachineDetailsUM.Content).prizePool).isInstanceOf(model.expected)
    }

    @Test
    fun `GIVEN two pages WHEN transform THEN every collectible is laid out two per row`() {
        // Arrange
        val batchListState = createNftsBatchListState(
            batches = listOf(
                listOf(createNft(nftAddress = "a"), createNft(nftAddress = "b")),
                listOf(createNft(nftAddress = "c")),
            ),
        )

        // Act
        val actual = createTransformer(batchListState).transform(content)

        // Assert
        val pool = (actual as CollectiblesMachineDetailsUM.Content).prizePool
        assertThat(pool).isInstanceOf(CollectiblesMachineDetailsUM.PrizePoolUM.Content::class.java)
        val rows = (pool as CollectiblesMachineDetailsUM.PrizePoolUM.Content).rows
        assertThat(rows.map { row -> row.prizes.map { it.id } }).containsExactly(listOf("a", "b"), listOf("c"))
            .inOrder()
    }

    @Test
    fun `GIVEN a collectible served by two pages WHEN transform THEN the copies are dropped`() {
        // Arrange
        val batchListState = createNftsBatchListState(
            batches = listOf(
                listOf(createNft(nftAddress = "a")),
                listOf(createNft(nftAddress = "a"), createNft(nftAddress = "b")),
            ),
        )

        // Act
        val actual = createTransformer(batchListState).transform(content)

        // Assert
        val pool = (actual as CollectiblesMachineDetailsUM.Content).prizePool
        val ids = (pool as CollectiblesMachineDetailsUM.PrizePoolUM.Content).rows.flatMap { it.prizes }.map { it.id }
        assertThat(ids).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `GIVEN the pool failed WHEN the retry starts loading THEN the error stays with a spinner`() {
        // Arrange
        val onReloadClick = {}
        val error = content.copy(
            prizePool = CollectiblesMachineDetailsUM.PrizePoolUM.Error(
                message = stringReference("Failed to load prize pool"),
                onReloadClick = onReloadClick,
            ),
        )
        val batchListState = createNftsBatchListState(status = PaginationStatus.InitialLoading)

        // Act
        val actual = createTransformer(batchListState, onReloadClick = onReloadClick).transform(error)

        // Assert
        assertThat((actual as CollectiblesMachineDetailsUM.Content).prizePool).isEqualTo(
            CollectiblesMachineDetailsUM.PrizePoolUM.Error(
                message = stringReference("Failed to load prize pool"),
                onReloadClick = onReloadClick,
                isReloading = true,
            ),
        )
    }

    @Test
    fun `GIVEN the machine has not arrived WHEN transform THEN the state is untouched`() {
        // Arrange
        val loading = CollectiblesMachineDetailsUM.Loading(onCloseClick = {})

        // Act
        val actual = createTransformer(createNftsBatchListState()).transform(loading)

        // Assert
        assertThat(actual).isSameInstanceAs(loading)
    }

    @ParameterizedTest
    @MethodSource("provideNextPageModels")
    fun nextPage(model: NextPageModel) {
        // Arrange
        val onNextPageRetryClick = {}
        val batchListState = createNftsBatchListState(status = model.status)

        // Act
        val actual = createTransformer(batchListState, onNextPageRetryClick = onNextPageRetryClick).transform(content)

        // Assert
        val pool = (actual as CollectiblesMachineDetailsUM.Content).prizePool
        val expected = model.expected(onNextPageRetryClick)
        assertThat((pool as CollectiblesMachineDetailsUM.PrizePoolUM.Content).nextPage).isEqualTo(expected)
    }

    private fun createTransformer(
        batchListState: CollectibleGachaMachineNftsBatchListState,
        onReloadClick: () -> Unit = {},
        onNextPageRetryClick: () -> Unit = {},
    ) = CollectiblesPrizePoolTransformer(
        batchListState = batchListState,
        onReloadClick = onReloadClick,
        onNextPageRetryClick = onNextPageRetryClick,
        onPrizeClick = {},
    )

    internal data class NextPageModel(
        val status: PaginationStatus<List<CollectibleNft>>,
        val expected: (onRetryClick: () -> Unit) -> CollectiblesMachineDetailsUM.NextPageUM,
    )

    private fun provideNextPageModels() = listOf(
        NextPageModel(
            status = PaginationStatus.NextBatchLoading,
            expected = { CollectiblesMachineDetailsUM.NextPageUM.Loading },
        ),
        NextPageModel(
            status = PaginationStatus.Paginating(
                BatchFetchResult.Success(data = listOf(createNft()), isEmpty = false, isLast = false),
            ),
            expected = { CollectiblesMachineDetailsUM.NextPageUM.Idle },
        ),
        NextPageModel(
            status = PaginationStatus.Paginating(BatchFetchResult.Error(IllegalStateException("boom"))),
            expected = { onRetryClick ->
                CollectiblesMachineDetailsUM.NextPageUM.Error(
                    message = resourceReference(R.string.common_unable_to_load),
                    onRetryClick = onRetryClick,
                )
            },
        ),
        NextPageModel(
            status = PaginationStatus.EndOfPagination,
            expected = { CollectiblesMachineDetailsUM.NextPageUM.Idle },
        ),
    )

    internal data class TestModel(
        val batchListState: CollectibleGachaMachineNftsBatchListState,
        val expected: Class<out CollectiblesMachineDetailsUM.PrizePoolUM>,
    )

    private fun provideTestModels() = listOf(
        TestModel(
            batchListState = createNftsBatchListState(status = PaginationStatus.None),
            expected = CollectiblesMachineDetailsUM.PrizePoolUM.Loading::class.java,
        ),
        TestModel(
            batchListState = createNftsBatchListState(status = PaginationStatus.InitialLoading),
            expected = CollectiblesMachineDetailsUM.PrizePoolUM.Loading::class.java,
        ),
        TestModel(
            batchListState = createNftsBatchListState(
                status = PaginationStatus.InitialLoadingError(IllegalStateException("boom")),
            ),
            expected = CollectiblesMachineDetailsUM.PrizePoolUM.Error::class.java,
        ),
        TestModel(
            batchListState = createNftsBatchListState(status = PaginationStatus.NextBatchLoading),
            expected = CollectiblesMachineDetailsUM.PrizePoolUM.Content::class.java,
        ),
        TestModel(
            batchListState = createNftsBatchListState(
                status = PaginationStatus.Paginating(
                    BatchFetchResult.Success(
                        data = emptyList(),
                        isEmpty = true,
                        isLast = true
                    )
                ),
            ),
            expected = CollectiblesMachineDetailsUM.PrizePoolUM.Content::class.java,
        ),
        TestModel(
            batchListState = createNftsBatchListState(status = PaginationStatus.EndOfPagination),
            expected = CollectiblesMachineDetailsUM.PrizePoolUM.Content::class.java,
        ),
        TestModel(
            batchListState = createNftsBatchListState(batches = emptyList()),
            expected = CollectiblesMachineDetailsUM.PrizePoolUM.Error::class.java,
        ),
    )
}