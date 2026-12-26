package com.batteryscout.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.ui.theme.BatteryScoutColors as Ink

private val markdownInline = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__|`([^`]+)`|\\*([^*]+)\\*")
private val markdownHeading = Regex("^(#{1,6})\\s+(.+)")

private fun richLine(value: String) = buildAnnotatedString {
    var cursor = 0
    markdownInline.findAll(value).forEach { match ->
        append(value.substring(cursor, match.range.first))
        val groups = match.groupValues
        when {
            groups[3].isNotEmpty() -> withStyle(SpanStyle(fontFamily=FontFamily.Monospace,color=Ink.Blue)) { append(groups[3]) }
            groups[4].isNotEmpty() -> withStyle(SpanStyle(fontStyle=FontStyle.Italic)) { append(groups[4]) }
            else -> withStyle(SpanStyle(fontWeight=FontWeight.Bold)) { append(groups[1].ifEmpty { groups[2] }) }
        }
        cursor = match.range.last + 1
    }
    append(value.substring(cursor))
}

@Composable
internal fun ReportMarkdown(markdown: String) {
    val lines = remember(markdown) { markdown.lines() }
    SelectionContainer {
        Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
            var code = false
            lines.forEach { raw ->
                val line = raw.trim()
                val heading = markdownHeading.matchEntire(line)
                when {
                    line.startsWith("```") -> code = !code
                    code -> Text(raw,Modifier.fillMaxWidth().background(Ink.Card2).padding(6.dp),fontFamily=FontFamily.Monospace)
                    line.isBlank() -> Unit
                    line.startsWith("#") && heading != null -> Text(richLine(heading.groupValues[2]),color=Ink.Blue,fontWeight=FontWeight.Bold,fontSize=18.sp)
                    line == "---" || line == "***" -> HorizontalDivider(color=Ink.Line)
                    line.startsWith(">") -> Text(richLine(line.drop(1).trim()),Modifier.fillMaxWidth().background(Ink.Card2).padding(10.dp),color=Ink.Muted)
                    else -> Text(richLine(line.replaceFirst(Regex("^[-*+]\\s+"),"• ")),color=Ink.Text,fontSize=15.sp,lineHeight=23.sp)
                }
            }
        }
    }
}
