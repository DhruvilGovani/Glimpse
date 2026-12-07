package com.glimpse.files.data

import android.graphics.Bitmap
import java.io.File

object DocxThumbRenderer {
    fun renderFirstPage(file: File, targetWidthPx: Int = 420): Bitmap? {
        return DocxRenderEngine.renderFirstPageThumbnail(file, targetWidthPx)
    }
}
