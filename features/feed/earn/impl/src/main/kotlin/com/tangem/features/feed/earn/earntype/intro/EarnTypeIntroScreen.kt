package com.tangem.features.feed.earn.earntype.intro

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.R
import com.tangem.core.ui.components.haze.hazeForegroundEffectTangem
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.domain.models.earn.PreselectedEarnType
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import kotlinx.collections.immutable.ImmutableList
import com.tangem.core.res.R as CoreResR

@Composable
internal fun EarnTypeIntroScreen(
    state: EarnTypeIntroUM,
    onContinueClick: () -> Unit,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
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
                    Hero(type = state.type, modifier = Modifier.height(260.dp))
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
                text = resourceReference(CoreResR.string.common_continue),
                onClick = onContinueClick,
            )
        }
    }
}

/**
 * The token details Earn block icon and its blurred glow, scaled up from 40.dp, over a faint light that
 * reaches the screen edges. Staking's icon is blue already; yield's green one is tinted to match.
 */
@Composable
private fun Hero(type: PreselectedEarnType, modifier: Modifier = Modifier) {
    val brand = TangemTheme.colors3.text.brand
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .size(88.dp)
                .hazeForegroundEffectTangem(
                    style = HazeStyle(
                        backgroundColor = Color.Transparent,
                        tint = HazeTint(Color.Transparent),
                        blurRadius = 60.dp,
                    ),
                ) {
                    blurredEdgeTreatment = BlurredEdgeTreatment.Unbounded
                }
                .background(color = brand.copy(alpha = 0.7f), shape = CircleShape),
        )
        when (type) {
            PreselectedEarnType.Staking -> Image(
                painter = painterResource(id = R.drawable.ic_staking_40),
                contentDescription = null,
                modifier = Modifier.size(148.dp),
            )
            PreselectedEarnType.Yield -> Icon(
                painter = painterResource(id = R.drawable.ic_yield_40),
                contentDescription = null,
                tint = brand,
                modifier = Modifier.size(148.dp),
            )
        }
    }
}

@Composable
private fun Description(state: EarnTypeIntroUM, modifier: Modifier = Modifier) {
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
        Text(
            text = state.subtitle.resolveReference(),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
            modifier = Modifier.padding(top = 8.dp),
        )
        Points(points = state.points, modifier = Modifier.padding(top = 24.dp))
    }
}

@Composable
private fun Points(points: ImmutableList<EarnTypeIntroUM.PointUM>, modifier: Modifier = Modifier) {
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
private fun pointText(point: EarnTypeIntroUM.PointUM): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = TangemTheme.colors3.text.primary)) { append(point.lead.resolveReference()) }
    append(' ')
    withStyle(SpanStyle(color = TangemTheme.colors3.text.secondary)) { append(point.description.resolveReference()) }
}

@Preview(showBackground = true, heightDp = 874)
@Preview(showBackground = true, heightDp = 874, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_EarnTypeIntroScreen(
    @PreviewParameter(EarnTypeIntroPreviewProvider::class) type: PreselectedEarnType,
) {
    TangemThemePreviewRedesign {
        EarnTypeIntroScreen(state = earnTypeIntroUM(type), onContinueClick = {}, onCloseClick = {})
    }
}

private class EarnTypeIntroPreviewProvider : PreviewParameterProvider<PreselectedEarnType> {
    override val values: Sequence<PreselectedEarnType> = PreselectedEarnType.entries.asSequence()
}