package com.tangem.features.earn.flow.impl.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.earn.flow.impl.ui.state.EarnLegalUM

/** A link whose title a translation leaves out of the caption is skipped: the caption stays readable */
@Composable
internal fun EarnAgreementCaption(legal: EarnLegalUM.Agreement, modifier: Modifier = Modifier) {
    val caption = legal.caption.resolveReference()
    val links = legal.links.map { link -> link.title.resolveReference() to link.url }
    val linkStyle = SpanStyle(color = TangemTheme.colors3.text.primary)

    Text(
        modifier = modifier.fillMaxWidth(),
        text = linkedCaption(caption = caption, links = links, linkStyle = linkStyle, onClick = legal.onClick),
        style = TangemTheme.typography3.caption.medium,
        color = TangemTheme.colors3.text.secondary,
        textAlign = TextAlign.Center,
    )
}

private fun linkedCaption(
    caption: String,
    links: List<Pair<String, String>>,
    linkStyle: SpanStyle,
    onClick: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    val ranges = links
        .mapNotNull { (title, url) ->
            val start = caption.indexOf(title)
            if (start < 0 || title.isEmpty()) null else Triple(start, start + title.length, url)
        }
        .sortedBy { it.first }
    var cursor = 0
    ranges.forEach { (start, end, url) ->
        if (start < cursor) return@forEach
        append(caption.substring(cursor, start))
        withLink(LinkAnnotation.Clickable(url, linkInteractionListener = { onClick(url) })) {
            withStyle(linkStyle) { append(caption.substring(start, end)) }
        }
        cursor = end
    }
    append(caption.substring(cursor))
}