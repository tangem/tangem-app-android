package com.tangem.features.collectibles.impl.nftdetails.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.usecase.GetCollectibleNftDetailsUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.nftdetails.CollectiblesNftDetailsComponent
import com.tangem.features.collectibles.impl.nftdetails.ui.state.CollectiblesNftDetailsUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

internal class CollectiblesNftDetailsModelTest {

    private val getNftDetailsUseCase: GetCollectibleNftDetailsUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val imagePreloader: ImagePreloader = mockk(relaxed = true)

    private var model: CollectiblesNftDetailsModel? = null

    @BeforeEach
    fun resetMocks() {
        clearMocks(getNftDetailsUseCase, router, messageSender, imagePreloader)
    }

    @ParameterizedTest
    @EnumSource(CollectibleNftOwnership::class)
    fun `GIVEN a card WHEN model created THEN it is read by its ownership and shown`(ownership: CollectibleNftOwnership) =
        runModelTest {
            // Arrange
            coEvery { getNftDetailsUseCase(any(), any(), any()) } returns createItem().right()

            // Act
            val model = startModel(ownership = ownership)

            // Assert
            assertThat(model.uiState.value).isInstanceOf(CollectiblesNftDetailsUM.Content::class.java)
            coVerify(exactly = 1) {
                getNftDetailsUseCase(
                    userWalletId = USER_WALLET_ID,
                    nftAddress = NFT_ADDRESS,
                    ownership = ownership,
                )
            }
        }

    @ParameterizedTest
    @EnumSource(CollectibleNftOwnership::class)
    fun `GIVEN the card cannot be loaded WHEN model created THEN an error is shown and the screen closes`(
        ownership: CollectibleNftOwnership,
    ) = runModelTest {
        // Arrange
        coEvery { getNftDetailsUseCase(any(), any(), any()) } returns
            CollectiblesError.Api(IllegalStateException()).left()

        // Act
        val model = startModel(ownership = ownership)

        // Assert
        assertThat(model.uiState.value).isEqualTo(CollectiblesNftDetailsUM.Loading)
        verify(exactly = 1) {
            messageSender.send(SnackbarMessage(message = resourceReference(R.string.common_something_went_wrong)))
        }
        verify(exactly = 1) { router.pop() }
    }

    private fun runModelTest(testBody: suspend TestScope.() -> Unit) = runTest {
        try {
            testBody()
        } finally {
            model?.onDestroy()
            model = null
        }
    }

    private fun TestScope.startModel(ownership: CollectibleNftOwnership): CollectiblesNftDetailsModel {
        val model = CollectiblesNftDetailsModel(
            paramsContainer = MutableParamsContainer(
                CollectiblesNftDetailsComponent.Params(
                    userWalletId = USER_WALLET_ID,
                    nftAddress = NFT_ADDRESS,
                    ownership = ownership,
                ),
            ),
            getNftDetailsUseCase = getNftDetailsUseCase,
            router = router,
            messageSender = messageSender,
            imagePreloader = imagePreloader,
            dispatchers = createTestingCoroutineDispatcherProvider(),
        ).also { this@CollectiblesNftDetailsModelTest.model = it }
        runCurrent()
        return model
    }

    // No faces, so the case is sized without preloading: a mocked preloader cannot hand back an image
    private fun createItem() = CollectibleInventoryItem(
        nft = CollectibleNft(
            nftAddress = NFT_ADDRESS,
            type = CollectibleNft.Type.CARD,
            name = null,
            description = null,
            cardName = "Unown T",
            serialNumber = null,
            year = null,
            set = null,
            grade = null,
            insuredValue = null,
            rarity = null,
            frontImageUrl = null,
            backImageUrl = null,
        ),
        buybackOffer = null,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val NFT_ADDRESS = "GmnqDr9HsNd7o54YksNHrTQGGpFbY7w7aBugL3heUZhZ"
    }
}