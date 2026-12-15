package com.tangem.data.txhistory.csv

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsv
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import java.io.File
import java.time.Instant

internal class CsvHistoryReportStoreTest {

    @TempDir
    lateinit var filesDir: File

    private val store by lazy {
        CsvHistoryReportStore(
            applicationContext = mockk<Context> { every { filesDir } returns this@CsvHistoryReportStoreTest.filesDir },
        )
    }

    @Test
    fun `GIVEN no reports folder WHEN create THEN a file with the header named by wallet and date is made in it`() {
        // Act
        val actual = store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS)

        // Assert
        assertThat(actual).isEqualTo(File(File(filesDir, "csv_history_reports"), "Main wallet_2026-11-27_14-30-05.csv"))
        assertThat(actual.isFile).isTrue()
        assertThat(actual.readText()).isEqualTo(BlockpitCsv.HEADER + "\n")
    }

    @Test
    fun `GIVEN a report of the same name WHEN create THEN it is replaced by one with the header only`() {
        // Arrange
        store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS).writeText("old report")

        // Act
        val actual = store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS)

        // Assert
        assertThat(actual.readText()).isEqualTo(BlockpitCsv.HEADER + "\n")
    }

    @Test
    fun `GIVEN two dumps of one wallet WHEN create THEN each gets a file of its own`() {
        // Act
        val first = store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS)
        val second = store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS + 1_000L)

        // Assert
        assertThat(first).isNotEqualTo(second)
        assertThat(first.exists()).isTrue()
        assertThat(second.exists()).isTrue()
    }

    @Test
    fun `GIVEN reports of several wallets WHEN clear THEN none of them is left`() {
        // Arrange
        val first = store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS)
        val second = store.create(walletName = "Savings", createdAtMillis = DUMP_MILLIS)

        // Act
        store.clear()

        // Assert
        assertThat(first.exists()).isFalse()
        assertThat(second.exists()).isFalse()
    }

    @Test
    fun `GIVEN no reports folder WHEN clear THEN nothing fails`() {
        // Act
        store.clear()

        // Assert
        assertThat(File(filesDir, "csv_history_reports").exists()).isFalse()
    }

    @Test
    fun `GIVEN a cleared folder WHEN create THEN a new report with the header only is made`() {
        // Arrange
        store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS).writeText("old report")
        store.clear()

        // Act
        val actual = store.create(walletName = "Main wallet", createdAtMillis = DUMP_MILLIS)

        // Assert
        assertThat(actual.isFile).isTrue()
        assertThat(actual.readText()).isEqualTo(BlockpitCsv.HEADER + "\n")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WalletName {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a wallet name WHEN create THEN the file name keeps only what a file name can hold`(
            model: NameModel,
        ) {
            // Act
            val actual = store.create(walletName = model.walletName, createdAtMillis = DUMP_MILLIS)

            // Assert
            assertThat(actual.name).isEqualTo(model.expectedFileName)
        }

        private fun provideTestModels() = listOf(
            NameModel(walletName = "Main/Savings", expectedFileName = "Main_Savings_$DATE.csv"),
            NameModel(walletName = """a\b:c*d?e"f<g>h|i""", expectedFileName = "a_b_c_d_e_f_g_h_i_$DATE.csv"),
            NameModel(walletName = "Line\nbreak", expectedFileName = "Line_break_$DATE.csv"),
            NameModel(walletName = "Кошелёк 1", expectedFileName = "Кошелёк 1_$DATE.csv"),
            NameModel(walletName = "  padded  ", expectedFileName = "padded_$DATE.csv"),
            NameModel(walletName = "", expectedFileName = "wallet_$DATE.csv"),
            NameModel(walletName = "   ", expectedFileName = "wallet_$DATE.csv"),
            NameModel(walletName = "a".repeat(100), expectedFileName = "${"a".repeat(64)}_$DATE.csv"),
        )
    }

    data class NameModel(val walletName: String, val expectedFileName: String)

    private companion object {
        const val DATE = "2026-11-27_14-30-05"
        val DUMP_MILLIS = Instant.parse("2026-11-27T14:30:05Z").toEpochMilli()
    }
}