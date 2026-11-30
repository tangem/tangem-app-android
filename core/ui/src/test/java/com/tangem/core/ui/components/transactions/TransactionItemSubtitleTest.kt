package com.tangem.core.ui.components.transactions

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.ContentSubtitle
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import org.junit.jupiter.api.Test

internal class TransactionItemSubtitleTest {

    @Test
    fun `GIVEN empty plain subtitle WHEN isShown THEN false`() {
        assertThat(ContentSubtitle.Plain(TextReference.EMPTY).isShown).isFalse()
    }

    @Test
    fun `GIVEN plain subtitle with text WHEN isShown THEN true`() {
        assertThat(ContentSubtitle.Plain(stringReference("Expected by 1 Dec")).isShown).isTrue()
    }

    @Test
    fun `GIVEN non-plain subtitle with empty text WHEN isShown THEN true`() {
        assertThat(ContentSubtitle.PlainAddress(text = TextReference.EMPTY, address = "").isShown).isTrue()
    }
}