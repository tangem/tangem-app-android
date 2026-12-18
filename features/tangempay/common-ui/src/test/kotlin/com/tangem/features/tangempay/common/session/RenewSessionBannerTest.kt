package com.tangem.features.tangempay.common.session

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_warning_20_filled
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import com.tangem.core.ui.R as CoreUiR

internal class RenewSessionBannerTest {

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN wallet type WHEN createRenewSessionBannerState THEN neutral warning banner with primary renew button`(
        isColdWallet: Boolean,
    ) {
        // Arrange
        val onRenewClick: () -> Unit = {}

        // Act
        val actual = createRenewSessionBannerState(onRenewClick = onRenewClick, isColdWallet = isColdWallet)

        // Assert
        val expected = TangemMessageBanner.State(
            title = resourceReference(R.string.tangempay_sync_needed_title),
            variant = TangemMessageBanner.Variant.Light,
            description = resourceReference(R.string.tangempay_sync_needed_body),
            primaryButton = TangemMessageBanner.Button(
                text = resourceReference(R.string.tangempay_sync_needed_button),
                onClick = onRenewClick,
                iconEnd = TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_tangem_24).copy(tint = null)
                    .takeIf { isColdWallet },
            ),
            iconStart = TangemIconUM.Icon(imageVector = Icons.ic_warning_20_filled),
        )
        assertThat(actual.withoutIconTints()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN banner state WHEN renew button clicked THEN callback invoked once`() {
        // Arrange
        val onRenewClick: () -> Unit = mockk(relaxed = true)
        val state = createRenewSessionBannerState(onRenewClick = onRenewClick, isColdWallet = false)

        // Act
        state.primaryButton?.onClick?.invoke()

        // Assert
        verify(exactly = 1) { onRenewClick() }
    }

    @Test
    fun `GIVEN renew session banner WHEN withRenewSessionProgress THEN only renew button shows progress`() {
        // Arrange
        val state = createRenewSessionBannerState(onRenewClick = {}, isColdWallet = false)

        // Act
        val actual = state.withRenewSessionProgress(isLoading = true)

        // Assert
        val renewButton = requireNotNull(state.primaryButton)
        assertThat(actual).isEqualTo(state.copy(primaryButton = renewButton.copy(isLoading = true)))
    }

    @Test
    fun `GIVEN banner without primary button WHEN withRenewSessionProgress THEN banner unchanged`() {
        // Arrange
        val state = TangemMessageBanner.State(
            title = stringReference("Title"),
            secondaryButton = TangemMessageBanner.Button(text = stringReference("Action"), onClick = {}),
        )

        // Act
        val actual = state.withRenewSessionProgress(isLoading = true)

        // Assert
        assertThat(actual).isEqualTo(state)
    }

    private fun TangemMessageBanner.State.withoutIconTints() = copy(
        iconStart = iconStart?.withoutTint(),
        primaryButton = primaryButton?.let { button -> button.copy(iconEnd = button.iconEnd?.withoutTint()) },
    )

    private fun TangemIconUM.withoutTint(): TangemIconUM = (this as? TangemIconUM.Icon)?.copy(tint = null) ?: this
}