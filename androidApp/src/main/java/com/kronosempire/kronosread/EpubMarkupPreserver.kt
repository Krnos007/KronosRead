package com.kronosempire.kronosread

import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor
import kotlin.math.roundToInt

/**
 * Replaces chapter text while keeping the source XHTML element tree intact.
 *
 * A chapter is translated as one unit by the existing translation pipeline.
 * Since sentence-level alignment is not available, translated words are
 * distributed proportionally across the original non-empty text nodes. This
 * preserves anchors, inline formatting, image positions, IDs, and other
 * structural elements, although exact inline emphasis-to-word alignment is
 * not guaranteed.
 */
internal object EpubMarkupPreserver {
    fun applyTranslation(body: Element, translation: String) {
        val tokens = Regex("\\S+").findAll(translation.trim()).map { it.value }.toList()
        if (tokens.isEmpty()) return

        val textNodes = mutableListOf<TextNode>()
        NodeTraversor.traverse(object : NodeVisitor {
            override fun head(node: org.jsoup.nodes.Node, depth: Int) {
                if (node is TextNode && node.wholeText().any { !it.isWhitespace() }) {
                    val parentTag = node.parent()?.normalName().orEmpty()
                    if (parentTag !in setOf("script", "style", "noscript")) textNodes += node
                }
            }
            override fun tail(node: org.jsoup.nodes.Node, depth: Int) = Unit
        }, body)

        if (textNodes.isEmpty()) {
            body.appendText(translation.trim())
            return
        }

        val weights = textNodes.map { node ->
            node.wholeText().count { !it.isWhitespace() }.coerceAtLeast(1)
        }
        val totalWeight = weights.sum().toDouble()
        var cumulativeWeight = 0
        var tokenStart = 0

        textNodes.forEachIndexed { index, node ->
            cumulativeWeight += weights[index]
            val tokenEnd = if (index == textNodes.lastIndex) tokens.size else {
                (cumulativeWeight / totalWeight * tokens.size).roundToInt()
                    .coerceIn(tokenStart, tokens.size)
            }
            val original = node.wholeText()
            val prefix = original.takeWhile { it.isWhitespace() }
            val suffix = original.takeLastWhile { it.isWhitespace() }
            val replacement = tokens.subList(tokenStart, tokenEnd).joinToString(" ")
            node.text(prefix + replacement + suffix)
            tokenStart = tokenEnd
        }
    }
}
