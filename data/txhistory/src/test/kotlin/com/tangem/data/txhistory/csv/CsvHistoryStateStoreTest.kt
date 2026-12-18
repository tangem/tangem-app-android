package com.tangem.data.txhistory.csv

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.CsvExportSource
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File

internal class CsvHistoryStateStoreTest {

    private val prefs = createAppPreferencesStore(
        dispatchers = TestingCoroutineDispatcherProvider(),
        preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
    )
    private val store = CsvHistoryStateStore(appPreferencesStore = prefs, json = NetworkJsonFactory.create())

    private fun createCompleted() = CsvHistoryLoadState.Completed(
        userWalletId = WALLET_ID,
        file = File.createTempFile("csv_history_report", ".csv").apply { deleteOnExit() },
        completedAtMillis = COMPLETED_AT_MILLIS,
    )

    @Nested
    inner class Get {

        @Test
        fun `GIVEN nothing stored WHEN get THEN not started`() = runTest {
            // Act
            val actual = store.get()

            // Assert
            assertThat(actual).isEqualTo(CsvHistoryLoadState.NotStarted)
        }

        @Test
        fun `GIVEN a completed record whose file was deleted WHEN get THEN not started`() = runTest {
            // Arrange
            val completed = createCompleted()
            store.save(completed)
            completed.file.delete()

            // Act
            val actual = store.get()

            // Assert
            assertThat(actual).isEqualTo(CsvHistoryLoadState.NotStarted)
        }

        @Test
        fun `GIVEN a record that cannot be decoded WHEN get THEN not started`() = runTest {
            // Arrange
            prefs.editData { it[stringPreferencesKey(STATE_KEY)] = "{\"type\":\"garbage\"" }

            // Act
            val actual = store.get()

            // Assert
            assertThat(actual).isEqualTo(CsvHistoryLoadState.NotStarted)
        }
    }

    @Nested
    inner class LegacyRecord {

        @Test
        fun `GIVEN a record in progress stored without a source WHEN get THEN the source is upload`() = runTest {
            // Arrange
            store.save(CsvHistoryLoadState.InProgress(WALLET_ID, CsvExportSource.ExportAgain))
            val stored = prefs.data.first()[stringPreferencesKey(STATE_KEY)].orEmpty()
            val withoutSource = JsonObject(Json.parseToJsonElement(stored).jsonObject - "source")
            prefs.editData { it[stringPreferencesKey(STATE_KEY)] = withoutSource.toString() }

            // Act
            val actual = store.get()

            // Assert
            assertThat(actual).isEqualTo(CsvHistoryLoadState.InProgress(WALLET_ID, CsvExportSource.Upload))
        }
    }

    @Nested
    inner class State {

        @Test
        fun `GIVEN nothing stored WHEN state is collected THEN not started is emitted first`() = runTest {
            store.state.test {
                // Assert
                assertThat(awaitItem()).isEqualTo(CsvHistoryLoadState.NotStarted)
                expectNoEvents()
            }
        }

        @Test
        fun `GIVEN a collected state WHEN in progress then completed are saved THEN they are emitted in order`() =
            runTest {
                // Arrange
                val completed = createCompleted()

                store.state.test {
                    assertThat(awaitItem()).isEqualTo(CsvHistoryLoadState.NotStarted)

                    // Act
                    store.save(CsvHistoryLoadState.InProgress(WALLET_ID))
                    store.save(completed)

                    // Assert
                    assertThat(awaitItem()).isEqualTo(CsvHistoryLoadState.InProgress(WALLET_ID))
                    assertThat(awaitItem()).isEqualTo(completed)
                    expectNoEvents()
                }
            }

        @Test
        fun `GIVEN a stored state WHEN the same state is saved again THEN it is not emitted twice`() = runTest {
            // Arrange
            store.save(CsvHistoryLoadState.Failed(WALLET_ID))

            store.state.test {
                assertThat(awaitItem()).isEqualTo(CsvHistoryLoadState.Failed(WALLET_ID))

                // Act
                store.save(CsvHistoryLoadState.Failed(WALLET_ID))

                // Assert
                expectNoEvents()
            }
        }

        @Test
        fun `GIVEN a stored state WHEN an unrelated preference changes THEN nothing is emitted`() = runTest {
            // Arrange
            store.save(CsvHistoryLoadState.InProgress(WALLET_ID))

            store.state.test {
                assertThat(awaitItem()).isEqualTo(CsvHistoryLoadState.InProgress(WALLET_ID))

                // Act
                prefs.editData { it[stringPreferencesKey("unrelated_key")] = "value" }

                // Assert
                expectNoEvents()
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Save {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a state WHEN saved THEN it is read back whole`(model: RoundTripModel) = runTest {
            // Arrange
            val state = model.state(createCompleted())

            // Act
            store.save(state)

            // Assert
            assertThat(store.get()).isEqualTo(state)
        }

        @Test
        fun `GIVEN a completed record WHEN in progress is saved THEN it replaces the record as a whole`() = runTest {
            // Arrange
            store.save(createCompleted())

            // Act
            store.save(CsvHistoryLoadState.InProgress(OTHER_WALLET_ID))

            // Assert
            assertThat(store.get()).isEqualTo(CsvHistoryLoadState.InProgress(OTHER_WALLET_ID))
            assertThat(prefs.data.first().asMap().keys.map { it.name }).containsExactly(STATE_KEY)
        }

        @Test
        fun `GIVEN a stored record WHEN not started is saved THEN the record is removed`() = runTest {
            // Arrange
            store.save(createCompleted())

            // Act
            store.save(CsvHistoryLoadState.NotStarted)

            // Assert
            assertThat(store.get()).isEqualTo(CsvHistoryLoadState.NotStarted)
            assertThat(prefs.data.first().asMap()).isEmpty()
        }

        private fun provideTestModels() = listOf(
            RoundTripModel(label = "in progress") { CsvHistoryLoadState.InProgress(WALLET_ID) },
            RoundTripModel(label = "in progress by export again") {
                CsvHistoryLoadState.InProgress(WALLET_ID, CsvExportSource.ExportAgain)
            },
            RoundTripModel(label = "failed") { CsvHistoryLoadState.Failed(WALLET_ID) },
            RoundTripModel(label = "completed") { completed -> completed },
        )
    }

    @Nested
    inner class Clear {

        @Test
        fun `GIVEN a stored record WHEN clear THEN the record is removed`() = runTest {
            // Arrange
            store.save(CsvHistoryLoadState.Failed(WALLET_ID))

            // Act
            store.clear()

            // Assert
            assertThat(store.get()).isEqualTo(CsvHistoryLoadState.NotStarted)
            assertThat(prefs.data.first().asMap()).isEmpty()
        }
    }

    class RoundTripModel(
        private val label: String,
        val state: (completed: CsvHistoryLoadState.Completed) -> CsvHistoryLoadState,
    ) {
        override fun toString() = label
    }

    private companion object {
        const val STATE_KEY = "csv_history_load_state"
        val WALLET_ID = UserWalletId("0123456789abcdef")
        val OTHER_WALLET_ID = UserWalletId("fedcba9876543210")
        const val COMPLETED_AT_MILLIS = 1_790_025_057_000L
    }
}