package com.tangem.features.collectibles.impl.common.formatter

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class CollectibleCardNameFormatterTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Title {

        @ParameterizedTest
        @ProvideTestModels
        fun title(model: TitleModel) {
            // Act
            val actual = CollectibleCardNameFormatter.title(
                year = model.year,
                serialNumber = model.serialNumber,
                cardName = model.cardName,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            TitleModel(year = "2000", serialNumber = "236", cardName = "Tom Brady", expected = "2000 #236 Tom Brady"),
            TitleModel(
                year = "2007",
                serialNumber = "101",
                cardName = "Jolteon-Holo Gold Star",
                expected = "2007 #101 Jolteon-Holo Gold Star",
            ),
            TitleModel(year = null, serialNumber = "236", cardName = "Tom Brady", expected = "#236 Tom Brady"),
            TitleModel(year = "2000", serialNumber = null, cardName = "Tom Brady", expected = "2000 Tom Brady"),
            TitleModel(year = "2000", serialNumber = "236", cardName = null, expected = "2000 #236"),
            TitleModel(year = " ", serialNumber = "", cardName = "Tom Brady", expected = "Tom Brady"),
            TitleModel(year = null, serialNumber = null, cardName = null, expected = ""),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Grade {

        @ParameterizedTest
        @ProvideTestModels
        fun grade(model: GradeModel) {
            // Act
            val actual = CollectibleCardNameFormatter.grade(
                gradingCompany = model.gradingCompany,
                gradeNum = model.gradeNum,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            GradeModel(gradingCompany = "PSA", gradeNum = "9", expected = "PSA 9"),
            GradeModel(gradingCompany = "PSA", gradeNum = null, expected = "PSA"),
            GradeModel(gradingCompany = null, gradeNum = "9", expected = "9"),
            GradeModel(gradingCompany = " ", gradeNum = null, expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Subtitle {

        @ParameterizedTest
        @ProvideTestModels
        fun subtitle(model: SubtitleModel) {
            // Act
            val actual = CollectibleCardNameFormatter.subtitle(grade = model.grade, insuredValue = model.insuredValue)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SubtitleModel(grade = "PSA 9", insuredValue = "$11,000", expected = "PSA 9 • $11,000"),
            SubtitleModel(grade = null, insuredValue = "$11,000", expected = "$11,000"),
            SubtitleModel(grade = "PSA 9", insuredValue = null, expected = "PSA 9"),
            SubtitleModel(grade = null, insuredValue = null, expected = ""),
        )
    }

    internal data class TitleModel(
        val year: String?,
        val serialNumber: String?,
        val cardName: String?,
        val expected: String,
    )

    internal data class GradeModel(val gradingCompany: String?, val gradeNum: String?, val expected: String?)

    internal data class SubtitleModel(val grade: String?, val insuredValue: String?, val expected: String)
}