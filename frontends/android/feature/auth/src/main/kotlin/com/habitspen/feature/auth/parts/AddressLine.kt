package com.habitspen.feature.auth.parts

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/** [body] with [part], an address in it, in bold. */
internal fun withStrong(body: String, part: String, ink: Color): AnnotatedString = buildAnnotatedString {
    val at = body.indexOf(part)
    if (at < 0) {
        append(body)
        return@buildAnnotatedString
    }
    append(body.substring(startIndex = 0, endIndex = at))
    withStyle(SpanStyle(color = ink, fontWeight = FontWeight.Bold)) { append(part) }
    append(body.substring(at + part.length))
}
