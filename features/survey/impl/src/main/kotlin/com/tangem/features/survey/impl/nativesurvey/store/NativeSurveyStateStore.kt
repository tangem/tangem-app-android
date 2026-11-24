package com.tangem.features.survey.impl.nativesurvey.store

import androidx.datastore.core.DataStore
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days

/**
 * Kept apart from the saved definitions: a file that fails to parse is reset as a whole, and a broken definition
 * must not bring back a survey the user has already answered.
 */
@Singleton
internal class NativeSurveyStateStore @Inject constructor(dataStoreFactory: AppDataStoreFactory) {

    private val dataStore: DataStore<NativeSurveyState> =
        dataStoreFactory.create(defaultValue = NativeSurveyState(), fileName = FILE_NAME)

    suspend fun deviceRecord(surveyId: Long): SurveyDeviceRecord? {
        return runSuspendCatching { dataStore.data.first().device[surveyId.toString()] }
            .getOrElse { error ->
                TangemLogger.e("Native survey: failed to read the survey state", error)
                null
            }
    }

    /** Also clears this survey's sheet refusal: an answer starts the count over. */
    suspend fun markAnswered(surveyId: Long, answeredAtMillis: Long, repeatAfterDays: Int?) {
        runSuspendCatching {
            dataStore.updateData { state ->
                val key = surveyId.toString()
                val record = SurveyDeviceRecord(answeredAtMillis = answeredAtMillis, repeatAfterDays = repeatAfterDays)
                state.copy(device = state.device + (key to record), sheetRefusals = state.sheetRefusals - key)
            }
        }.onFailure { error -> TangemLogger.e("Native survey: failed to save the answer", error) }
    }

    /** One read for both: an answer clears the refusal in the same update, so two reads could miss them both. */
    suspend fun sheetRecords(surveyId: Long): SheetRecords {
        val key = surveyId.toString()
        return runSuspendCatching { dataStore.data.first() }
            .map { state -> SheetRecords(answer = state.device[key], refusal = state.sheetRefusals[key]) }
            .getOrElse { error ->
                TangemLogger.e("Native survey: failed to read the sheet refusals", error)
                SheetRecords(answer = null, refusal = null)
            }
    }

    suspend fun updateSheetRefusal(surveyId: Long, transform: (SheetRefusalRecord?) -> SheetRefusalRecord) {
        runSuspendCatching {
            dataStore.updateData { state ->
                val key = surveyId.toString()
                state.copy(sheetRefusals = state.sheetRefusals + (key to transform(state.sheetRefusals[key])))
            }
        }.onFailure { error -> TangemLogger.e("Native survey: failed to save the sheet refusal", error) }
    }

    private companion object {
        const val FILE_NAME = "native_survey_state"
    }
}

/**
 * @property device by survey id: an answer limits the survey on the device, whichever wallet gave it
 * @property sheetRefusals by survey id: closing the invitation sheet keeps it away for a while
 */
@Serializable
internal data class NativeSurveyState(
    val device: Map<String, SurveyDeviceRecord> = emptyMap(),
    val sheetRefusals: Map<String, SheetRefusalRecord> = emptyMap(),
)

internal data class SheetRecords(val answer: SurveyDeviceRecord?, val refusal: SheetRefusalRecord?)

/** A null [repeatAfterDays] is left out of the file under some DataStore JSON settings, hence the default. */
@Serializable
internal data class SurveyDeviceRecord(val answeredAtMillis: Long, val repeatAfterDays: Int? = null) {

    fun isAnswerActive(nowMillis: Long): Boolean {
        val days = repeatAfterDays ?: return true
        return nowMillis < answeredAtMillis + days.days.inWholeMilliseconds
    }
}

/**
 * A null [closedForDays] closes the sheet for good, and is left out of the file under some DataStore JSON settings,
 * hence the default.
 *
 * @property refusalsInRow refusals since the last answer, reset by the second one
 */
@Serializable
internal data class SheetRefusalRecord(
    val refusedAtMillis: Long,
    val closedForDays: Int? = null,
    val refusalsInRow: Int = 0,
) {

    fun isActive(nowMillis: Long): Boolean {
        val days = closedForDays ?: return true
        return nowMillis < refusedAtMillis + days.days.inWholeMilliseconds
    }
}