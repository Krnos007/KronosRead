package com.kronosempire.kronosread

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor
import kotlin.math.roundToInt

/**
 * Retains the original XHTML tree while applying translated text.
 *
 * When the translation engine preserves paragraph line breaks and the number
 * of translated lines matches the source block count, each line is assigned
 * to its corresponding block. Otherwise a whole-chapter proportional fallback
 * is used. Inline emphasis alignment is not guaranteed by whole-chapter MT.
 */
internal object EpubMarkupPreserver {
    private val blockTags = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "blockquote", "td", "th", "figcaption", "dt", "dd", "pre"
    )

    fun applyTranslation(body: Element, translation: String) {
        val translatedLines = translation.trim()
            .split(Regex("\\r?\\n+"))
            .map(String::trim)
            .filter(String::isNotEmpty)

        val groups = collectBlockGroups(body)
        if (groups.isNotEmpty() && translatedLines.size == groups.size) {
            groups.forEachIndexed { index, group ->
                applyToNodes(group.second, translatedLines[index])
            }
            return
        }

        val allTextNodes = collectTextNodes(body)
        if (allTextNodes.isEmpty()) {
            if (translation.isNotBlank()) body.appendText(translation.trim())
            return
        }
        applyProportionally(allTextNodes, translation)
    }

    private fun collectBlockGroups(body: Element): List<Pair<Element, List<TextNode>>> {
        val groups = linkedMapOf<Element, MutableList<TextNode>>()
        NodeTraversor.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node !is TextNode || node.wholeText.isBlank()) return
                val parent = node.parent() ?: return
                if (parent.normalName() in setOf("script", "style", "noscript")) return
                val block = generateSequence<Node>(parent) { it.parentNode() }
                    .filterIsInstance<Element>()
                    .firstOrNull { it.normalName() in blockTags }
                    ?: return
                groups.getOrPut(block) { mutableListOf() }.add(node)
            }
            override fun tail(node: Node, depth: Int) = Unit
        }, body)
        return groups.map { it.key to it.value.toList() }
    }

    private fun collectTextNodes(root: Element): List<TextNode> {
        val result = mutableListOf<TextNode>()
        NodeTraversor.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node is TextNode && node.wholeText.isNotBlank()) {
                    val parentTag = node.parent()?.normalName().orEmpty()
                    if (parentTag !in setOf("script", "style", "noscript")) result += node
                }
            }
            override fun tail(node: Node, depth: Int) = Unit
        }, root)
        return result
    }

    private fun applyProportionally(nodes: List<TextNode>, translation: String) {
        val tokens = Regex("\\S+").findAll(translation.trim()).map { it.value }.toList()
        if (tokens.isEmpty()) return
        val weights = nodes.map { it.wholeText.count { char -> !char.isWhitespace() }.coerceAtLeast(1) }
        val totalWeight = weights.sum().toDouble()
        var cumulativeWeight = 0
        var tokenStart = 0
        nodes.forEachIndexed { index, node ->
            cumulativeWeight += weights[index]
            val tokenEnd = if (index == nodes.lastIndex) tokens.size else
                (cumulativeWeight / totalWeight * tokens.size).roundToInt().coerceIn(tokenStart, tokens.size)
            val original = node.wholeText
            val prefix = original.takeWhile(Char::isWhitespace)
            val suffix = original.takeLastWhile(Char::isWhitespace)
            node.text(prefix + tokens.subList(tokenStart, tokenEnd).joinToString(" ") + suffix)
            tokenStart = tokenEnd
        }
    }

    private fun applyToNodes(nodes: List<TextNode>, translatedBlock: String) {
        if (nodes.isEmpty()) return
        val tokens = Regex("\\S+").findAll(translatedBlock.trim()).map { it.value }.toList()
        if (tokens.isEmpty()) {
            nodes.forEach { node ->
                val original = node.wholeText
                node.text(original.takeWhile(Char::isWhitespace) + original.takeLastWhile(Char::isWhitespace))
            }
            return
        }
        val weights = nodes.map { it.wholeText.count { char -> !char.isWhitespace() }.coerceAtLeast(1) }
        val totalWeight = weights.sum().toDouble()
        var cumulativeWeight = 0
        var tokenStart = 0
        nodes.forEachIndexed { index, node ->
            cumulativeWeight += weights[index]
            val tokenEnd = if (index == nodes.lastIndex) tokens.size else
                (cumulativeWeight / totalWeight * tokens.size).roundToInt().coerceIn(tokenStart, tokens.size)
            val original = node.wholeText
            val prefix = original.takeWhile(Char::isWhitespace)
            val suffix = original.takeLastWhile(Char::isWhitespace)
            node.text(prefix + tokens.subList(tokenStart, tokenEnd).joinToString(" ") + suffix)
            tokenStart = tokenEnd
        }
    }
}
