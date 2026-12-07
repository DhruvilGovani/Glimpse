package com.glimpse.files.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object DocxThumbRenderer {
    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    private data class DocxRun(
        val text: String,
        val bold: Boolean,
        val italic: Boolean,
        val sizePt: Float?,
        val color: Int?,
        val imageRelId: String?
    )

    private sealed class DocxBlock {
        data class Paragraph(
            val align: String,
            val headingLevel: Int, // 0 = normal, 1..3 = heading
            val runs: List<DocxRun>
        ) : DocxBlock()

        data class Table(
            val rows: List<List<String>>
        ) : DocxBlock()
    }

    fun renderFirstPage(file: File, targetWidthPx: Int = 420): Bitmap? {
        if (!file.isFile) return null
        var zf: ZipFile? = null
        return try {
            zf = ZipFile(file)
            val docEntry = zf.getEntry("word/document.xml") ?: return null
            val rels = parseWordRels(zf)
            val blocks = parseDocumentBlocks(zf.getInputStream(docEntry))

            val outW = targetWidthPx.coerceIn(280, 640)
            val outH = (outW * 1.294f).roundToInt() // US Letter / A4 aspect
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)

            // Scale factor: standard Letter page width = 612 pt
            val ptScale = outW.toFloat() / 612f
            val padX = 52f * ptScale
            val padTop = 52f * ptScale
            val padBot = 40f * ptScale
            val availW = (outW - padX * 2f).coerceAtLeast(40f)
            var cursorY = padTop

            val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val tblBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = Color.rgb(198, 206, 218)
                strokeWidth = max(1f, 0.7f * ptScale)
            }
            val tblHeaderBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.rgb(235, 241, 250)
            }

            for (block in blocks) {
                if (cursorY >= outH - padBot) break
                when (block) {
                    is DocxBlock.Paragraph -> {
                        val defaultPt = when (block.headingLevel) {
                            1 -> 22f
                            2 -> 17f
                            3 -> 14f
                            else -> 11.5f
                        }
                        val defaultBold = block.headingLevel in 1..3
                        val defaultColor = when (block.headingLevel) {
                            1 -> Color.rgb(20, 42, 76)
                            2 -> Color.rgb(34, 62, 108)
                            else -> Color.rgb(32, 36, 44)
                        }

                        // Draw any embedded image runs inside paragraph
                        for (run in block.runs) {
                            if (run.imageRelId != null && cursorY < outH - padBot) {
                                val target = rels[run.imageRelId]
                                if (target != null) {
                                    val imgEntry = zf.getEntry(target)
                                    if (imgEntry != null) {
                                        val imgBmp = decodeThumbBitmap(zf.getInputStream(imgEntry), outW)
                                        if (imgBmp != null) {
                                            try {
                                                val ratio = imgBmp.width.toFloat() / imgBmp.height.coerceAtLeast(1).toFloat()
                                                var drawW = availW * 0.85f
                                                var drawH = drawW / ratio
                                                val maxImgH = (outH - padBot - cursorY).coerceAtMost(outH * 0.44f)
                                                if (drawH > maxImgH && maxImgH > 24f) {
                                                    drawH = maxImgH
                                                    drawW = drawH * ratio
                                                }
                                                val left = padX + (availW - drawW) / 2f
                                                canvas.drawBitmap(imgBmp, null, RectF(left, cursorY, left + drawW, cursorY + drawH), imgPaint)
                                                cursorY += drawH + 8f * ptScale
                                            } finally {
                                                imgBmp.recycle()
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Collect text tokens for this paragraph
                        data class Tok(val text: String, val w: Float, val paint: TextPaint, val sp: Boolean)
                        val tokens = ArrayList<Tok>()
                        for (run in block.runs) {
                            if (run.text.isEmpty()) continue
                            val style = when {
                                (run.bold || defaultBold) && run.italic -> Typeface.BOLD_ITALIC
                                (run.bold || defaultBold) -> Typeface.BOLD
                                run.italic -> Typeface.ITALIC
                                else -> Typeface.NORMAL
                            }
                            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                                textSize = ((run.sizePt ?: defaultPt).coerceIn(7f, 44f) * ptScale)
                                color = run.color ?: defaultColor
                                typeface = Typeface.create(Typeface.SANS_SERIF, style)
                            }
                            var idx = 0
                            val str = run.text
                            while (idx < str.length) {
                                val ch = str[idx]
                                if (ch == '\n') {
                                    tokens.add(Tok("\n", 0f, tp, true))
                                    idx++
                                } else if (ch.isWhitespace()) {
                                    val s = idx
                                    while (idx < str.length && str[idx].isWhitespace() && str[idx] != '\n') idx++
                                    val sub = str.substring(s, idx)
                                    tokens.add(Tok(sub, tp.measureText(sub), tp, true))
                                } else {
                                    val s = idx
                                    while (idx < str.length && !str[idx].isWhitespace()) idx++
                                    val word = str.substring(s, idx)
                                    tokens.add(Tok(word, tp.measureText(word), tp, false))
                                }
                            }
                        }

                        if (tokens.isEmpty()) {
                            if (block.runs.none { it.imageRelId != null }) {
                                cursorY += defaultPt * 0.75f * ptScale
                            }
                            continue
                        }

                        var line = ArrayList<Tok>()
                        var lineW = 0f

                        fun drawLine() {
                            if (cursorY >= outH - padBot) {
                                line = ArrayList(); lineW = 0f
                                return
                            }
                            while (line.isNotEmpty() && line.last().sp) {
                                lineW -= line.removeAt(line.lastIndex).w
                            }
                            var maxAsc = 0f
                            var maxDesc = 0f
                            for (t in line) {
                                val fm = t.paint.fontMetrics
                                maxAsc = max(maxAsc, -fm.ascent)
                                maxDesc = max(maxDesc, fm.descent)
                            }
                            val lh = (maxAsc + maxDesc).coerceAtLeast(defaultPt * ptScale) * 1.24f
                            val startX = when (block.align) {
                                "center" -> padX + ((availW - lineW) / 2f).coerceAtLeast(0f)
                                "right" -> (padX + availW - lineW).coerceAtLeast(padX)
                                else -> padX
                            }
                            var x = startX
                            val baseY = cursorY + maxAsc * 1.05f
                            for (t in line) {
                                if (!t.sp) canvas.drawText(t.text, x, baseY, t.paint)
                                x += t.w
                            }
                            cursorY += lh
                            line = ArrayList()
                            lineW = 0f
                        }

                        for (tk in tokens) {
                            if (tk.text == "\n") {
                                drawLine()
                                continue
                            }
                            if (line.isEmpty() && tk.sp) continue
                            if (line.isNotEmpty() && !tk.sp && lineW + tk.w > availW) {
                                drawLine()
                            }
                            line.add(tk)
                            lineW += tk.w
                        }
                        if (line.isNotEmpty()) drawLine()
                        cursorY += (if (block.headingLevel > 0) 7f else 4.5f) * ptScale
                    }

                    is DocxBlock.Table -> {
                        val maxCols = block.rows.maxOfOrNull { it.size }?.coerceIn(1, 8) ?: 1
                        val cellW = availW / maxCols.toFloat()
                        val cellPad = 4f * ptScale
                        val rowH = 18f * ptScale
                        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            textSize = 9.5f * ptScale
                            color = Color.rgb(36, 42, 52)
                            typeface = Typeface.SANS_SERIF
                        }
                        val hdrPaint = TextPaint(cellPaint).apply {
                            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        }
                        for (rIdx in block.rows.indices) {
                            if (cursorY + rowH > outH - padBot) break
                            val row = block.rows[rIdx]
                            for (cIdx in 0 until min(row.size, maxCols)) {
                                val cellRect = RectF(
                                    padX + cIdx * cellW,
                                    cursorY,
                                    padX + (cIdx + 1) * cellW,
                                    cursorY + rowH
                                )
                                if (rIdx == 0) canvas.drawRect(cellRect, tblHeaderBg)
                                canvas.drawRect(cellRect, tblBorder)
                                val txt = row[cIdx].trim()
                                if (txt.isNotEmpty()) {
                                    val p = if (rIdx == 0) hdrPaint else cellPaint
                                    val maxChars = p.breakText(txt, true, (cellW - cellPad * 2f).coerceAtLeast(8f), null)
                                    val clipped = if (maxChars < txt.length) txt.substring(0, maxChars) else txt
                                    canvas.drawText(clipped, cellRect.left + cellPad, cellRect.centerY() + p.textSize * 0.34f, p)
                                }
                            }
                            cursorY += rowH
                        }
                        cursorY += 8f * ptScale
                    }
                }
            }
            bmp
        } catch (_: Throwable) {
            null
        } finally {
            try { zf?.close() } catch (_: Exception) {}
        }
    }

    private fun parseWordRels(zf: ZipFile): Map<String, String> {
        val entry = zf.getEntry("word/_rels/document.xml.rels") ?: return emptyMap()
        val out = HashMap<String, String>()
        try {
            zf.getInputStream(entry).use { ins ->
                val xp = Xml.newPullParser()
                xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                xp.setInput(ins, "UTF-8")
                var ev = xp.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && xp.name == "Relationship") {
                        val id = xp.getAttributeValue(null, "Id")
                        val target = xp.getAttributeValue(null, "Target")
                        if (!id.isNullOrEmpty() && !target.isNullOrEmpty()) {
                            val resolved = if (target.startsWith("/")) target.trimStart('/')
                            else "word/${target.removePrefix("./")}"
                            out[id] = resolved
                        }
                    }
                    ev = xp.next()
                }
            }
        } catch (_: Throwable) {}
        return out
    }

    private fun parseDocumentBlocks(ins: InputStream): List<DocxBlock> {
        val blocks = ArrayList<DocxBlock>()
        try {
            ins.use { stream ->
                val xp = Xml.newPullParser()
                xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                xp.setInput(stream, "UTF-8")
                var ev = xp.eventType
                var inBody = false
                while (ev != XmlPullParser.END_DOCUMENT && blocks.size < 45) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (xp.name) {
                            "body" -> inBody = true
                            "p" -> if (inBody) blocks.add(parseParagraph(xp))
                            "tbl" -> if (inBody) blocks.add(parseTable(xp))
                        }
                    } else if (ev == XmlPullParser.END_TAG && xp.name == "body") {
                        break
                    }
                    ev = xp.next()
                }
            }
        } catch (_: Throwable) {}
        return blocks
    }

    private fun parseParagraph(xp: XmlPullParser): DocxBlock.Paragraph {
        val startDepth = xp.depth
        var align = "left"
        var headingLevel = 0
        val runs = ArrayList<DocxRun>()
        var ev = xp.next()
        while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (xp.name) {
                    "pStyle" -> {
                        val v = attrAny(xp, "val")?.lowercase().orEmpty()
                        headingLevel = when {
                            v.contains("title") || v.contains("heading1") || v == "1" -> 1
                            v.contains("heading2") || v.contains("subtitle") || v == "2" -> 2
                            v.contains("heading3") || v == "3" -> 3
                            else -> 0
                        }
                    }
                    "jc" -> attrAny(xp, "val")?.lowercase()?.let { align = it }
                    "r" -> parseRun(xp)?.let { runs.add(it) }
                }
            }
            ev = xp.next()
        }
        return DocxBlock.Paragraph(align, headingLevel, runs)
    }

    private fun parseRun(xp: XmlPullParser): DocxRun? {
        val startDepth = xp.depth
        var bold = false
        var italic = false
        var sizePt: Float? = null
        var color: Int? = null
        var imgRelId: String? = null
        val sb = StringBuilder()

        var ev = xp.next()
        while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (xp.name) {
                    "b" -> {
                        val v = attrAny(xp, "val")
                        bold = v == null || (v != "0" && !v.equals("false", true))
                    }
                    "i" -> {
                        val v = attrAny(xp, "val")
                        italic = v == null || (v != "0" && !v.equals("false", true))
                    }
                    "sz" -> attrAny(xp, "val")?.toFloatOrNull()?.let { sizePt = it / 2f }
                    "color" -> {
                        val hex = attrAny(xp, "val")?.trim()?.removePrefix("#")
                        if (!hex.isNullOrEmpty() && !hex.equals("auto", true) && hex.length == 6) {
                            try { color = Color.parseColor("#$hex") } catch (_: Throwable) {}
                        }
                    }
                    "t" -> xp.nextText()?.let { sb.append(it) }
                    "tab" -> sb.append("    ")
                    "br" -> sb.append("\n")
                    "blip" -> {
                        imgRelId = xp.getAttributeValue(REL_NS, "embed") ?: attrAny(xp, "embed")
                    }
                }
            }
            ev = xp.next()
        }
        if (sb.isEmpty() && imgRelId == null) return null
        return DocxRun(sb.toString(), bold, italic, sizePt, color, imgRelId)
    }

    private fun parseTable(xp: XmlPullParser): DocxBlock.Table {
        val startDepth = xp.depth
        val rows = ArrayList<List<String>>()
        var ev = xp.next()
        while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && xp.name == "tr" && rows.size < 14) {
                val rowDepth = xp.depth
                val cells = ArrayList<String>()
                var rev = xp.next()
                while (!(rev == XmlPullParser.END_TAG && xp.depth == rowDepth) && rev != XmlPullParser.END_DOCUMENT) {
                    if (rev == XmlPullParser.START_TAG && xp.name == "tc") {
                        val cellDepth = xp.depth
                        val cellText = StringBuilder()
                        var cev = xp.next()
                        while (!(cev == XmlPullParser.END_TAG && xp.depth == cellDepth) && cev != XmlPullParser.END_DOCUMENT) {
                            if (cev == XmlPullParser.START_TAG && xp.name == "t") {
                                xp.nextText()?.let {
                                    if (cellText.isNotEmpty() && !cellText.endsWith(" ")) cellText.append(" ")
                                    cellText.append(it)
                                }
                            }
                            cev = xp.next()
                        }
                        cells.add(cellText.toString().trim())
                    }
                    rev = xp.next()
                }
                if (cells.isNotEmpty()) rows.add(cells)
            }
            ev = xp.next()
        }
        return DocxBlock.Table(rows)
    }

    private fun decodeThumbBitmap(ins: InputStream, maxDim: Int): Bitmap? {
        return try {
            val bytes = ins.use { it.readBytes() }
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun attrAny(xp: XmlPullParser, localName: String): String? {
        for (i in 0 until xp.attributeCount) {
            if (xp.getAttributeName(i) == localName) return xp.getAttributeValue(i)
        }
        return null
    }
}
