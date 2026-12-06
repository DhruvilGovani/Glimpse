package com.glimpse.files.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PdfExportFormat(
    val label: String,
    val detail: String,
    val extension: String
) {
    Docx("DOCX", "Word document (.docx)", "docx"),
    Pptx("PPTX", "PowerPoint slides (.pptx)", "pptx"),
    PlainText("Plain text", "Raw text file (.txt)", "txt")
}

object PdfExporter {
    private val pdfBoxReady = AtomicBoolean(false)

    private fun ensurePdfBox(ctx: Context) {
        if (pdfBoxReady.compareAndSet(false, true)) {
            try {
                PDFBoxResourceLoader.init(ctx.applicationContext)
            } catch (_: Throwable) {}
        }
    }

    private fun xmlEscape(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    // Keep only valid XML 1.0 characters
                    val valid = code == 0x09 || code == 0x0A || code == 0x0D ||
                        (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
                    if (valid) sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun putZipText(zos: ZipOutputStream, entryPath: String, content: String) {
        zos.putNextEntry(ZipEntry(entryPath))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun putZipBytes(zos: ZipOutputStream, entryPath: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(entryPath))
        zos.write(bytes)
        zos.closeEntry()
    }

    suspend fun exportToPlainText(
        ctx: Context,
        sourceFile: File,
        destFile: File,
        onProgress: (current: Int, total: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var doc: PDDocument? = null
        try {
            ensurePdfBox(ctx)
            doc = PDDocument.load(sourceFile)
            val total = doc.numberOfPages
            if (total <= 0) {
                return@withContext Result.failure(IllegalStateException("PDF has no pages"))
            }
            val sb = StringBuilder()
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            var extractedPages = 0
            for (pageNum in 1..total) {
                onProgress(pageNum, total)
                stripper.startPage = pageNum
                stripper.endPage = pageNum
                val pageText = stripper.getText(doc).orEmpty().trim()
                if (pageText.isNotEmpty()) {
                    extractedPages++
                    if (total > 1) {
                        if (sb.isNotEmpty()) sb.appendLine().appendLine()
                        sb.append("=== Page ").append(pageNum).append(" ===").appendLine()
                    }
                    sb.append(pageText)
                }
            }
            if (extractedPages == 0) {
                return@withContext Result.failure(IllegalStateException("No selectable text found (scanned PDF)"))
            }
            destFile.writeText(sb.toString(), Charsets.UTF_8)
            Result.success(destFile)
        } catch (t: Throwable) {
            try { destFile.delete() } catch (_: Exception) {}
            Result.failure(t)
        } finally {
            try { doc?.close() } catch (_: Exception) {}
        }
    }

    suspend fun exportToDocx(
        ctx: Context,
        sourceFile: File,
        destFile: File,
        drawMarkupOnPage: (Canvas, Float, Float, Int) -> Unit,
        onProgress: (current: Int, total: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var doc: PDDocument? = null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            ensurePdfBox(ctx)
            doc = PDDocument.load(sourceFile)
            val total = doc.numberOfPages
            if (total <= 0) {
                return@withContext Result.failure(IllegalStateException("PDF has no pages"))
            }

            val stripper = PDFTextStripper().apply { sortByPosition = true }
            val bodyXml = StringBuilder(4096)
            val relsXml = StringBuilder(512)
            val embeddedImages = ArrayList<Pair<String, ByteArray>>()
            var imgCounter = 0

            for (i in 0 until total) {
                onProgress(i + 1, total)
                stripper.startPage = i + 1
                stripper.endPage = i + 1
                val rawText = try {
                    stripper.getText(doc).orEmpty().replace("\r\n", "\n").replace("\r", "\n").trim()
                } catch (_: Throwable) {
                    ""
                }

                if (rawText.isNotEmpty()) {
                    val lines = rawText.split("\n")
                    for (line in lines) {
                        val cleaned = line.trimEnd()
                        if (cleaned.isEmpty()) {
                            bodyXml.append("<w:p/>")
                        } else {
                            bodyXml.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                            bodyXml.append(xmlEscape(cleaned))
                            bodyXml.append("</w:t></w:r></w:p>")
                        }
                    }
                } else {
                    // Scanned or image-only page: embed crisp rendered JPEG so DOCX stays complete
                    if (renderer == null) {
                        pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
                        renderer = PdfRenderer(pfd)
                    }
                    if (i < renderer.pageCount) {
                        var pg: PdfRenderer.Page? = null
                        var bmp: Bitmap? = null
                        try {
                            pg = renderer.openPage(i)
                            val ptW = pg.width.coerceAtLeast(1)
                            val ptH = pg.height.coerceAtLeast(1)
                            val ratio = ptW.toFloat() / ptH.toFloat()
                            val pxW = 1240
                            val pxH = (pxW / ratio).roundToInt().coerceIn(240, 2400)
                            bmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
                            val c = Canvas(bmp)
                            c.drawColor(Color.WHITE)
                            pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            drawMarkupOnPage(c, pxW.toFloat(), pxH.toFloat(), i)

                            val baos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 84, baos)
                            imgCounter++
                            val relId = "rIdImg$imgCounter"
                            val mediaName = "page_$imgCounter.jpg"
                            embeddedImages.add("word/media/$mediaName" to baos.toByteArray())
                            relsXml.append(
                                "<Relationship Id=\"$relId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/$mediaName\"/>"
                            )

                            // Fit image inside standard Letter printable width (6.5 in = 5943600 EMU, max height 9.0 in = 8229600 EMU)
                            var cx = 5_943_600L
                            var cy = (cx.toDouble() / ratio.toDouble()).roundToInt().toLong()
                            val maxCy = 8_229_600L
                            if (cy > maxCy) {
                                cy = maxCy
                                cx = (cy.toDouble() * ratio.toDouble()).roundToInt().toLong()
                            }
                            bodyXml.append(
                                "<w:p><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">" +
                                    "<wp:extent cx=\"$cx\" cy=\"$cy\"/>" +
                                    "<wp:docPr id=\"$imgCounter\" name=\"Page ${i + 1}\"/>" +
                                    "<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>" +
                                    "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                                    "<pic:pic><pic:nvPicPr><pic:cNvPr id=\"$imgCounter\" name=\"$mediaName\"/><pic:cNvPicPr/></pic:nvPicPr>" +
                                    "<pic:blipFill><a:blip r:embed=\"$relId\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
                                    "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm>" +
                                    "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>" +
                                    "</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"
                            )
                        } finally {
                            try { pg?.close() } catch (_: Exception) {}
                            try { bmp?.recycle() } catch (_: Exception) {}
                        }
                    }
                }

                if (i < total - 1) {
                    bodyXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                }
            }

            val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                "</Types>"

            val rootRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                "</Relationships>"

            val docRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                relsXml.toString() +
                "</Relationships>"

            val documentXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
                "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
                "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                "<w:body>" +
                bodyXml.toString() +
                "<w:sectPr><w:pgSz w:w=\"12240\" w:h=\"15840\"/><w:pgMar w:top=\"1080\" w:right=\"1080\" w:bottom=\"1080\" w:left=\"1080\"/></w:sectPr>" +
                "</w:body></w:document>"

            ZipOutputStream(BufferedOutputStream(FileOutputStream(destFile))).use { zos ->
                putZipText(zos, "[Content_Types].xml", contentTypes)
                putZipText(zos, "_rels/.rels", rootRels)
                putZipText(zos, "word/_rels/document.xml.rels", docRels)
                putZipText(zos, "word/document.xml", documentXml)
                for ((path, bytes) in embeddedImages) {
                    putZipBytes(zos, path, bytes)
                }
            }
            Result.success(destFile)
        } catch (t: Throwable) {
            try { destFile.delete() } catch (_: Exception) {}
            Result.failure(t)
        } finally {
            try { doc?.close() } catch (_: Exception) {}
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }

    suspend fun exportToPptx(
        sourceFile: File,
        destFile: File,
        drawMarkupOnPage: (Canvas, Float, Float, Int) -> Unit,
        onProgress: (current: Int, total: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val total = renderer.pageCount
            if (total <= 0) {
                return@withContext Result.failure(IllegalStateException("PDF has no pages"))
            }

            // Determine deck slide size in EMUs from first page orientation/aspect
            var deckCx = 12_192_000L // 13.333 in widescreen
            var deckCy = 6_858_000L  // 7.5 in
            var firstPg: PdfRenderer.Page? = null
            try {
                firstPg = renderer.openPage(0)
                val pw = firstPg.width.coerceAtLeast(1)
                val ph = firstPg.height.coerceAtLeast(1)
                val ratio = pw.toFloat() / ph.toFloat()
                if (ratio >= 1f) {
                    deckCx = 12_192_000L
                    deckCy = (deckCx.toDouble() / ratio.toDouble()).roundToInt().toLong().coerceIn(4_572_000L, 12_192_000L)
                } else {
                    deckCy = 9_144_000L // 10 in tall portrait
                    deckCx = (deckCy.toDouble() * ratio.toDouble()).roundToInt().toLong().coerceIn(4_572_000L, 12_192_000L)
                }
            } finally {
                try { firstPg?.close() } catch (_: Exception) {}
            }

            val slideOverrides = StringBuilder()
            val slideIds = StringBuilder()
            val presRels = StringBuilder()

            ZipOutputStream(BufferedOutputStream(FileOutputStream(destFile))).use { zos ->
                for (i in 0 until total) {
                    val slideNum = i + 1
                    onProgress(slideNum, total)

                    var pg: PdfRenderer.Page? = null
                    var bmp: Bitmap? = null
                    try {
                        pg = renderer.openPage(i)
                        val ptW = pg.width.coerceAtLeast(1)
                        val ptH = pg.height.coerceAtLeast(1)
                        val pageRatio = ptW.toFloat() / ptH.toFloat()

                        val targetLongSide = 1600
                        val pxW: Int
                        val pxH: Int
                        if (pageRatio >= 1f) {
                            pxW = targetLongSide
                            pxH = (targetLongSide / pageRatio).roundToInt().coerceIn(240, targetLongSide)
                        } else {
                            pxH = targetLongSide
                            pxW = (targetLongSide * pageRatio).roundToInt().coerceIn(240, targetLongSide)
                        }

                        bmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
                        val c = Canvas(bmp)
                        c.drawColor(Color.WHITE)
                        pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        drawMarkupOnPage(c, pxW.toFloat(), pxH.toFloat(), i)

                        val baos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                        putZipBytes(zos, "ppt/media/slide$slideNum.jpg", baos.toByteArray())

                        // Fit image centered inside slide preserving page aspect ratio
                        val deckRatio = deckCx.toFloat() / deckCy.toFloat()
                        val imgCx: Long
                        val imgCy: Long
                        if (pageRatio > deckRatio) {
                            imgCx = deckCx
                            imgCy = (deckCx.toDouble() / pageRatio.toDouble()).roundToInt().toLong()
                        } else {
                            imgCy = deckCy
                            imgCx = (deckCy.toDouble() * pageRatio.toDouble()).roundToInt().toLong()
                        }
                        val offX = ((deckCx - imgCx) / 2L).coerceAtLeast(0L)
                        val offY = ((deckCy - imgCy) / 2L).coerceAtLeast(0L)

                        val slideXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                            "<p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                            "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">" +
                            "<p:cSld>" +
                            "<p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"FFFFFF\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>" +
                            "<p:spTree>" +
                            "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
                            "<p:grpSpPr/>" +
                            "<p:pic>" +
                            "<p:nvPicPr><p:cNvPr id=\"2\" name=\"Page $slideNum\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>" +
                            "<p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>" +
                            "<p:spPr><a:xfrm><a:off x=\"$offX\" y=\"$offY\"/><a:ext cx=\"$imgCx\" cy=\"$imgCy\"/></a:xfrm>" +
                            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>" +
                            "</p:pic>" +
                            "</p:spTree>" +
                            "</p:cSld></p:sld>"

                        val slideRelsXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/slide$slideNum.jpg\"/>" +
                            "</Relationships>"

                        putZipText(zos, "ppt/slides/slide$slideNum.xml", slideXml)
                        putZipText(zos, "ppt/slides/_rels/slide$slideNum.xml.rels", slideRelsXml)

                        slideOverrides.append(
                            "<Override PartName=\"/ppt/slides/slide$slideNum.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
                        )
                        val relId = "rId${slideNum + 1}"
                        slideIds.append("<p:sldId id=\"${255 + slideNum}\" r:id=\"$relId\"/>")
                        presRels.append(
                            "<Relationship Id=\"$relId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide$slideNum.xml\"/>"
                        )
                    } finally {
                        try { pg?.close() } catch (_: Exception) {}
                        try { bmp?.recycle() } catch (_: Exception) {}
                    }
                }

                val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
                    "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>" +
                    "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>" +
                    "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>" +
                    "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" +
                    slideOverrides.toString() +
                    "</Types>"

                val rootRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>" +
                    "</Relationships>"

                val presentationXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                    "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                    "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">" +
                    "<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>" +
                    "<p:sldIdLst>" + slideIds.toString() + "</p:sldIdLst>" +
                    "<p:sldSz cx=\"$deckCx\" cy=\"$deckCy\"/>" +
                    "<p:notesSz cx=\"6858000\" cy=\"9144000\"/>" +
                    "</p:presentation>"

                val presentationRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>" +
                    presRels.toString() +
                    "</Relationships>"

                val slideMasterXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<p:sldMaster xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                    "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                    "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\">" +
                    "<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>" +
                    "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
                    "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst>" +
                    "</p:sldMaster>"

                val slideMasterRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                    "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"../theme/theme1.xml\"/>" +
                    "</Relationships>"

                val slideLayoutXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<p:sldLayout xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                    "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                    "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" type=\"blank\" preserve=\"1\">" +
                    "<p:cSld name=\"Blank\"><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>" +
                    "</p:sldLayout>"

                val slideLayoutRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/>" +
                    "</Relationships>"

                val themeXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                    "<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"Glimpse\">" +
                    "<a:themeElements>" +
                    "<a:clrScheme name=\"Glimpse\">" +
                    "<a:dk1><a:srgbClr val=\"000000\"/></a:dk1><a:lt1><a:srgbClr val=\"FFFFFF\"/></a:lt1>" +
                    "<a:dk2><a:srgbClr val=\"1F2937\"/></a:dk2><a:lt2><a:srgbClr val=\"F3F4F6\"/></a:lt2>" +
                    "<a:accent1><a:srgbClr val=\"38BDF8\"/></a:accent1><a:accent2><a:srgbClr val=\"818CF8\"/></a:accent2>" +
                    "<a:accent3><a:srgbClr val=\"29D3A3\"/></a:accent3><a:accent4><a:srgbClr val=\"F59E0B\"/></a:accent4>" +
                    "<a:accent5><a:srgbClr val=\"F43F5E\"/></a:accent5><a:accent6><a:srgbClr val=\"A855F7\"/></a:accent6>" +
                    "<a:hlink><a:srgbClr val=\"2563EB\"/></a:hlink><a:folHlink><a:srgbClr val=\"7C3AED\"/></a:folHlink>" +
                    "</a:clrScheme>" +
                    "<a:fontScheme name=\"Glimpse\">" +
                    "<a:majorFont><a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:majorFont>" +
                    "<a:minorFont><a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:minorFont>" +
                    "</a:fontScheme>" +
                    "<a:fmtScheme name=\"Glimpse\">" +
                    "<a:fillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:fillStyleLst>" +
                    "<a:lnStyleLst><a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln><a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln><a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln></a:lnStyleLst>" +
                    "<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>" +
                    "<a:bgFillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:bgFillStyleLst>" +
                    "</a:fmtScheme>" +
                    "</a:themeElements></a:theme>"

                putZipText(zos, "[Content_Types].xml", contentTypes)
                putZipText(zos, "_rels/.rels", rootRels)
                putZipText(zos, "ppt/presentation.xml", presentationXml)
                putZipText(zos, "ppt/_rels/presentation.xml.rels", presentationRels)
                putZipText(zos, "ppt/slideMasters/slideMaster1.xml", slideMasterXml)
                putZipText(zos, "ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRels)
                putZipText(zos, "ppt/slideLayouts/slideLayout1.xml", slideLayoutXml)
                putZipText(zos, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRels)
                putZipText(zos, "ppt/theme/theme1.xml", themeXml)
            }
            Result.success(destFile)
        } catch (t: Throwable) {
            try { destFile.delete() } catch (_: Exception) {}
            Result.failure(t)
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
        }
    }
}
