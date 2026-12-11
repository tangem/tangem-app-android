package com.tangem.features.feed.ui.v2

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import com.tangem.core.media.ui.VideoSurface
import com.tangem.core.media.ui.VideoSurfaceType
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.ui.v2.state.FeedVideoBannerUM
import com.tangem.core.res.R as CoreResR

@Composable
internal fun FeedVideoBanner(state: FeedVideoBannerUM, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TangemSurface(
        modifier = modifier,
        color = Color.Transparent,
        shape = FeedBlockShape,
        onClick = onClick,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val video = state.video
            if (video == null) {
                BannerPoster(state = state, modifier = Modifier.fillMaxSize())
            } else {
                VideoSurface(state = video, modifier = Modifier.fillMaxSize(), type = VideoSurfaceType.TextureView) {
                    BannerPoster(state = state, modifier = Modifier.matchParentSize())
                }
            }
            BannerTexts(state = state, modifier = Modifier.align(Alignment.BottomStart))
        }
    }
}

@Composable
private fun BannerPoster(state: FeedVideoBannerUM, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(state.poster),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

@Composable
private fun BannerTexts(state: FeedVideoBannerUM, modifier: Modifier = Modifier) {
    FixedFontScale {
        Column(
            modifier = modifier.padding(all = 16.dp),
            verticalArrangement = Arrangement.spacedBy(space = 2.dp),
        ) {
            Text(
                text = state.caption.resolveReference(),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.staticDark.secondary,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
            )
            Text(
                text = state.message.resolveReference(),
                style = TangemTheme.typography3.subheading.medium,
                color = TangemTheme.colors3.text.staticDark.primary,
                overflow = TextOverflow.Ellipsis,
                maxLines = 3,
            )
        }
    }
}

@Composable
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun FeedVideoBanner_Preview() {
    TangemThemePreviewRedesign {
        FeedVideoBanner(
            state = FeedVideoBannerUM(
                caption = resourceReference(CoreResR.string.prediction_feed_banner_caption),
                message = resourceReference(CoreResR.string.prediction_feed_banner_message),
                poster = R.drawable.ill_polymarket_feed_banner_poster,
                video = null,
            ),
            onClick = {},
            modifier = Modifier.size(width = 186.dp, height = 192.dp),
        )
    }
}