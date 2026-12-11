package com.tangem.tap.data

import androidx.appcompat.app.AppCompatActivity
import com.tangem.common.core.CardIdDisplayFormat
import com.tangem.common.core.Config
import com.tangem.common.core.ProductType
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.sdk.passwordmanager.AccessCodeSaveResult
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.sdk.passwordmanager.AccessCodePasswordSaver as CardSdkAccessCodePasswordSaver

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultAccessCodePasswordSaverTest {

    private val cardSdkSaver: CardSdkAccessCodePasswordSaver = mockk()
    private val sdkConfig = Config()
    private val cardSdkProvider: DefaultCardSdkProvider = mockk {
        every { accessCodePasswordSaver } returns cardSdkSaver
        every { sdk.config } returns sdkConfig
    }
    private val foregroundActivityProvider: ForegroundActivityProvider = mockk()
    private val activity: AppCompatActivity = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(cardSdkSaver, foregroundActivityProvider)
        coEvery { cardSdkSaver.offerToSave(any(), any(), any(), any(), any()) } returns AccessCodeSaveResult.Saved
        sdkConfig.cardIdDisplayFormat = CardIdDisplayFormat.Full
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a foreground activity WHEN offerToSave THEN the card SDK saves the code under the product type`(
        model: ProductTypeModel,
    ) = runTest {
        // Arrange
        every { foregroundActivityProvider.foregroundActivity } returns activity

        // Act
        createSaver().offerToSave(cardId = CARD_ID, isRing = model.isRing, accessCode = ACCESS_CODE)

        // Assert
        coVerify {
            cardSdkSaver.offerToSave(
                activity = activity,
                cardId = CARD_ID,
                productType = model.productType,
                accessCode = ACCESS_CODE,
                cardIdDisplayFormat = CardIdDisplayFormat.Full,
            )
        }
    }

    @Test
    fun `GIVEN a card number shown with a check digit WHEN offerToSave THEN the entry is named by the shown number`() =
        runTest {
            // Arrange
            every { foregroundActivityProvider.foregroundActivity } returns activity
            sdkConfig.cardIdDisplayFormat = CardIdDisplayFormat.LastLuhn(numbers = 4)

            // Act
            createSaver().offerToSave(cardId = CARD_ID, isRing = false, accessCode = ACCESS_CODE)

            // Assert
            coVerify {
                cardSdkSaver.offerToSave(
                    activity = activity,
                    cardId = CARD_ID,
                    productType = ProductType.CARD,
                    accessCode = ACCESS_CODE,
                    cardIdDisplayFormat = CardIdDisplayFormat.LastLuhn(numbers = 4),
                )
            }
        }

    @Test
    fun `GIVEN no foreground activity WHEN offerToSave THEN nothing is offered`() = runTest {
        // Arrange
        every { foregroundActivityProvider.foregroundActivity } returns null

        // Act
        createSaver().offerToSave(cardId = CARD_ID, isRing = false, accessCode = ACCESS_CODE)

        // Assert
        coVerify(exactly = 0) { cardSdkSaver.offerToSave(any(), any(), any(), any(), any()) }
    }

    private fun TestScope.createSaver() = DefaultAccessCodePasswordSaver(
        cardSdkProvider = cardSdkProvider,
        foregroundActivityProvider = foregroundActivityProvider,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    private fun provideTestModels() = listOf(
        ProductTypeModel(isRing = false, productType = ProductType.CARD),
        ProductTypeModel(isRing = true, productType = ProductType.RING),
    )

    data class ProductTypeModel(val isRing: Boolean, val productType: ProductType)

    private companion object {
        const val CARD_ID = "AC01000000000042"
        const val ACCESS_CODE = "Str0ng code"
    }
}