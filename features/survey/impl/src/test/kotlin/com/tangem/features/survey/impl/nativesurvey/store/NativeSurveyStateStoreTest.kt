package com.tangem.features.survey.impl.nativesurvey.store

import com.google.common.truth.Truth.assertThat
import com.tangem.features.survey.impl.nativesurvey.NativeSurveyTestData.SURVEY_ID
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.createAppDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import java.io.File
import kotlin.time.Duration.Companion.days

internal class NativeSurveyStateStoreTest {

    /** Real DataStore files: a new store on the same directory stands for the next launch. */
    @Nested
    inner class Store {

        private lateinit var dataStoreScope: CoroutineScope
        private lateinit var directory: File

        @BeforeEach
        fun setUp(@TempDir tempDir: File) {
            dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            directory = tempDir
        }

        @AfterEach
        fun tearDown() {
            dataStoreScope.cancel()
        }

        @Test
        fun `GIVEN an answer WHEN read in the next launch THEN the record keeps its date and term`() = runTest {
            // Arrange
            stateStore().markAnswered(surveyId = SURVEY_ID, answeredAtMillis = ANSWERED_AT, repeatAfterDays = 180)
            startNextLaunch()

            // Act
            val actual = stateStore().deviceRecord(SURVEY_ID)

            // Assert
            val expected = SurveyDeviceRecord(answeredAtMillis = ANSWERED_AT, repeatAfterDays = 180)
            assertThat(actual).isEqualTo(expected)
        }

        @Test
        fun `GIVEN a sheet refusal WHEN read in the next launch THEN the record is kept`() = runTest {
            // Arrange
            val refusal = SheetRefusalRecord(refusedAtMillis = ANSWERED_AT, closedForDays = 30, refusalsInRow = 1)
            stateStore().updateSheetRefusal(SURVEY_ID) { refusal }
            startNextLaunch()

            // Act
            val actual = stateStore().sheetRecords(SURVEY_ID)

            // Assert
            assertThat(actual).isEqualTo(SheetRecords(answer = null, refusal = refusal))
        }

        @Test
        fun `GIVEN a sheet refusal WHEN the survey is answered THEN the answer replaces the refusal`() = runTest {
            // Arrange
            val store = stateStore()
            store.updateSheetRefusal(SURVEY_ID) { SheetRefusalRecord(ANSWERED_AT, 30, refusalsInRow = 1) }

            // Act
            store.markAnswered(surveyId = SURVEY_ID, answeredAtMillis = ANSWERED_AT, repeatAfterDays = 180)

            // Assert
            val expected = SheetRecords(answer = SurveyDeviceRecord(ANSWERED_AT, repeatAfterDays = 180), refusal = null)
            assertThat(store.sheetRecords(SURVEY_ID)).isEqualTo(expected)
        }

        @Test
        fun `GIVEN two surveys WHEN one is answered and refused THEN the other keeps its refusal`() = runTest {
            // Arrange
            val store = stateStore()
            val otherRefusal = SheetRefusalRecord(ANSWERED_AT, 30, refusalsInRow = 1)
            store.updateSheetRefusal(OTHER_SURVEY_ID) { otherRefusal }

            // Act
            store.markAnswered(surveyId = SURVEY_ID, answeredAtMillis = ANSWERED_AT, repeatAfterDays = 180)
            store.updateSheetRefusal(SURVEY_ID) { SheetRefusalRecord(ANSWERED_AT, 30, refusalsInRow = 1) }

            // Assert
            assertThat(listOf(store.deviceRecord(SURVEY_ID), store.sheetRecords(OTHER_SURVEY_ID).refusal))
                .containsExactly(SurveyDeviceRecord(ANSWERED_AT, 180), otherRefusal)
                .inOrder()
        }

        @Test
        fun `GIVEN nothing answered WHEN read THEN there is no record`() = runTest {
            // Act
            val actual = stateStore().deviceRecord(SURVEY_ID)

            // Assert
            assertThat(actual).isNull()
        }

        /** One file allows one live DataStore, so the previous launch's store has to be gone first. */
        private suspend fun startNextLaunch() {
            dataStoreScope.coroutineContext.job.cancelAndJoin()
            dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }

        private fun stateStore() = NativeSurveyStateStore(
            dataStoreFactory = createAppDataStoreFactory(filesDir = directory, appScope = dataStoreScope),
        )
    }

    @Nested
    inner class FileFormat {

        @Test
        fun `GIVEN records written without their null terms WHEN read with explicit nulls THEN they are kept`() {
            // Arrange
            val state = NativeSurveyState(
                device = mapOf(SURVEY_ID.toString() to SurveyDeviceRecord(ANSWERED_AT, null)),
                sheetRefusals = mapOf(SURVEY_ID.toString() to SheetRefusalRecord(ANSWERED_AT, null, 1)),
            )
            val written = Json { explicitNulls = false }.encodeToString(NativeSurveyState.serializer(), state)

            // Act
            val actual = Json.decodeFromString(NativeSurveyState.serializer(), written)

            // Assert
            assertThat(actual).isEqualTo(state)
        }

        @Test
        fun `GIVEN a file from before sheet refusals WHEN read THEN the answers stay and there are no refusals`() {
            // Arrange
            val written = """{"device":{"$SURVEY_ID":{"answeredAtMillis":$ANSWERED_AT,"repeatAfterDays":180}}}"""

            // Act
            val actual = Json.decodeFromString(NativeSurveyState.serializer(), written)

            // Assert
            val expected = NativeSurveyState(mapOf(SURVEY_ID.toString() to SurveyDeviceRecord(ANSWERED_AT, 180)))
            assertThat(actual).isEqualTo(expected)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsRefusalActive {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a sheet refusal WHEN checked at a moment THEN it is active within its term`(
            model: RefusalTermModel,
        ) {
            // Act
            val actual = model.record.isActive(model.nowMillis)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            RefusalTermModel("no term", SheetRefusalRecord(ANSWERED_AT, null), ANSWERED_AT + daysMillis(1000), true),
            RefusalTermModel("within term", SheetRefusalRecord(ANSWERED_AT, 30), ANSWERED_AT + daysMillis(30) - 1, true),
            RefusalTermModel("term ended", SheetRefusalRecord(ANSWERED_AT, 30), ANSWERED_AT + daysMillis(30), false),
            RefusalTermModel("zero term", SheetRefusalRecord(ANSWERED_AT, 0), ANSWERED_AT, false),
        )

        private fun daysMillis(days: Int) = days.days.inWholeMilliseconds
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsAnswerActive {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an answer record WHEN checked at a moment THEN the answer is active within its term`(
            model: AnswerTermModel,
        ) {
            // Act
            val actual = model.record.isAnswerActive(model.nowMillis)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            AnswerTermModel("no term", SurveyDeviceRecord(ANSWERED_AT, null), ANSWERED_AT + daysMillis(1000), true),
            AnswerTermModel("within term", SurveyDeviceRecord(ANSWERED_AT, 30), ANSWERED_AT + daysMillis(30) - 1, true),
            AnswerTermModel("term ended", SurveyDeviceRecord(ANSWERED_AT, 30), ANSWERED_AT + daysMillis(30), false),
            AnswerTermModel("zero term", SurveyDeviceRecord(ANSWERED_AT, 0), ANSWERED_AT, false),
        )

        private fun daysMillis(days: Int) = days.days.inWholeMilliseconds
    }

    data class AnswerTermModel(
        val case: String,
        val record: SurveyDeviceRecord,
        val nowMillis: Long,
        val expected: Boolean,
    )

    data class RefusalTermModel(
        val case: String,
        val record: SheetRefusalRecord,
        val nowMillis: Long,
        val expected: Boolean,
    ) {
        override fun toString() = case
    }

    private companion object {
        const val ANSWERED_AT = 1_794_000_000_000L
        const val OTHER_SURVEY_ID = 999L
    }
}