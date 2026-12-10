package com.tangem.features.allservices.impl.intro

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.allservices.impl.R
import kotlinx.collections.immutable.ImmutableList

@Composable
internal fun AllServicesIntroScreen(
    state: AllServicesIntroUM,
    onContinueClick: () -> Unit,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(TangemTheme.colors3.bg.primary)) {
        Image(
            painter = painterResource(state.heroResId),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth(),
        )
        IntroContent(state = state, onContinueClick = onContinueClick, onCloseClick = onCloseClick)
    }
}

@Composable
private fun IntroContent(state: AllServicesIntroUM, onContinueClick: () -> Unit, onCloseClick: () -> Unit) {
    TangemTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        rootBackgroundColor = TangemTheme.colors3.bg.primary,
        topBar = {
            TangemTopNavigation(
                endButton = { TangemButton.Close(onClick = onCloseClick) },
                fadeEnabled = false,
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = contentPadding.calculateBottomPadding()),
        ) {
            // Continue stays pinned; on a short screen or with large text the content above it scrolls
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    Description(state = state, modifier = Modifier.padding(bottom = 12.dp))
                }
            }
            TangemButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                variant = TangemButton.Variant.Primary,
                size = TangemButton.Size.X12,
                text = resourceReference(R.string.common_continue),
                onClick = onContinueClick,
            )
        }
    }
}

@Composable
private fun Description(state: AllServicesIntroUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Text(
            text = state.title.resolveReference(),
            style = TangemTheme.typography3.heading.medium,
            color = TangemTheme.colors3.text.primary,
        )
        state.subtitle?.let { subtitle ->
            Text(
                text = subtitle.resolveReference(),
                style = TangemTheme.typography3.subheading.medium,
                color = TangemTheme.colors3.text.secondary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (state.points.isNotEmpty()) {
            Points(points = state.points, modifier = Modifier.padding(top = 24.dp))
        }
    }
}

@Composable
private fun Points(points: ImmutableList<AllServicesIntroUM.PointUM>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        points.forEach { point ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    imageVector = point.icon,
                    contentDescription = null,
                    tint = TangemTheme.colors3.icon.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(text = pointText(point = point), style = TangemTheme.typography3.subheading.medium)
            }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun pointText(point: AllServicesIntroUM.PointUM): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = TangemTheme.colors3.text.primary)) { append(point.lead.resolveReference()) }
    append(' ')
    withStyle(SpanStyle(color = TangemTheme.colors3.text.secondary)) { append(point.description.resolveReference()) }
}

@Preview(showBackground = true, heightDp = 874)
@Preview(showBackground = true, heightDp = 874, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_AllServicesIntroScreen(
    @PreviewParameter(AllServicesIntroPreviewProvider::class) market: AllServicesMarket,
) {
    TangemThemePreviewRedesign {
        AllServicesIntroScreen(state = allServicesIntroUM(market), onContinueClick = {}, onCloseClick = {})
    }
}

private class AllServicesIntroPreviewProvider : PreviewParameterProvider<AllServicesMarket> {
    override val values: Sequence<AllServicesMarket> = AllServicesMarket.entries.asSequence()
}