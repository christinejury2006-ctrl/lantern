package com.crimsonlibrary.app

/** Format-neutral document blocks used by the bounded legacy MOBI reader. */
object MobiBookDocument {
    data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val sizePt: Float? = null, val link: String? = null)
    data class Paragraph(val text: String, val heading: Int = 0, val listLevel: Int? = null, val listLabel: String? = null, val runs: List<Run> = emptyList(), val alignment: String = "left", val images: List<String> = emptyList())
    sealed class Block { abstract val start: Int
        data class Text(override val start: Int) : Block()
        data class TableRow(override val start: Int, val cells: List<List<Int>>) : Block()
    }
    data class Document(val paragraphs: List<Paragraph>, val title: String?, val author: String?, val blocks: List<Block> = paragraphs.indices.map { Block.Text(it) }, val images: Map<String, ByteArray> = emptyMap(), val anchors: Map<String, Int> = emptyMap())
}
