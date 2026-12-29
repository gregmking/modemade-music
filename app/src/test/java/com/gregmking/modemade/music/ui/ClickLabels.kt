package com.gregmking.modemade.music.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider

/** Finds something by what its tap is announced to do: the mini player is named by its song. */
internal fun SemanticsNodeInteractionsProvider.onNodeWithClickLabel(label: String): SemanticsNodeInteraction =
    onNode(SemanticsMatcher("click label is '$label'") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label })

/** An album by its name, whether the skin writes it under the cover or only tells TalkBack. */
internal fun hasTitle(title: String) = androidx.compose.ui.test.SemanticsMatcher("is titled '$title'") { node ->
    val text = node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text }
    val said = node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { emptyList() }
    title in text || said.any { it == title || it.startsWith("$title, ") }
}
