package com.tangem.tap.data

import androidx.appcompat.app.AppCompatActivity
import com.google.common.truth.Truth.assertThat
import com.tangem.common.core.CardIdDisplayFormat
import com.tangem.common.core.Config
import com.tangem.common.core.ProductType
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.sdk.api.AccessCodeSaveResult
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
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.sdk.passwordmanager.AccessCodePasswordSaver as CardSdkAccessCodePasswordSaver
import com.tangem.sdk.passwordmanager.AccessCodeSaveResult as CardSdkAccessCodeSaveResult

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
        sdkConfig.cardIdDisplayFormat = CardIdDisplayFormat.Full
        coEvery { cardSdkSaver.offerToSave(any(), any(), any(), any(), any()) } returns CardSdkAccessCodeSaveResult.Saved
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
    fun `GIVEN no foreground activity WHEN offerToSave THEN nothing is offered AND result is NotShown`() = runTest {
        // Arrange
        every { foregroundActivityProvider.foregroundActivity } returns null

        // Act
        val actual = createSaver().offerToSave(cardId = CARD_ID, isRing = false, accessCode = ACCESS_CODE)

        // Assert
        assertThat(actual).isEqualTo(AccessCodeSaveResult.NotShown)
        coVerify(exactly = 0) { cardSdkSaver.offerToSave(any(), any(), any(), any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideSaveResults")
    fun `GIVEN the card SDK answers WHEN offerToSave THEN its result is returned`(
        sdkResult: CardSdkAccessCodeSaveResult,
        expected: AccessCodeSaveResult,
    ) = runTest {
        // Arrange
        every { foregroundActivityProvider.foregroundActivity } returns activity
        coEvery { cardSdkSaver.offerToSave(any(), any(), any(), any(), any()) } returns sdkResult

        // Act
        val actual = createSaver().offerToSave(cardId = CARD_ID, isRing = false, accessCode = ACCESS_CODE)

        // Assert
        assertThat(actual).isEqualTo(expected)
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

    private fun provideSaveResults() = listOf(
        Arguments.of(CardSdkAccessCodeSaveResult.Saved, AccessCodeSaveResult.Saved),
        Arguments.of(CardSdkAccessCodeSaveResult.Dismissed, AccessCodeSaveResult.Dismissed),
        Arguments.of(CardSdkAccessCodeSaveResult.NotShown, AccessCodeSaveResult.NotShown),
    )

    data class ProductTypeModel(val isRing: Boolean, val productType: ProductType)

    private companion object {
        const val CARD_ID = "AC01000000000042"
        const val ACCESS_CODE = "Str0ng code"
    }
}