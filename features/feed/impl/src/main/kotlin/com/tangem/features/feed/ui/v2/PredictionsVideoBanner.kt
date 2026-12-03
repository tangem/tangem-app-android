package com.tangem.features.feed.ui.v2

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.media.VideoSurfaceState
import com.tangem.core.media.ui.VideoSurface
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.feed.impl.R

private val VideoEdgeColor = Color(color = 0xFFA056F4)
private val TextBackdropColor = Color(color = 0xFFA967FD)

@Composable
internal fun PredictionsVideoBanner(video: VideoSurfaceState?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TangemSurface(
        modifier = modifier,
        color = VideoEdgeColor,
        shape = FeedBlockShape,
        onClick = onClick,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val mediaModifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .aspectRatio(ratio = 1f)
            if (video == null) {
                BannerPoster(modifier = mediaModifier)
            } else {
                VideoSurface(state = video, modifier = mediaModifier) {
                    BannerPoster(modifier = Modifier.matchParentSize())
                }
            }
            BannerTexts(modifier = Modifier.align(Alignment.BottomStart))
        }
    }
}

@Composable
private fun BannerPoster(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ill_polymarket_feed_banner_poster),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@Composable
private fun BannerTexts(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth()) {
        TangemFade(
            position = TangemFade.Position.Bottom,
            backgroundColor = TextBackdropColor,
            modifier = Modifier.matchParentSize(),
        )
        FixedFontScale {
            Column(
                modifier = Modifier.padding(all = 16.dp),
                verticalArrangement = Arrangement.spacedBy(space = 2.dp),
            ) {
                Text(
                    text = stringResourceSafe(R.string.prediction_feed_banner_caption),
                    style = TangemTheme.typography3.caption.medium,
                    color = TangemTheme.colors3.text.staticDark.secondary,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                )
                Text(
                    text = stringResourceSafe(R.string.prediction_feed_banner_message),
                    style = TangemTheme.typography3.subheading.medium,
                    color = TangemTheme.colors3.text.staticDark.primary,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 3,
                )
            }
        }
    }
}

@Composable
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun PredictionsVideoBanner_Preview() {
    TangemThemePreviewRedesign {
        PredictionsVideoBanner(video = null, onClick = {}, modifier = Modifier.size(width = 186.dp, height = 192.dp))
    }
}