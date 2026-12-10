package com.tangem.features.onramp.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import coil.compose.AsyncImage
import com.tangem.core.res.R
import com.tangem.core.ui.components.SpacerWMax
import com.tangem.core.ui.components.appbar.AppBarWithBackButton
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.ResidenceSettingsScreenTestTags
import com.tangem.core.ui.utils.WindowInsetsZero
import com.tangem.features.onramp.settings.entity.OnrampSettingsItemUM
import com.tangem.features.onramp.settings.entity.OnrampSettingsUM
import kotlinx.collections.immutable.ImmutableList
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun OnrampSettingsContent(state: OnrampSettingsUM, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsetsZero,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = {
            AppBarWithBackButton(
                modifier = Modifier.statusBarsPadding(),
                onBackClick = state.onBack,
                text = stringResourceSafe(id = R.string.onramp_settings_title),
                iconRes = CoreUiR.drawable.ic_close_24,
            )
        },
        content = { innerPadding ->
            Content(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                items = state.items,
            )
        },
    )
}

@Composable
private fun Content(items: ImmutableList<OnrampSettingsItemUM>, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        items.fastForEach { model ->
            key(model) {
                when (model) {
                    is OnrampSettingsItemUM.Residence -> ResidenceSection(model)
                }
            }
        }
    }
}

@Composable
private fun ResidenceSection(state: OnrampSettingsItemUM.Residence, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(TangemTheme.colors3.bg.secondary)
                .clickable(onClick = state.onClick)
                .padding(12.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResourceSafe(id = R.string.onramp_settings_residence),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography.subtitle2,
            )
            SpacerWMax()
            AsyncImage(
                modifier = Modifier.size(20.dp),
                model = state.flagUrl,
                contentDescription = null,
            )
            Text(
                text = state.countryName,
                color = TangemTheme.colors3.text.primary,
                style = TangemTheme.typography.body2,
                modifier = Modifier.testTag(ResidenceSettingsScreenTestTags.COUNTRY_NAME),
            )
            Icon(
                painter = painterResource(id = CoreUiR.drawable.ic_chevron_right_24),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.secondary,
            )
        }
        Text(
            text = stringResourceSafe(id = R.string.onramp_settings_residence_description),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography.caption2,
        )
    }
}