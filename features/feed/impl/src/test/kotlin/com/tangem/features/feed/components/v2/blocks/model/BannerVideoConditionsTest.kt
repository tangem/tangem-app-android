package com.tangem.features.feed.components.v2.blocks.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BannerVideoConditionsTest {

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN banner video conditions WHEN evaluated THEN the video is shown and runs only when they all hold`(
        model: ConditionsModel,
    ) {
        // Act
        val isShown = model.conditions.isShown
        val isRunning = model.conditions.isRunning

        // Assert
        assertThat(isShown).isEqualTo(model.isShown)
        assertThat(isRunning).isEqualTo(model.isRunning)
    }

    internal data class ConditionsModel(
        val name: String,
        val conditions: BannerVideoConditions,
        val isShown: Boolean,
        val isRunning: Boolean,
    ) {
        override fun toString(): String = name
    }

    private val allMet = BannerVideoConditions(
        isBlockVisible = true,
        isScreenResumed = true,
        isOnScreen = true,
        isSheetOpened = true,
        isRowSettled = true,
    )

    private fun provideTestModels() = listOf(
        ConditionsModel(name = "all met", conditions = allMet, isShown = true, isRunning = true),
        ConditionsModel(
            name = "block hidden",
            conditions = allMet.copy(isBlockVisible = false),
            isShown = false,
            isRunning = false,
        ),
        ConditionsModel(
            name = "screen paused",
            conditions = allMet.copy(isScreenResumed = false),
            isShown = false,
            isRunning = false,
        ),
        ConditionsModel(
            name = "scrolled off screen",
            conditions = allMet.copy(isOnScreen = false),
            isShown = true,
            isRunning = false,
        ),
        ConditionsModel(
            name = "sheet collapsed to pill",
            conditions = allMet.copy(isSheetOpened = false),
            isShown = false,
            isRunning = false,
        ),
        ConditionsModel(
            name = "row collapsing",
            conditions = allMet.copy(isRowSettled = false),
            isShown = false,
            isRunning = false,
        ),
        ConditionsModel(
            name = "nothing met",
            conditions = BannerVideoConditions(
                isBlockVisible = false,
                isScreenResumed = false,
                isOnScreen = false,
                isSheetOpened = false,
                isRowSettled = false,
            ),
            isShown = false,
            isRunning = false,
        ),
    )
}