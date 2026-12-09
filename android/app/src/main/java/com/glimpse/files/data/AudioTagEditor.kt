package com.glimpse.files.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class ContainerTagExtras(
    val albumArtist: String = "",
    val genre: String = "",
    val trackNumber: String = "",
    val discNumber: String = "",
    val composer: String = "",
    val comment: String = ""
)

/**
 * Pure Kotlin binary audio metadata & cover-art reader/writer supporting:
 * - MP3 / ID3v2 (reads ID3v2.2/2.3/2.4, writes clean ID3v2.3 UTF-16LE preserving unknown frames)
 * - FLAC (VORBIS_COMMENT + PICTURE blocks preserving STREAMINFO/SEEKTABLE/CUESHEET/ReplayGain)
 * - MP4 / M4A / ALAC (moov/udta/meta/ilst atoms with automatic stco/co64 offset adjustment)
 * - OGG / OPUS (OggS page VorbisComment + METADATA_BLOCK_PICTURE with CRC32 & page resequencing)
 */
internal object AudioTagEditor {

    private enum class AudioContainer { ID3_MP3, FLAC, MP4, OGG, UNSUPPORTED }

    private fun detectContainer(file: File): AudioContainer {
        if (!file.isFile || file.length() < 4L) return AudioContainer.UNSUPPORTED
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val head = ByteArray(12)
                val n = raf.read(head)
                if (n < 4) return AudioContainer.UNSUPPORTED
                val s4 = String(head, 0, 4, Charsets.US_ASCII)
                when {
                    s4.startsWith("ID3") -> AudioContainer.ID3_MP3
                    s4 == "fLaC" -> AudioContainer.FLAC
                    s4 == "OggS" -> AudioContainer.OGG
                    n >= 8 && String(head, 4, 4, Charsets.US_ASCII) == "ftyp" -> AudioContainer.MP4
                    file.extension.lowercase() == "mp3" -> AudioContainer.ID3_MP3
                    else -> AudioContainer.UNSUPPORTED
                }
            }
        } catch (_: Exception) {
            AudioContainer.UNSUPPORTED
        }
    }

    fun readCoverBytes(file: File): ByteArray? {
        if (!file.isFile) return null
        val container = detectContainer(file)
        val mmrPic = try {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(file.absolutePath)
                mmr.embeddedPicture
            } finally {
                try { mmr.release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
            null
        }
        if (mmrPic != null && mmrPic.isNotEmpty()) return mmrPic

        return try {
            when (container) {
                AudioContainer.FLAC -> readFlacPicture(file)
                AudioContainer.OGG -> readOggPicture(file)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun readContainerExtras(file: File): ContainerTagExtras {
        if (!file.isFile) return ContainerTagExtras()
        return try {
            when (detectContainer(file)) {
                AudioContainer.ID3_MP3 -> readId3Extras(file)
                AudioContainer.FLAC -> readFlacExtras(file)
                AudioContainer.OGG -> readOggExtras(file)
                AudioContainer.MP4 -> readMp4Extras(file)
                AudioContainer.UNSUPPORTED -> ContainerTagExtras()
            }
        } catch (_: Exception) {
            ContainerTagExtras()
        }
    }

    fun readEditableMetadata(
        file: File,
        embeddedLyrics: String?
    ): EditableAudioMetadata {
        val mmr = MediaMetadataRetriever()
        var title = ""
        var artist = ""
        var album = ""
        var albumArtist = ""
        var year = ""
        var genre = ""
        var trackNumber = ""
        var discNumber = ""
        var composer = ""
        var coverBytes: ByteArray? = null

        try {
            mmr.setDataSource(file.absolutePath)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
            albumArtist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim().orEmpty()
            year = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))?.trim().orEmpty()
            genre = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.trim().orEmpty()
            trackNumber = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.trim().orEmpty()
            discNumber = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)?.trim().orEmpty()
            composer = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.trim().orEmpty()
            coverBytes = mmr.embeddedPicture
        } catch (_: Exception) {
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }

        val extras = readContainerExtras(file)
        if (coverBytes == null) {
            coverBytes = readCoverBytes(file)
        }
        val mime = detectImageMime(coverBytes)
        return EditableAudioMetadata(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist.ifEmpty { extras.albumArtist },
            year = year,
            genre = genre.ifEmpty { extras.genre },
            trackNumber = trackNumber.ifEmpty { extras.trackNumber },
            discNumber = discNumber.ifEmpty { extras.discNumber },
            composer = composer.ifEmpty { extras.composer },
            comment = extras.comment,
            lyrics = embeddedLyrics.orEmpty(),
            coverBytes = coverBytes,
            coverMime = mime
        )
    }

    fun writeEditableMetadata(file: File, meta: EditableAudioMetadata): Result<Unit> {
        if (!file.isFile) return Result.failure(IllegalStateException("Audio file not found"))
        if (!file.canWrite()) return Result.failure(IllegalStateException("File is read-only"))

        val preparedCover = prepareCoverBytes(meta.coverBytes, meta.coverMime)
        val cleanMeta = meta.copy(
            title = meta.title.trim(),
            artist = meta.artist.trim(),
            album = meta.album.trim(),
            albumArtist = meta.albumArtist.trim(),
            year = meta.year.trim(),
            genre = meta.genre.trim(),
            trackNumber = meta.trackNumber.trim(),
            discNumber = meta.discNumber.trim(),
            composer = meta.composer.trim(),
            comment = meta.comment.trim(),
            lyrics = meta.lyrics.trimEnd(),
            coverBytes = preparedCover.first,
            coverMime = preparedCover.second
        )

        val container = detectContainer(file)
        if (container == AudioContainer.UNSUPPORTED) {
            return Result.failure(UnsupportedOperationException("Metadata editing not supported for .${file.extension} files"))
        }

        val parent = file.parentFile ?: return Result.failure(IllegalStateException("Invalid parent folder"))
        val tempFile = File(parent, ".${file.name}.tagtmp.${System.currentTimeMillis()}")
        val backupFile = File(parent, ".${file.name}.tagbak.${System.currentTimeMillis()}")

        return try {
            when (container) {
                AudioContainer.ID3_MP3 -> writeMp3Id3v23(file, tempFile, cleanMeta)
                AudioContainer.FLAC -> writeFlac(file, tempFile, cleanMeta)
                AudioContainer.MP4 -> writeMp4(file, tempFile, cleanMeta)
                AudioContainer.OGG -> writeOgg(file, tempFile, cleanMeta)
                AudioContainer.UNSUPPORTED -> throw UnsupportedOperationException("Unsupported format")
            }

            if (!tempFile.isFile || tempFile.length() == 0L) {
                throw IllegalStateException("Failed to write updated audio file")
            }

            // Safe swap with backup rollback
            if (!file.renameTo(backupFile)) {
                throw IllegalStateException("Could not prepare target file for tag update")
            }
            if (!tempFile.renameTo(file)) {
                backupFile.renameTo(file)
                throw IllegalStateException("Could not commit updated audio file")
            }
            try { backupFile.delete() } catch (_: Exception) {}
            Result.success(Unit)
        } catch (e: Throwable) {
            try { if (tempFile.exists()) tempFile.delete() } catch (_: Exception) {}
            if (!file.exists() && backupFile.exists()) {
                try { backupFile.renameTo(file) } catch (_: Exception) {}
            }
            Result.failure(e)
        }
    }

    private fun prepareCoverBytes(bytes: ByteArray?, hintMime: String): Pair<ByteArray?, String> {
        if (bytes == null || bytes.isEmpty()) return null to "image/jpeg"
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return bytes to hintMime
        }
        val detectedMime = bounds.outMimeType ?: detectImageMime(bytes)
        if (bounds.outWidth <= 1080 && bounds.outHeight <= 1080 && bytes.size <= 650_000) {
            return bytes to detectedMime
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1080 || bounds.outHeight / (sample * 2) >= 1080) {
            sample *= 2
        }
        val bmp = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return bytes to detectedMime
        return try {
            val scale = minOf(1080f / bmp.width, 1080f / bmp.height, 1f)
            val scaled = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else bmp
            val out = ByteArrayOutputStream()
            val usePng = scaled.hasAlpha() && detectedMime == "image/png"
            scaled.compress(
                if (usePng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                if (usePng) 100 else 90,
                out
            )
            if (scaled !== bmp) scaled.recycle()
            out.toByteArray() to (if (usePng) "image/png" else "image/jpeg")
        } finally {
            bmp.recycle()
        }
    }

    private fun detectImageMime(bytes: ByteArray?): String {
        if (bytes == null || bytes.size < 4) return "image/jpeg"
        return if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
            "image/png"
        } else {
            "image/jpeg"
        }
    }

    private fun decodeText(enc: Int, bytes: ByteArray, off: Int, len: Int): String {
        if (len <= 0 || off >= bytes.size) return ""
        val safeLen = len.coerceAtMost(bytes.size - off)
        return when (enc) {
            0 -> String(bytes, off, safeLen, Charsets.ISO_8859_1)
            1 -> String(bytes, off, safeLen, Charsets.UTF_16)
            2 -> String(bytes, off, safeLen, Charsets.UTF_16BE)
            else -> String(bytes, off, safeLen, Charsets.UTF_8)
        }.trim('\u0000', ' ', '\r', '\n')
    }

    private fun copyStreamRange(raf: RandomAccessFile, start: Long, length: Long, out: FileOutputStream) {
        raf.seek(start)
        val buf = ByteArray(65536)
        var remaining = length
        while (remaining > 0L) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = raf.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
    }

    // =========================================================================
    // 1. MP3 / ID3v2.3
    // =========================================================================

    private fun decodeSyncsafe(b0: Byte, b1: Byte, b2: Byte, b3: Byte): Int {
        return ((b0.toInt() and 0x7F) shl 21) or
            ((b1.toInt() and 0x7F) shl 14) or
            ((b2.toInt() and 0x7F) shl 7) or
            (b3.toInt() and 0x7F)
    }

    private fun encodeSyncsafe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte()
    )

    private fun encodeBeInt(v: Int): ByteArray = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte()
    )

    private fun decodeBeInt(b0: Byte, b1: Byte, b2: Byte, b3: Byte): Int {
        return ((b0.toInt() and 0xFF) shl 24) or
            ((b1.toInt() and 0xFF) shl 16) or
            ((b2.toInt() and 0xFF) shl 8) or
            (b3.toInt() and 0xFF)
    }

    private fun readId3Extras(file: File): ContainerTagExtras {
        var albumArtist = ""
        var genre = ""
        var track = ""
        var disc = ""
        var composer = ""
        var comment = ""

        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 10L) return ContainerTagExtras()
            val hdr = ByteArray(10)
            raf.readFully(hdr)
            if (!String(hdr, 0, 3, Charsets.US_ASCII).equals("ID3")) return ContainerTagExtras()
            val verMajor = hdr[3].toInt() and 0xFF
            if (verMajor < 3) return ContainerTagExtras()
            val flags = hdr[5].toInt() and 0xFF
            val tagSize = decodeSyncsafe(hdr[6], hdr[7], hdr[8], hdr[9])
            val maxEnd = minOf(raf.length(), 10L + tagSize.toLong())
            if ((flags and 0x40) != 0) {
                val ext = ByteArray(4)
                raf.readFully(ext)
                val extSize = if (verMajor == 4) decodeSyncsafe(ext[0], ext[1], ext[2], ext[3]) else decodeBeInt(ext[0], ext[1], ext[2], ext[3])
                raf.seek((raf.filePointer + extSize - 4L).coerceAtMost(maxEnd))
            }

            while (raf.filePointer + 10L <= maxEnd) {
                val fHdr = ByteArray(10)
                raf.readFully(fHdr)
                if (fHdr[0] == 0.toByte()) break
                val id = String(fHdr, 0, 4, Charsets.US_ASCII)
                val fSize = if (verMajor == 4) decodeSyncsafe(fHdr[4], fHdr[5], fHdr[6], fHdr[7]) else decodeBeInt(fHdr[4], fHdr[5], fHdr[6], fHdr[7])
                if (fSize <= 0 || raf.filePointer + fSize > maxEnd) break
                if (id in setOf("TPE2", "TCON", "TRCK", "TPOS", "TCOM", "COMM") && fSize <= 524_288) {
                    val payload = ByteArray(fSize)
                    raf.readFully(payload)
                    val enc = payload[0].toInt() and 0xFF
                    when (id) {
                        "TPE2" -> albumArtist = decodeText(enc, payload, 1, payload.size - 1)
                        "TCON" -> genre = decodeText(enc, payload, 1, payload.size - 1)
                        "TRCK" -> track = decodeText(enc, payload, 1, payload.size - 1)
                        "TPOS" -> disc = decodeText(enc, payload, 1, payload.size - 1)
                        "TCOM" -> composer = decodeText(enc, payload, 1, payload.size - 1)
                        "COMM" -> if (payload.size > 4) {
                            var pos = 4
                            if (enc == 1 || enc == 2) {
                                while (pos + 1 < payload.size && !(payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte())) pos += 2
                                pos = (pos + 2).coerceAtMost(payload.size)
                            } else {
                                while (pos < payload.size && payload[pos] != 0.toByte()) pos++
                                pos = (pos + 1).coerceAtMost(payload.size)
                            }
                            comment = decodeText(enc, payload, pos, payload.size - pos)
                        }
                    }
                } else {
                    raf.seek(raf.filePointer + fSize)
                }
            }
        }
        return ContainerTagExtras(albumArtist, genre, track, disc, composer, comment)
    }

    private fun buildId3TextFrame(id: String, value: String): ByteArray {
        val utf16 = value.toByteArray(Charsets.UTF_16LE)
        val payload = ByteArray(1 + 2 + utf16.size)
        payload[0] = 0x01 // UTF-16 with BOM
        payload[1] = 0xFF.toByte()
        payload[2] = 0xFE.toByte()
        System.arraycopy(utf16, 0, payload, 3, utf16.size)
        return buildId3Frame(id, payload)
    }

    private fun buildId3LangTextFrame(id: String, value: String): ByteArray {
        val utf16 = value.toByteArray(Charsets.UTF_16LE)
        // <enc=1><"eng"><BOM+empty desc=FF FE 00 00 or 00 00><BOM+text>
        val payload = ByteArray(1 + 3 + 2 + 2 + utf16.size)
        payload[0] = 0x01
        payload[1] = 'e'.code.toByte()
        payload[2] = 'n'.code.toByte()
        payload[3] = 'g'.code.toByte()
        payload[4] = 0x00
        payload[5] = 0x00
        payload[6] = 0xFF.toByte()
        payload[7] = 0xFE.toByte()
        System.arraycopy(utf16, 0, payload, 8, utf16.size)
        return buildId3Frame(id, payload)
    }

    private fun buildId3ApicFrame(coverBytes: ByteArray, mime: String): ByteArray {
        val mimeBytes = mime.toByteArray(Charsets.ISO_8859_1)
        val payload = ByteArray(1 + mimeBytes.size + 1 + 1 + 1 + coverBytes.size)
        var p = 0
        payload[p++] = 0x00 // ISO-8859-1 MIME/desc
        System.arraycopy(mimeBytes, 0, payload, p, mimeBytes.size); p += mimeBytes.size
        payload[p++] = 0x00 // MIME terminator
        payload[p++] = 0x03 // Picture type 3: Cover (front)
        payload[p++] = 0x00 // empty description terminator
        System.arraycopy(coverBytes, 0, payload, p, coverBytes.size)
        return buildId3Frame("APIC", payload)
    }

    private fun buildId3Frame(id: String, payload: ByteArray): ByteArray {
        val idBytes = id.toByteArray(Charsets.US_ASCII)
        val sizeBytes = encodeBeInt(payload.size)
        val out = ByteArray(10 + payload.size)
        System.arraycopy(idBytes, 0, out, 0, 4)
        System.arraycopy(sizeBytes, 0, out, 4, 4)
        out[8] = 0
        out[9] = 0
        System.arraycopy(payload, 0, out, 10, payload.size)
        return out
    }

    private fun writeMp3Id3v23(srcFile: File, outFile: File, meta: EditableAudioMetadata) {
        val managedIds = setOf("TIT2", "TPE1", "TALB", "TPE2", "TYER", "TDRC", "TDAT", "TCON", "TRCK", "TPOS", "TCOM", "COMM", "USLT", "SYLT", "APIC")
        val preservedFrames = ArrayList<ByteArray>()
        var audioOffset = 0L

        RandomAccessFile(srcFile, "r").use { raf ->
            if (raf.length() >= 10L) {
                val hdr = ByteArray(10)
                raf.readFully(hdr)
                if (String(hdr, 0, 3, Charsets.US_ASCII) == "ID3") {
                    val verMajor = hdr[3].toInt() and 0xFF
                    val flags = hdr[5].toInt() and 0xFF
                    val tagSize = decodeSyncsafe(hdr[6], hdr[7], hdr[8], hdr[9])
                    audioOffset = minOf(raf.length(), 10L + tagSize.toLong() + if (verMajor == 4 && (flags and 0x10) != 0) 10L else 0L)
                    if (verMajor in 3..4 && (flags and 0x80) == 0) {
                        val maxEnd = minOf(raf.length(), 10L + tagSize.toLong())
                        if ((flags and 0x40) != 0) {
                            val ext = ByteArray(4)
                            raf.readFully(ext)
                            val extSize = if (verMajor == 4) decodeSyncsafe(ext[0], ext[1], ext[2], ext[3]) else decodeBeInt(ext[0], ext[1], ext[2], ext[3])
                            raf.seek((raf.filePointer + extSize - 4L).coerceAtMost(maxEnd))
                        }
                        while (raf.filePointer + 10L <= maxEnd) {
                            val fHdr = ByteArray(10)
                            raf.readFully(fHdr)
                            if (fHdr[0] == 0.toByte()) break
                            val frameId = String(fHdr, 0, 4, Charsets.US_ASCII)
                            val fSize = if (verMajor == 4) decodeSyncsafe(fHdr[4], fHdr[5], fHdr[6], fHdr[7]) else decodeBeInt(fHdr[4], fHdr[5], fHdr[6], fHdr[7])
                            if (fSize <= 0 || raf.filePointer + fSize > maxEnd) break
                            if (frameId in managedIds || fSize > 524_288) {
                                raf.seek(raf.filePointer + fSize)
                            } else {
                                val payload = ByteArray(fSize)
                                raf.readFully(payload)
                                val frameFlags = ((fHdr[8].toInt() and 0xFF) shl 8) or (fHdr[9].toInt() and 0xFF)
                                if (verMajor == 3 && frameFlags == 0) {
                                    preservedFrames.add(buildId3Frame(frameId, payload))
                                } else if (verMajor == 4 && frameId.startsWith("T") && frameFlags == 0 && payload.isNotEmpty() && (payload[0].toInt() and 0xFF) == 3) {
                                    // Convert v2.4 UTF-8 text frame to v2.3 UTF-16LE cleanly (handles TXXX etc.)
                                    val txt = String(payload, 1, payload.size - 1, Charsets.UTF_8)
                                    val u16 = txt.toByteArray(Charsets.UTF_16LE)
                                    val np = ByteArray(1 + 2 + u16.size)
                                    np[0] = 0x01; np[1] = 0xFF.toByte(); np[2] = 0xFE.toByte()
                                    System.arraycopy(u16, 0, np, 3, u16.size)
                                    preservedFrames.add(buildId3Frame(frameId, np))
                                }
                            }
                        }
                    }
                }
            }

            val framesOut = ByteArrayOutputStream()
            if (meta.title.isNotEmpty()) framesOut.write(buildId3TextFrame("TIT2", meta.title))
            if (meta.artist.isNotEmpty()) framesOut.write(buildId3TextFrame("TPE1", meta.artist))
            if (meta.album.isNotEmpty()) framesOut.write(buildId3TextFrame("TALB", meta.album))
            if (meta.albumArtist.isNotEmpty()) framesOut.write(buildId3TextFrame("TPE2", meta.albumArtist))
            if (meta.year.isNotEmpty()) framesOut.write(buildId3TextFrame("TYER", meta.year.take(4)))
            if (meta.genre.isNotEmpty()) framesOut.write(buildId3TextFrame("TCON", meta.genre))
            if (meta.trackNumber.isNotEmpty()) framesOut.write(buildId3TextFrame("TRCK", meta.trackNumber))
            if (meta.discNumber.isNotEmpty()) framesOut.write(buildId3TextFrame("TPOS", meta.discNumber))
            if (meta.composer.isNotEmpty()) framesOut.write(buildId3TextFrame("TCOM", meta.composer))
            if (meta.comment.isNotEmpty()) framesOut.write(buildId3LangTextFrame("COMM", meta.comment))
            if (meta.lyrics.isNotBlank()) framesOut.write(buildId3LangTextFrame("USLT", meta.lyrics))
            meta.coverBytes?.takeIf { it.isNotEmpty() }?.let { cov ->
                framesOut.write(buildId3ApicFrame(cov, meta.coverMime))
            }
            for (pf in preservedFrames) {
                framesOut.write(pf)
            }
            val padding = ByteArray(512)
            framesOut.write(padding)
            val body = framesOut.toByteArray()

            FileOutputStream(outFile).use { fos ->
                fos.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0))
                fos.write(encodeSyncsafe(body.size))
                fos.write(body)
                copyStreamRange(raf, audioOffset, (raf.length() - audioOffset).coerceAtLeast(0L), fos)
            }
        }
    }

    // =========================================================================
    // 2. FLAC
    // =========================================================================

    private fun readFlacPicture(file: File): ByteArray? {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 8L) return null
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (String(magic, Charsets.US_ASCII) != "fLaC") return null
            val hdr = ByteArray(4)
            while (raf.filePointer + 4L <= raf.length()) {
                raf.readFully(hdr)
                val isLast = (hdr[0].toInt() and 0x80) != 0
                val type = hdr[0].toInt() and 0x7F
                val len = ((hdr[1].toInt() and 0xFF) shl 16) or ((hdr[2].toInt() and 0xFF) shl 8) or (hdr[3].toInt() and 0xFF)
                if (len < 0 || raf.filePointer + len > raf.length()) break
                if (type == 6 && len <= 16_777_216) {
                    val block = ByteArray(len)
                    raf.readFully(block)
                    return extractFlacPictureImageBytes(block)
                } else {
                    raf.seek(raf.filePointer + len)
                }
                if (isLast) break
            }
        }
        return null
    }

    private fun extractFlacPictureImageBytes(block: ByteArray): ByteArray? {
        if (block.size < 32) return null
        var p = 4 // picture type
        val mimeLen = decodeBeInt(block[p], block[p + 1], block[p + 2], block[p + 3]); p += 4
        if (mimeLen < 0 || p + mimeLen + 4 > block.size) return null
        p += mimeLen
        val descLen = decodeBeInt(block[p], block[p + 1], block[p + 2], block[p + 3]); p += 4
        if (descLen < 0 || p + descLen + 20 > block.size) return null
        p += descLen + 16 // width, height, depth, colors
        val dataLen = decodeBeInt(block[p], block[p + 1], block[p + 2], block[p + 3]); p += 4
        if (dataLen <= 0 || p + dataLen > block.size) return null
        return block.copyOfRange(p, p + dataLen)
    }

    private fun readFlacExtras(file: File): ContainerTagExtras {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 8L) return ContainerTagExtras()
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (String(magic, Charsets.US_ASCII) != "fLaC") return ContainerTagExtras()
            val hdr = ByteArray(4)
            while (raf.filePointer + 4L <= raf.length()) {
                raf.readFully(hdr)
                val isLast = (hdr[0].toInt() and 0x80) != 0
                val type = hdr[0].toInt() and 0x7F
                val len = ((hdr[1].toInt() and 0xFF) shl 16) or ((hdr[2].toInt() and 0xFF) shl 8) or (hdr[3].toInt() and 0xFF)
                if (len < 0 || raf.filePointer + len > raf.length()) break
                if (type == 4 && len <= 1_048_576) {
                    val block = ByteArray(len)
                    raf.readFully(block)
                    return parseVorbisCommentExtras(block)
                } else {
                    raf.seek(raf.filePointer + len)
                }
                if (isLast) break
            }
        }
        return ContainerTagExtras()
    }

    private fun parseVorbisCommentEntries(block: ByteArray): Pair<String, MutableList<Pair<String, String>>>? {
        if (block.size < 8) return null
        val bb = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)
        val vendorLen = bb.int
        if (vendorLen < 0 || 4 + vendorLen + 4 > block.size) return null
        val vendorBytes = ByteArray(vendorLen)
        bb.get(vendorBytes)
        val vendor = String(vendorBytes, Charsets.UTF_8)
        val count = bb.int.coerceIn(0, 1024)
        val entries = ArrayList<Pair<String, String>>(count)
        for (i in 0 until count) {
            if (bb.remaining() < 4) break
            val len = bb.int
            if (len <= 0 || len > bb.remaining()) break
            val bytes = ByteArray(len)
            bb.get(bytes)
            val s = String(bytes, Charsets.UTF_8)
            val eq = s.indexOf('=')
            if (eq > 0) {
                entries.add(s.substring(0, eq) to s.substring(eq + 1))
            }
        }
        return vendor to entries
    }

    private fun parseVorbisCommentExtras(block: ByteArray): ContainerTagExtras {
        val parsed = parseVorbisCommentEntries(block) ?: return ContainerTagExtras()
        var albumArtist = ""
        var genre = ""
        var track = ""
        var disc = ""
        var composer = ""
        var comment = ""
        for ((k, v) in parsed.second) {
            val valTrim = v.trim()
            if (valTrim.isEmpty()) continue
            when (k.uppercase()) {
                "ALBUMARTIST", "ALBUM ARTIST" -> if (albumArtist.isEmpty()) albumArtist = valTrim
                "GENRE" -> if (genre.isEmpty()) genre = valTrim
                "TRACKNUMBER", "TRACK" -> if (track.isEmpty()) track = valTrim
                "DISCNUMBER", "DISC" -> if (disc.isEmpty()) disc = valTrim
                "COMPOSER" -> if (composer.isEmpty()) composer = valTrim
                "COMMENT", "DESCRIPTION" -> if (comment.isEmpty()) comment = valTrim
            }
        }
        return ContainerTagExtras(albumArtist, genre, track, disc, composer, comment)
    }

    private fun buildVorbisCommentPayload(
        vendor: String,
        preservedEntries: List<Pair<String, String>>,
        meta: EditableAudioMetadata,
        embedPictureComment: Boolean = false
    ): ByteArray {
        val managedKeys = setOf(
            "TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "ALBUM ARTIST",
            "DATE", "YEAR", "GENRE", "TRACKNUMBER", "TRACK", "DISCNUMBER", "DISC",
            "COMPOSER", "COMMENT", "DESCRIPTION", "LYRICS", "UNSYNCEDLYRICS", "LYRICS_SYNC"
        )
        val comments = ArrayList<ByteArray>()
        fun addTag(k: String, v: String) {
            if (v.isNotEmpty()) comments.add("$k=$v".toByteArray(Charsets.UTF_8))
        }
        addTag("TITLE", meta.title)
        addTag("ARTIST", meta.artist)
        addTag("ALBUM", meta.album)
        addTag("ALBUMARTIST", meta.albumArtist)
        addTag("DATE", meta.year)
        addTag("GENRE", meta.genre)
        addTag("TRACKNUMBER", meta.trackNumber)
        addTag("DISCNUMBER", meta.discNumber)
        addTag("COMPOSER", meta.composer)
        addTag("COMMENT", meta.comment)
        if (meta.lyrics.isNotBlank()) addTag("LYRICS", meta.lyrics)
        for ((k, v) in preservedEntries) {
            val ku = k.uppercase()
            if (ku !in managedKeys && !(embedPictureComment && ku == "METADATA_BLOCK_PICTURE")) {
                comments.add("$k=$v".toByteArray(Charsets.UTF_8))
            }
        }
        if (embedPictureComment) {
            meta.coverBytes?.takeIf { it.isNotEmpty() }?.let { cov ->
                val picBlock = buildFlacPictureBlock(cov, meta.coverMime)
                val b64 = Base64.encodeToString(picBlock, Base64.NO_WRAP)
                comments.add("METADATA_BLOCK_PICTURE=$b64".toByteArray(Charsets.UTF_8))
            }
        }

        val vendorBytes = (vendor.ifEmpty { "Glimpse" }).toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        fun writeLeInt(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        writeLeInt(vendorBytes.size)
        out.write(vendorBytes)
        writeLeInt(comments.size)
        for (c in comments) {
            writeLeInt(c.size)
            out.write(c)
        }
        return out.toByteArray()
    }

    private fun buildFlacPictureBlock(coverBytes: ByteArray, mime: String): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(coverBytes, 0, coverBytes.size, bounds)
        val w = bounds.outWidth.coerceAtLeast(0)
        val h = bounds.outHeight.coerceAtLeast(0)
        val mimeBytes = mime.toByteArray(Charsets.US_ASCII)
        val bb = ByteBuffer.allocate(4 + 4 + mimeBytes.size + 4 + 4 * 4 + 4 + coverBytes.size)
            .order(ByteOrder.BIG_ENDIAN)
        bb.putInt(3) // Front cover
        bb.putInt(mimeBytes.size)
        bb.put(mimeBytes)
        bb.putInt(0) // description len
        bb.putInt(w)
        bb.putInt(h)
        bb.putInt(24)
        bb.putInt(0)
        bb.putInt(coverBytes.size)
        bb.put(coverBytes)
        return bb.array()
    }

    private fun writeFlac(srcFile: File, outFile: File, meta: EditableAudioMetadata) {
        val preservedBlocks = ArrayList<Pair<Int, ByteArray>>()
        var vendor = "Glimpse"
        var preservedComments: List<Pair<String, String>> = emptyList()
        var audioStartOffset = 4L

        RandomAccessFile(srcFile, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (String(magic, Charsets.US_ASCII) != "fLaC") throw IllegalStateException("Not a valid FLAC file")
            val hdr = ByteArray(4)
            while (raf.filePointer + 4L <= raf.length()) {
                raf.readFully(hdr)
                val isLast = (hdr[0].toInt() and 0x80) != 0
                val type = hdr[0].toInt() and 0x7F
                val len = ((hdr[1].toInt() and 0xFF) shl 16) or ((hdr[2].toInt() and 0xFF) shl 8) or (hdr[3].toInt() and 0xFF)
                if (len < 0 || raf.filePointer + len > raf.length()) break
                when (type) {
                    1, 6 -> raf.seek(raf.filePointer + len) // drop old padding & picture
                    4 -> {
                        if (len <= 2_097_152) {
                            val block = ByteArray(len)
                            raf.readFully(block)
                            parseVorbisCommentEntries(block)?.let { (v, entries) ->
                                vendor = v
                                preservedComments = entries
                            }
                        } else {
                            raf.seek(raf.filePointer + len)
                        }
                    }
                    else -> {
                        val block = ByteArray(len)
                        raf.readFully(block)
                        preservedBlocks.add(type to block)
                    }
                }
                if (isLast) {
                    audioStartOffset = raf.filePointer
                    break
                }
            }

            val allBlocks = ArrayList<Pair<Int, ByteArray>>(preservedBlocks)
            val commentBlock = buildVorbisCommentPayload(vendor, preservedComments, meta)
            allBlocks.add(4 to commentBlock)
            meta.coverBytes?.takeIf { it.isNotEmpty() }?.let { cov ->
                allBlocks.add(6 to buildFlacPictureBlock(cov, meta.coverMime))
            }
            allBlocks.add(1 to ByteArray(512)) // padding

            FileOutputStream(outFile).use { fos ->
                fos.write("fLaC".toByteArray(Charsets.US_ASCII))
                for (i in allBlocks.indices) {
                    val (bType, bData) = allBlocks[i]
                    val lastFlag = if (i == allBlocks.lastIndex) 0x80 else 0x00
                    val size = bData.size
                    fos.write(
                        byteArrayOf(
                            (lastFlag or (bType and 0x7F)).toByte(),
                            ((size ushr 16) and 0xFF).toByte(),
                            ((size ushr 8) and 0xFF).toByte(),
                            (size and 0xFF).toByte()
                        )
                    )
                    fos.write(bData)
                }
                copyStreamRange(raf, audioStartOffset, (raf.length() - audioStartOffset).coerceAtLeast(0L), fos)
            }
        }
    }

    // =========================================================================
    // 3. MP4 / M4A / ALAC
    // =========================================================================

    private data class Mp4Box(
        val type: String,
        val start: Long,
        val size: Long,
        val headerLen: Long
    )

    private fun readMp4BoxHeader(raf: RandomAccessFile, pos: Long, end: Long): Mp4Box? {
        if (pos + 8L > end) return null
        raf.seek(pos)
        val hdr = ByteArray(8)
        raf.readFully(hdr)
        var size = decodeBeInt(hdr[0], hdr[1], hdr[2], hdr[3]).toLong() and 0xFFFFFFFFL
        val type = String(hdr, 4, 4, Charsets.ISO_8859_1)
        var hdrLen = 8L
        if (size == 1L && pos + 16L <= end) {
            val ext = ByteArray(8)
            raf.readFully(ext)
            size = 0L
            for (b in ext) size = (size shl 8) or (b.toLong() and 0xFF)
            hdrLen = 16L
        } else if (size == 0L) {
            size = end - pos
        }
        if (size < hdrLen || pos + size > end) return null
        return Mp4Box(type, pos, size, hdrLen)
    }

    private fun readMp4Extras(file: File): ContainerTagExtras {
        var albumArtist = ""
        var genre = ""
        var track = ""
        var disc = ""
        var composer = ""
        var comment = ""

        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            var pos = 0L
            while (pos + 8L <= len) {
                val box = readMp4BoxHeader(raf, pos, len) ?: break
                if (box.type == "moov" && box.size <= 32L * 1024 * 1024) {
                    val moovBytes = ByteArray(box.size.toInt())
                    raf.seek(box.start)
                    raf.readFully(moovBytes)
                    val ilst = findMp4NestedBoxBytes(moovBytes, 8, moovBytes.size, listOf("udta", "meta", "ilst"))
                    if (ilst != null) {
                        var ip = ilst.first
                        val iEnd = ilst.second
                        while (ip + 8 <= iEnd) {
                            val bSize = decodeBeInt(ilst.third[ip], ilst.third[ip + 1], ilst.third[ip + 2], ilst.third[ip + 3])
                            if (bSize < 8 || ip + bSize > iEnd) break
                            val bType = String(ilst.third, ip + 4, 4, Charsets.ISO_8859_1)
                            val dataVal = readMp4IlstData(ilst.third, ip + 8, ip + bSize)
                            if (dataVal != null) {
                                when (bType) {
                                    "aART" -> if (albumArtist.isEmpty()) albumArtist = dataVal.second
                                    "\u00A9gen" -> if (genre.isEmpty()) genre = dataVal.second
                                    "\u00A9wrt" -> if (composer.isEmpty()) composer = dataVal.second
                                    "\u00A9cmt" -> if (comment.isEmpty()) comment = dataVal.second
                                    "trkn" -> if (track.isEmpty()) track = parseMp4PairBytes(dataVal.first)
                                    "disk" -> if (disc.isEmpty()) disc = parseMp4PairBytes(dataVal.first)
                                }
                            }
                            ip += bSize
                        }
                    }
                    break
                }
                pos += box.size
            }
        }
        return ContainerTagExtras(albumArtist, genre, track, disc, composer, comment)
    }

    private fun readMp4IlstData(buf: ByteArray, start: Int, end: Int): Pair<ByteArray, String>? {
        var p = start
        while (p + 8 <= end) {
            val sz = decodeBeInt(buf[p], buf[p + 1], buf[p + 2], buf[p + 3])
            if (sz < 8 || p + sz > end) break
            val tp = String(buf, p + 4, 4, Charsets.ISO_8859_1)
            if (tp == "data" && sz >= 16) {
                val payload = buf.copyOfRange(p + 16, p + sz)
                return payload to String(payload, Charsets.UTF_8).trim('\u0000', ' ')
            }
            p += sz
        }
        return null
    }

    private fun parseMp4PairBytes(payload: ByteArray): String {
        if (payload.size < 4) return ""
        val num = ((payload[2].toInt() and 0xFF) shl 8) or (payload[3].toInt() and 0xFF)
        if (num <= 0) return ""
        val total = if (payload.size >= 6) ((payload[4].toInt() and 0xFF) shl 8) or (payload[5].toInt() and 0xFF) else 0
        return if (total > 0) "$num/$total" else "$num"
    }

    private fun findMp4NestedBoxBytes(buf: ByteArray, start: Int, end: Int, path: List<String>, depth: Int = 0): Triple<Int, Int, ByteArray>? {
        if (depth >= path.size) return Triple(start, end, buf)
        val target = path[depth]
        var p = start
        while (p + 8 <= end) {
            val sz = decodeBeInt(buf[p], buf[p + 1], buf[p + 2], buf[p + 3])
            if (sz < 8 || p + sz > end) break
            val tp = String(buf, p + 4, 4, Charsets.ISO_8859_1)
            if (tp == target) {
                val bodyStart = if (tp == "meta") (p + 12).coerceAtMost(p + sz) else p + 8
                return findMp4NestedBoxBytes(buf, bodyStart, p + sz, path, depth + 1)
            }
            p += sz
        }
        return null
    }

    private fun makeMp4Box(type: String, body: ByteArray, prefixZero4: Boolean = false): ByteArray {
        val total = 8 + (if (prefixZero4) 4 else 0) + body.size
        val out = ByteArray(total)
        System.arraycopy(encodeBeInt(total), 0, out, 0, 4)
        System.arraycopy(type.toByteArray(Charsets.ISO_8859_1), 0, out, 4, 4)
        val off = if (prefixZero4) 12 else 8
        System.arraycopy(body, 0, out, off, body.size)
        return out
    }

    private fun makeMp4DataItem(type: String, typeIndicator: Int, payload: ByteArray): ByteArray {
        val dataBody = ByteArray(8 + payload.size)
        System.arraycopy(encodeBeInt(typeIndicator), 0, dataBody, 0, 4)
        System.arraycopy(payload, 0, dataBody, 8, payload.size)
        val dataBox = makeMp4Box("data", dataBody)
        return makeMp4Box(type, dataBox)
    }

    private fun buildMp4NumPairPayload(raw: String): ByteArray? {
        val parts = raw.trim().split('/')
        val num = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
        val tot = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        return byteArrayOf(
            0, 0,
            ((num ushr 8) and 0xFF).toByte(), (num and 0xFF).toByte(),
            ((tot ushr 8) and 0xFF).toByte(), (tot and 0xFF).toByte(),
            0, 0
        )
    }

    private fun rewriteMp4BoxReplacingChild(
        buf: ByteArray,
        boxStart: Int,
        boxEnd: Int,
        boxType: String,
        isMeta: Boolean,
        targetChildType: String,
        newChildBytes: ByteArray
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val bodyStart = if (isMeta) (boxStart + 12).coerceAtMost(boxEnd) else boxStart + 8
        var p = bodyStart
        var replaced = false
        while (p + 8 <= boxEnd) {
            val sz = decodeBeInt(buf[p], buf[p + 1], buf[p + 2], buf[p + 3])
            if (sz < 8 || p + sz > boxEnd) break
            val tp = String(buf, p + 4, 4, Charsets.ISO_8859_1)
            if (tp == targetChildType) {
                if (!replaced) {
                    out.write(newChildBytes)
                    replaced = true
                }
            } else {
                out.write(buf, p, sz)
            }
            p += sz
        }
        if (!replaced) out.write(newChildBytes)
        return makeMp4Box(boxType, out.toByteArray(), prefixZero4 = isMeta)
    }

    private fun shiftMp4ChunkOffsetsInPlace(moov: ByteArray, start: Int, end: Int, delta: Long) {
        if (delta == 0L) return
        var p = start
        while (p + 8 <= end) {
            val sz = decodeBeInt(moov[p], moov[p + 1], moov[p + 2], moov[p + 3])
            if (sz < 8 || p + sz > end) break
            val tp = String(moov, p + 4, 4, Charsets.ISO_8859_1)
            when (tp) {
                "trak", "mdia", "minf", "stbl" -> shiftMp4ChunkOffsetsInPlace(moov, p + 8, p + sz, delta)
                "stco" -> {
                    if (sz >= 16) {
                        val count = decodeBeInt(moov[p + 12], moov[p + 13], moov[p + 14], moov[p + 15])
                        for (i in 0 until count.coerceAtLeast(0)) {
                            val eOff = p + 16 + i * 4
                            if (eOff + 4 > p + sz) break
                            val oldVal = decodeBeInt(moov[eOff], moov[eOff + 1], moov[eOff + 2], moov[eOff + 3]).toLong() and 0xFFFFFFFFL
                            val newVal = (oldVal + delta).coerceAtLeast(0L)
                            val b = encodeBeInt(newVal.toInt())
                            System.arraycopy(b, 0, moov, eOff, 4)
                        }
                    }
                }
                "co64" -> {
                    if (sz >= 16) {
                        val count = decodeBeInt(moov[p + 12], moov[p + 13], moov[p + 14], moov[p + 15])
                        val bb = ByteBuffer.wrap(moov).order(ByteOrder.BIG_ENDIAN)
                        for (i in 0 until count.coerceAtLeast(0)) {
                            val eOff = p + 16 + i * 8
                            if (eOff + 8 > p + sz) break
                            val oldVal = bb.getLong(eOff)
                            bb.putLong(eOff, (oldVal + delta).coerceAtLeast(0L))
                        }
                    }
                }
            }
            p += sz
        }
    }

    private fun writeMp4(srcFile: File, outFile: File, meta: EditableAudioMetadata) {
        val managedIlst = setOf(
            "\u00A9nam", "\u00A9ART", "\u00A9alb", "aART",
            "\u00A9day", "\u00A9gen", "trkn", "disk",
            "\u00A9wrt", "\u00A9cmt", "\u00A9lyr", "covr"
        )
        RandomAccessFile(srcFile, "r").use { raf ->
            val len = raf.length()
            val topBoxes = ArrayList<Mp4Box>()
            var pos = 0L
            while (pos + 8L <= len) {
                val b = readMp4BoxHeader(raf, pos, len) ?: break
                topBoxes.add(b)
                pos += b.size
            }
            val moovIdx = topBoxes.indexOfFirst { it.type == "moov" }
            if (moovIdx < 0) throw IllegalStateException("No MP4 moov box found")
            val oldMoov = topBoxes[moovIdx]
            if (oldMoov.size > 32L * 1024 * 1024) throw IllegalStateException("MP4 moov too large")

            val moovBuf = ByteArray(oldMoov.size.toInt())
            raf.seek(oldMoov.start)
            raf.readFully(moovBuf)

            // Build updated ilst preserving non-managed boxes
            val ilstOut = ByteArrayOutputStream()
            val existingIlst = findMp4NestedBoxBytes(moovBuf, 8, moovBuf.size, listOf("udta", "meta", "ilst"))
            if (existingIlst != null) {
                var p = existingIlst.first
                while (p + 8 <= existingIlst.second) {
                    val sz = decodeBeInt(moovBuf[p], moovBuf[p + 1], moovBuf[p + 2], moovBuf[p + 3])
                    if (sz < 8 || p + sz > existingIlst.second) break
                    val tp = String(moovBuf, p + 4, 4, Charsets.ISO_8859_1)
                    if (tp !in managedIlst) ilstOut.write(moovBuf, p, sz)
                    p += sz
                }
            }
            fun addUtf8(type: String, text: String) {
                if (text.isNotEmpty()) ilstOut.write(makeMp4DataItem(type, 1, text.toByteArray(Charsets.UTF_8)))
            }
            addUtf8("\u00A9nam", meta.title)
            addUtf8("\u00A9ART", meta.artist)
            addUtf8("\u00A9alb", meta.album)
            addUtf8("aART", meta.albumArtist)
            addUtf8("\u00A9day", meta.year)
            addUtf8("\u00A9gen", meta.genre)
            addUtf8("\u00A9wrt", meta.composer)
            addUtf8("\u00A9cmt", meta.comment)
            if (meta.lyrics.isNotBlank()) addUtf8("\u00A9lyr", meta.lyrics)
            buildMp4NumPairPayload(meta.trackNumber)?.let { ilstOut.write(makeMp4DataItem("trkn", 0, it)) }
            buildMp4NumPairPayload(meta.discNumber)?.let { ilstOut.write(makeMp4DataItem("disk", 0, it)) }
            meta.coverBytes?.takeIf { it.isNotEmpty() }?.let { cov ->
                val flag = if (meta.coverMime == "image/png") 14 else 13
                ilstOut.write(makeMp4DataItem("covr", flag, cov))
            }
            val newIlstBox = makeMp4Box("ilst", ilstOut.toByteArray())

            // Reconstruct meta -> udta -> moov
            val existingMetaBounds = findMp4BoxRange(moovBuf, 8, moovBuf.size, listOf("udta", "meta"))
            val newMetaBox = if (existingMetaBounds != null) {
                rewriteMp4BoxReplacingChild(moovBuf, existingMetaBounds.first, existingMetaBounds.second, "meta", true, "ilst", newIlstBox)
            } else {
                val hdlrBody = ByteArray(26).also { h ->
                    "mdir".toByteArray(Charsets.ISO_8859_1).copyInto(h, 8)
                    "appl".toByteArray(Charsets.ISO_8859_1).copyInto(h, 12)
                }
                val metaContent = ByteArrayOutputStream().apply {
                    write(makeMp4Box("hdlr", hdlrBody))
                    write(newIlstBox)
                }.toByteArray()
                makeMp4Box("meta", metaContent, prefixZero4 = true)
            }

            val existingUdtaBounds = findMp4BoxRange(moovBuf, 8, moovBuf.size, listOf("udta"))
            val newUdtaBox = if (existingUdtaBounds != null) {
                rewriteMp4BoxReplacingChild(moovBuf, existingUdtaBounds.first, existingUdtaBounds.second, "udta", false, "meta", newMetaBox)
            } else {
                makeMp4Box("udta", newMetaBox)
            }

            val newMoovBox = rewriteMp4BoxReplacingChild(moovBuf, 0, moovBuf.size, "moov", false, "udta", newUdtaBox)
            val delta = newMoovBox.size.toLong() - oldMoov.size
            val hasMdatAfterMoov = topBoxes.withIndex().any { (idx, b) -> idx > moovIdx && b.type == "mdat" }
            if (hasMdatAfterMoov && delta != 0L) {
                shiftMp4ChunkOffsetsInPlace(newMoovBox, 8, newMoovBox.size, delta)
            }

            FileOutputStream(outFile).use { fos ->
                for (i in topBoxes.indices) {
                    if (i == moovIdx) {
                        fos.write(newMoovBox)
                    } else {
                        val b = topBoxes[i]
                        copyStreamRange(raf, b.start, b.size, fos)
                    }
                }
            }
        }
    }

    private fun findMp4BoxRange(buf: ByteArray, start: Int, end: Int, path: List<String>, depth: Int = 0): Pair<Int, Int>? {
        if (depth >= path.size) return null
        val target = path[depth]
        var p = start
        while (p + 8 <= end) {
            val sz = decodeBeInt(buf[p], buf[p + 1], buf[p + 2], buf[p + 3])
            if (sz < 8 || p + sz > end) break
            val tp = String(buf, p + 4, 4, Charsets.ISO_8859_1)
            if (tp == target) {
                if (depth == path.lastIndex) return p to (p + sz)
                val bodyStart = if (tp == "meta") (p + 12).coerceAtMost(p + sz) else p + 8
                return findMp4BoxRange(buf, bodyStart, p + sz, path, depth + 1)
            }
            p += sz
        }
        return null
    }

    // =========================================================================
    // 4. OGG / OPUS
    // =========================================================================

    private val OGG_CRC_TABLE: IntArray by lazy {
        IntArray(256) { i ->
            var r = i shl 24
            repeat(8) {
                r = if ((r and 0x80000000.toInt()) != 0) (r shl 1) xor 0x04C11DB7 else (r shl 1)
            }
            r
        }
    }

    private fun computeOggCrc(page: ByteArray): Int {
        var crc = 0
        for (i in page.indices) {
            val b = if (i in 22..25) 0 else (page[i].toInt() and 0xFF)
            crc = (crc shl 8) xor OGG_CRC_TABLE[((crc ushr 24) xor b) and 0xFF]
        }
        return crc
    }

    private data class OggPageInfo(
        val offset: Long,
        val totalLen: Int,
        val headerType: Int,
        val granule: Long,
        val serial: Int,
        val seqNo: Int,
        val segments: ByteArray,
        val bodyOffset: Long,
        val bodyLen: Int
    )

    private fun readOggPageHeader(raf: RandomAccessFile, pos: Long, fileLen: Long): OggPageInfo? {
        if (pos + 27L > fileLen) return null
        raf.seek(pos)
        val hdr = ByteArray(27)
        raf.readFully(hdr)
        if (hdr[0] != 'O'.code.toByte() || hdr[1] != 'g'.code.toByte() || hdr[2] != 'g'.code.toByte() || hdr[3] != 'S'.code.toByte()) {
            return null
        }
        val headerType = hdr[5].toInt() and 0xFF
        val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
        val granule = bb.getLong(6)
        val serial = bb.getInt(14)
        val seqNo = bb.getInt(18)
        val numSegs = hdr[26].toInt() and 0xFF
        if (pos + 27L + numSegs > fileLen) return null
        val segs = ByteArray(numSegs)
        raf.readFully(segs)
        var bodyLen = 0
        for (s in segs) bodyLen += (s.toInt() and 0xFF)
        val bodyOffset = pos + 27L + numSegs
        if (bodyOffset + bodyLen > fileLen) return null
        return OggPageInfo(pos, 27 + numSegs + bodyLen, headerType, granule, serial, seqNo, segs, bodyOffset, bodyLen)
    }

    private fun assembleSecondOggPacket(file: File): Triple<ByteArray, Boolean, Long>? {
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val p0 = readOggPageHeader(raf, 0L, len) ?: return null
            var pos = p0.offset + p0.totalLen
            val packetOut = ByteArrayOutputStream()
            var isVorbis = false
            var firstBody = true
            while (pos < len) {
                val pg = readOggPageHeader(raf, pos, len) ?: break
                val body = ByteArray(pg.bodyLen)
                raf.seek(pg.bodyOffset)
                raf.readFully(body)
                if (firstBody) {
                    val vMark = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
                    val oMark = "OpusTags".toByteArray(Charsets.US_ASCII)
                    isVorbis = body.size >= 7 && body.sliceArray(0..6).contentEquals(vMark)
                    val validOpus = body.size >= 8 && body.sliceArray(0..7).contentEquals(oMark)
                    if (!isVorbis && !validOpus) return null
                    firstBody = false
                }
                // Stop once packet terminates (segment < 255 in this page)
                var pktBytesOnPage = 0
                var ended = false
                for (s in pg.segments) {
                    val sv = s.toInt() and 0xFF
                    pktBytesOnPage += sv
                    if (sv < 255) {
                        ended = true
                        break
                    }
                }
                packetOut.write(body, 0, minOf(pktBytesOnPage, body.size))
                pos += pg.totalLen
                if (ended) {
                    // Notice in Vorbis, Setup packet (0x05vorbis) can start on the same page OR next page
                    return Triple(packetOut.toByteArray(), isVorbis, pg.offset)
                }
            }
        }
        return null
    }

    private fun readOggExtras(file: File): ContainerTagExtras {
        val (pkt, isVorbis, _) = assembleSecondOggPacket(file) ?: return ContainerTagExtras()
        val prefixLen = if (isVorbis) 7 else 8
        if (pkt.size <= prefixLen) return ContainerTagExtras()
        return parseVorbisCommentExtras(pkt.copyOfRange(prefixLen, pkt.size))
    }

    private fun readOggPicture(file: File): ByteArray? {
        val (pkt, isVorbis, _) = assembleSecondOggPacket(file) ?: return null
        val prefixLen = if (isVorbis) 7 else 8
        if (pkt.size <= prefixLen) return null
        val parsed = parseVorbisCommentEntries(pkt.copyOfRange(prefixLen, pkt.size)) ?: return null
        for ((k, v) in parsed.second) {
            if (k.equals("METADATA_BLOCK_PICTURE", ignoreCase = true) && v.isNotBlank()) {
                val decoded = try { Base64.decode(v.trim(), Base64.DEFAULT) } catch (_: Exception) { null }
                if (decoded != null) {
                    extractFlacPictureImageBytes(decoded)?.let { return it }
                }
            }
        }
        return null
    }

    private fun buildOggPagesForPacket(
        packet: ByteArray,
        serial: Int,
        startSeq: Int,
        granule: Long,
        trailingData: ByteArray = ByteArray(0)
    ): Pair<List<ByteArray>, Int> {
        val pages = ArrayList<ByteArray>()
        var offset = 0
        var seq = startSeq
        val maxPagePayload = 255 * 255 // 65025
        while (true) {
            val rem = packet.size - offset
            val chunkLen = minOf(rem, maxPagePayload)
            val segList = ArrayList<Byte>()
            var cRem = chunkLen
            while (cRem >= 255) {
                segList.add(255.toByte())
                cRem -= 255
            }
            val finishedPacket = (offset + chunkLen) >= packet.size
            if (finishedPacket) {
                segList.add(cRem.toByte())
            }
            val continued = if (offset > 0) 0x01 else 0x00
            val extraBody = if (finishedPacket) trailingData else ByteArray(0)
            // Note: trailingData (like 0x05vorbis setup packet if originally packed) stays simple; we write clean setup packet on next segment if present
            if (finishedPacket && extraBody.isNotEmpty()) {
                var tRem = extraBody.size
                while (tRem >= 255) {
                    segList.add(255.toByte())
                    tRem -= 255
                }
                segList.add(tRem.toByte())
            }
            val segArr = segList.toByteArray()
            val pageBytes = ByteArray(27 + segArr.size + chunkLen + extraBody.size)
            val bb = ByteBuffer.wrap(pageBytes).order(ByteOrder.LITTLE_ENDIAN)
            bb.put('O'.code.toByte()); bb.put('g'.code.toByte()); bb.put('g'.code.toByte()); bb.put('S'.code.toByte())
            bb.put(0.toByte()) // version
            bb.put(continued.toByte())
            bb.putLong(if (finishedPacket) granule else -1L)
            bb.putInt(serial)
            bb.putInt(seq)
            bb.putInt(0) // CRC placeholder
            bb.put(segArr.size.toByte())
            bb.put(segArr)
            System.arraycopy(packet, offset, pageBytes, 27 + segArr.size, chunkLen)
            if (extraBody.isNotEmpty()) {
                System.arraycopy(extraBody, 0, pageBytes, 27 + segArr.size + chunkLen, extraBody.size)
            }
            val crc = computeOggCrc(pageBytes)
            bb.putInt(22, crc)
            pages.add(pageBytes)
            seq++
            offset += chunkLen
            if (finishedPacket) break
        }
        return pages to seq
    }

    private fun writeOgg(srcFile: File, outFile: File, meta: EditableAudioMetadata) {
        RandomAccessFile(srcFile, "r").use { raf ->
            val len = raf.length()
            val p0 = readOggPageHeader(raf, 0L, len) ?: throw IllegalStateException("Invalid Ogg stream")
            var pos = p0.offset + p0.totalLen

            // Assemble complete packet 1 (comment header) and note any trailing Vorbis setup bytes on its last page
            val pktOut = ByteArrayOutputStream()
            val trailingOnLastCommentPage = ByteArrayOutputStream()
            var firstComment = true
            var isVorbis = false
            var serial = p0.serial
            var afterCommentsPos = pos
            var ended = false

            while (pos < len && !ended) {
                val pg = readOggPageHeader(raf, pos, len) ?: break
                serial = pg.serial
                val body = ByteArray(pg.bodyLen)
                raf.seek(pg.bodyOffset)
                raf.readFully(body)
                if (firstComment) {
                    val vMark = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
                    val oMark = "OpusTags".toByteArray(Charsets.US_ASCII)
                    isVorbis = body.size >= 7 && body.sliceArray(0..6).contentEquals(vMark)
                    val isOpus = body.size >= 8 && body.sliceArray(0..7).contentEquals(oMark)
                    if (!isVorbis && !isOpus) throw IllegalStateException("Unsupported Ogg comment header")
                    firstComment = false
                }
                var bodyPos = 0
                for (s in pg.segments) {
                    val sv = s.toInt() and 0xFF
                    if (!ended) {
                        pktOut.write(body, bodyPos, sv)
                        bodyPos += sv
                        if (sv < 255) ended = true
                    } else {
                        trailingOnLastCommentPage.write(body, bodyPos, sv)
                        bodyPos += sv
                    }
                }
                pos += pg.totalLen
                afterCommentsPos = pos
            }

            val oldPkt = pktOut.toByteArray()
            val prefixLen = if (isVorbis) 7 else 8
            val prefix = oldPkt.copyOfRange(0, prefixLen)
            val parsed = if (oldPkt.size > prefixLen) parseVorbisCommentEntries(oldPkt.copyOfRange(prefixLen, oldPkt.size)) else null
            val vendor = parsed?.first ?: "Glimpse"
            val preserved = parsed?.second ?: emptyList()

            val newCommentBody = buildVorbisCommentPayload(vendor, preserved, meta, embedPictureComment = true)
            val newPkt = ByteArrayOutputStream().apply {
                write(prefix)
                write(newCommentBody)
                if (isVorbis) write(0x01) // framing bit for Vorbis comment packet
            }.toByteArray()

            // For Vorbis, trailing setup packet stays in its own clean header page(s) before audio
            val trailingSetup = trailingOnLastCommentPage.toByteArray()
            val (commentPages, nextSeq0) = buildOggPagesForPacket(
                packet = newPkt,
                serial = serial,
                startSeq = 1,
                granule = 0L
            )
            var nextSeq = nextSeq0
            val setupPages = if (trailingSetup.isNotEmpty()) {
                val (sp, ns) = buildOggPagesForPacket(
                    packet = trailingSetup,
                    serial = serial,
                    startSeq = nextSeq,
                    granule = 0L
                )
                nextSeq = ns
                sp
            } else emptyList()

            FileOutputStream(outFile).use { fos ->
                // Copy ID page (seq 0)
                copyStreamRange(raf, 0L, p0.totalLen.toLong(), fos)
                for (cp in commentPages) fos.write(cp)
                for (sp in setupPages) fos.write(sp)

                // Copy remaining audio pages, updating page_sequence_number & CRC32 cleanly
                var aPos = afterCommentsPos
                while (aPos < len) {
                    val pg = readOggPageHeader(raf, aPos, len)
                    if (pg == null) {
                        copyStreamRange(raf, aPos, len - aPos, fos)
                        break
                    }
                    val pgBytes = ByteArray(pg.totalLen)
                    raf.seek(aPos)
                    raf.readFully(pgBytes)
                    if (pg.serial == serial) {
                        val bb = ByteBuffer.wrap(pgBytes).order(ByteOrder.LITTLE_ENDIAN)
                        bb.putInt(18, nextSeq++)
                        bb.putInt(22, computeOggCrc(pgBytes))
                    }
                    fos.write(pgBytes)
                    aPos += pg.totalLen
                }
            }
        }
    }
}
