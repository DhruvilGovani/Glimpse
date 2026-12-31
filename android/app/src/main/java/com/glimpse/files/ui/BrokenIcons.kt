package com.glimpse.files.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Custom broken-outline (discontinuous stroke) icon set for Glimpse.
 * Every icon uses a 24x24 viewport with rounded stroke caps and intentional breaks in the outline.
 */
object BrokenIcons {

    private fun brokenIcon(
        name: String,
        vararg paths: String,
        strokeWidth: Float = 2.15f
    ): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        for (p in paths) {
            builder.addPath(
                pathData = addPathNodes(p),
                pathFillType = PathFillType.NonZero,
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        return builder.build()
    }

    // Navigation & Core Chrome
    val Home: ImageVector by lazy {
        brokenIcon(
            "BrokenHome",
            "M 4.0 10.6 L 10.8 4.6 C 11.5 4.0 12.5 4.0 13.2 4.6 L 20.0 10.6",
            "M 5.5 9.6 L 5.5 18.2 C 5.5 19.3 6.4 20.2 7.5 20.2 L 16.5 20.2 C 17.6 20.2 18.5 19.3 18.5 18.2 L 18.5 15.6",
            "M 18.5 9.6 L 18.5 12.2",
            "M 12.0 14.8 L 12.0 14.9"
        )
    }

    val Folder: ImageVector by lazy {
        brokenIcon(
            "BrokenFolder",
            "M 2.6 7.8 C 2.6 6.0 4.0 4.6 5.8 4.6 L 9.5 4.6 C 10.2 4.6 10.8 4.9 11.3 5.4 L 12.6 6.8 L 18.2 6.8 C 20.0 6.8 21.4 8.2 21.4 10.0 L 21.4 16.4 C 21.4 18.2 20.0 19.6 18.2 19.6 L 5.8 19.6 C 4.0 19.6 2.6 18.2 2.6 16.4 L 2.6 13.8",
            "M 2.6 10.7 L 2.6 10.8",
            "M 7.8 11.4 L 16.2 11.4",
            strokeWidth = 2.35f
        )
    }

    val FolderOpen: ImageVector by lazy {
        brokenIcon(
            "BrokenFolderOpen",
            "M 2.6 11.8 L 2.6 7.2 C 2.6 5.7 3.8 4.5 5.3 4.5 L 9.1 4.5 L 11.4 6.8 L 17.6 6.8 C 19.1 6.8 20.3 8.0 20.3 9.5 L 20.3 10.4",
            "M 4.4 19.6 L 17.8 19.6 C 19.0 19.6 20.0 18.8 20.4 17.6 L 21.6 12.8 C 22.0 11.4 21.0 10.2 19.6 10.2 L 6.8 10.2 C 5.5 10.2 4.4 11.1 4.0 12.3 L 2.8 16.4",
            strokeWidth = 2.35f
        )
    }

    val Search: ImageVector by lazy {
        brokenIcon(
            "BrokenSearch",
            "M 11.2 4.2 C 15.1 4.2 18.2 7.3 18.2 11.2 C 18.2 15.1 15.1 18.2 11.2 18.2 C 7.3 18.2 4.2 15.1 4.2 11.2 C 4.2 9.4 4.9 7.7 6.0 6.5",
            "M 8.3 4.8 L 8.4 4.8",
            "M 16.4 16.4 L 20.2 20.2"
        )
    }

    val Settings: ImageVector by lazy {
        brokenIcon(
            "BrokenSettings",
            "M 10.3 3.6 L 13.7 3.6 L 14.3 5.8 C 15.0 6.1 15.6 6.4 16.2 6.9 L 18.4 6.2 L 20.1 9.1 L 18.4 10.7 C 18.5 11.1 18.5 11.6 18.5 12.0 C 18.5 12.4 18.5 12.9 18.4 13.3 L 20.1 14.9 L 18.4 17.8 L 16.2 17.1 C 15.6 17.6 15.0 17.9 14.3 18.2 L 13.7 20.4 L 10.3 20.4 L 9.7 18.2 C 9.0 17.9 8.4 17.6 7.8 17.1 L 5.6 17.8 L 3.9 14.9 L 5.6 13.3",
            "M 5.6 10.7 L 3.9 9.1 L 5.6 6.2 L 7.8 6.9",
            "M 14.8 12.0 C 14.8 13.5 13.5 14.8 12.0 14.8 C 10.5 14.8 9.2 13.5 9.2 12.0 C 9.2 10.5 10.5 9.2 12.0 9.2 C 12.9 9.2 13.7 9.6 14.2 10.3"
        )
    }

    val Add: ImageVector by lazy {
        brokenIcon(
            "BrokenAdd",
            "M 12.0 5.0 L 12.0 10.2",
            "M 12.0 13.8 L 12.0 19.0",
            "M 5.0 12.0 L 19.0 12.0"
        )
    }

    val Remove: ImageVector by lazy {
        brokenIcon(
            "BrokenRemove",
            "M 5.0 12.0 L 10.5 12.0",
            "M 13.5 12.0 L 19.0 12.0"
        )
    }

    val Close: ImageVector by lazy {
        brokenIcon(
            "BrokenClose",
            "M 6.0 6.0 L 10.4 10.4",
            "M 13.6 13.6 L 18.0 18.0",
            "M 18.0 6.0 L 6.0 18.0"
        )
    }

    val Check: ImageVector by lazy {
        brokenIcon(
            "BrokenCheck",
            "M 4.8 12.4 L 9.4 17.0 L 14.8 11.4",
            "M 17.2 8.9 L 19.4 6.6"
        )
    }

    val ArrowBack: ImageVector by lazy {
        brokenIcon(
            "BrokenArrowBack",
            "M 10.5 6.0 L 4.5 12.0 L 10.5 18.0",
            "M 5.2 12.0 L 14.5 12.0",
            "M 17.8 12.0 L 19.5 12.0"
        )
    }

    val ChevronLeft: ImageVector by lazy {
        brokenIcon(
            "BrokenChevronLeft",
            "M 14.8 5.8 L 8.8 11.8",
            "M 11.0 14.2 L 14.8 18.2"
        )
    }

    val ChevronRight: ImageVector by lazy {
        brokenIcon(
            "BrokenChevronRight",
            "M 9.2 5.8 L 15.2 11.8",
            "M 13.0 14.2 L 9.2 18.2"
        )
    }

    val KeyboardArrowDown: ImageVector by lazy {
        brokenIcon(
            "BrokenArrowDown",
            "M 5.8 9.2 L 11.8 15.2",
            "M 14.2 13.0 L 18.2 9.2"
        )
    }

    val KeyboardArrowUp: ImageVector by lazy {
        brokenIcon(
            "BrokenArrowUp",
            "M 5.8 14.8 L 11.8 8.8",
            "M 14.2 11.0 L 18.2 14.8"
        )
    }

    val MoreHoriz: ImageVector by lazy {
        brokenIcon(
            "BrokenMoreHoriz",
            "M 6.0 12.0 L 6.1 12.0",
            "M 12.0 12.0 L 12.1 12.0",
            "M 18.0 12.0 L 18.1 12.0",
            strokeWidth = 2.6f
        )
    }

    // Category & File Type Icons (matching 19520.png broken-outline style)
    val Image: ImageVector by lazy {
        brokenIcon(
            "BrokenImage",
            "M 9.6 3.0 L 17.6 3.0 C 19.7 3.0 21.2 4.5 21.2 6.6 L 21.2 17.4 C 21.2 19.5 19.7 21.0 17.6 21.0 L 6.4 21.0 C 4.3 21.0 2.8 19.5 2.8 17.4 L 2.8 9.2",
            "M 5.8 4.4 L 5.9 4.4",
            "M 3.3 16.4 L 8.2 11.4 C 9.0 10.6 10.3 10.6 11.1 11.5 L 13.8 14.5 L 16.0 12.4 C 16.8 11.7 18.0 11.8 18.7 12.6 L 20.9 15.0",
            "M 15.6 7.8 L 15.7 7.8",
            strokeWidth = 2.35f
        )
    }

    val VideoFile: ImageVector by lazy {
        brokenIcon(
            "BrokenVideo",
            "M 2.6 13.6 L 2.6 8.2 C 2.6 6.3 4.1 4.8 6.0 4.8 L 13.2 4.8 C 15.1 4.8 16.6 6.3 16.6 8.2 L 16.6 15.8 C 16.6 17.7 15.1 19.2 13.2 19.2 L 6.0 19.2 C 4.7 19.2 3.5 18.4 3.0 17.2",
            "M 16.8 9.8 L 20.1 7.6 C 20.9 7.1 21.6 7.6 21.6 8.5 L 21.6 15.5 C 21.6 16.4 20.9 16.9 20.1 16.4 L 16.8 14.2",
            "M 8.2 10.2 L 11.8 12.0 L 8.2 13.8",
            strokeWidth = 2.35f
        )
    }

    val AudioFile: ImageVector by lazy {
        brokenIcon(
            "BrokenAudio",
            "M 9.4 16.8 L 9.4 5.8 L 19.6 3.6 L 19.6 11.0",
            "M 19.6 14.4 L 19.6 15.0",
            "M 9.4 17.2 C 9.4 18.9 8.0 20.2 6.3 20.2 C 4.6 20.2 3.2 18.9 3.2 17.2 C 3.2 15.5 4.6 14.2 6.3 14.2 C 7.2 14.2 8.0 14.6 8.6 15.2",
            "M 19.6 15.2 C 19.6 16.9 18.2 18.2 16.5 18.2 C 14.8 18.2 13.4 16.9 13.4 15.2 C 13.4 13.5 14.8 12.2 16.5 12.2 C 17.4 12.2 18.2 12.6 18.8 13.2",
            strokeWidth = 2.35f
        )
    }

    val Audiotrack: ImageVector by lazy { AudioFile }
    val MusicNote: ImageVector by lazy { AudioFile }

    val Headphones: ImageVector by lazy {
        brokenIcon(
            "BrokenHeadphones",
            "M 4.2 13.2 C 4.2 8.2 7.8 4.4 12.2 4.4 C 15.2 4.4 17.8 6.1 19.0 8.8",
            "M 19.8 11.4 L 19.8 13.2",
            "M 4.2 13.4 L 6.8 13.4 C 7.7 13.4 8.4 14.1 8.4 15.0 L 8.4 18.0 C 8.4 18.9 7.7 19.6 6.8 19.6 L 5.8 19.6 C 4.9 19.6 4.2 18.9 4.2 18.0 L 4.2 13.4",
            "M 19.8 13.4 L 17.2 13.4 C 16.3 13.4 15.6 14.1 15.6 15.0 L 15.6 18.0 C 15.6 18.9 16.3 19.6 17.2 19.6 L 18.2 19.6 C 19.1 19.6 19.8 18.9 19.8 18.0 L 19.8 16.0"
        )
    }

    val Description: ImageVector by lazy {
        brokenIcon(
            "BrokenDocument",
            "M 4.4 7.0 C 4.4 4.8 6.2 3.0 8.4 3.0 L 15.6 3.0 C 17.8 3.0 19.6 4.8 19.6 7.0 L 19.6 17.0 C 19.6 19.2 17.8 21.0 15.6 21.0 L 8.4 21.0 C 6.2 21.0 4.4 19.2 4.4 17.0 L 4.4 13.8",
            "M 4.4 10.4 L 4.4 10.5",
            "M 8.6 8.8 L 15.4 8.8",
            "M 8.6 12.6 L 15.4 12.6",
            "M 8.6 16.4 L 12.6 16.4",
            strokeWidth = 2.35f
        )
    }

    val Archive: ImageVector by lazy {
        brokenIcon(
            "BrokenArchive",
            "M 9.2 3.2 L 17.8 3.2 C 19.6 3.2 21.0 4.6 21.0 6.4 L 21.0 17.6 C 21.0 19.4 19.6 20.8 17.8 20.8 L 6.2 20.8 C 4.4 20.8 3.0 19.4 3.0 17.6 L 3.0 6.4 C 3.0 4.9 4.0 3.7 5.4 3.3",
            "M 6.8 8.4 L 17.2 8.4 L 17.2 15.6 L 6.8 15.6 Z",
            "M 9.8 12.0 L 14.2 12.0",
            strokeWidth = 2.35f
        )
    }

    val Download: ImageVector by lazy {
        brokenIcon(
            "BrokenDownload",
            "M 10.2 4.0 L 14.6 4.0 L 18.8 8.2 L 18.8 17.2 C 18.8 18.7 17.6 20.0 16.0 20.0 L 8.0 20.0 C 6.4 20.0 5.2 18.7 5.2 17.2 L 5.2 9.2",
            "M 7.2 5.8 L 7.3 5.8",
            "M 12.0 9.4 L 12.0 15.4",
            "M 9.4 13.0 L 12.0 15.6 L 14.6 13.0"
        )
    }

    val Android: ImageVector by lazy {
        brokenIcon(
            "BrokenApk",
            "M 12.0 2.6 L 20.4 7.3 L 20.4 16.7 L 12.0 21.4 L 3.6 16.7 L 3.6 11.4",
            "M 3.6 8.2 L 3.6 7.3 L 8.6 4.5",
            "M 4.1 7.6 L 12.0 12.0 L 19.9 7.6",
            "M 12.0 12.0 L 12.0 17.8",
            strokeWidth = 2.35f
        )
    }

    val InsertDriveFile: ImageVector by lazy {
        brokenIcon(
            "BrokenFile",
            "M 4.8 7.8 L 4.8 5.4 C 4.8 4.0 6.0 2.8 7.4 2.8 L 14.4 2.8 L 19.2 7.6 L 19.2 18.6 C 19.2 20.0 18.0 21.2 16.6 21.2 L 7.4 21.2 C 6.0 21.2 4.8 20.0 4.8 18.6 L 4.8 11.4",
            "M 14.0 3.0 L 14.0 8.0 L 19.0 8.0",
            strokeWidth = 2.35f
        )
    }

    val PieChart: ImageVector by lazy {
        brokenIcon(
            "BrokenAnalyzer",
            "M 12.0 3.8 L 12.0 12.0 L 19.6 15.2",
            "M 14.4 4.2 C 18.0 5.3 20.4 8.7 20.2 12.6",
            "M 18.2 17.6 C 16.7 19.3 14.5 20.3 12.0 20.3 C 7.4 20.3 3.7 16.6 3.7 12.0 C 3.7 8.2 6.2 5.0 9.6 4.1"
        )
    }

    val Tune: ImageVector by lazy {
        brokenIcon(
            "BrokenCustomize",
            "M 4.2 7.2 L 10.2 7.2",
            "M 15.8 7.2 L 19.8 7.2",
            "M 13.0 7.2 C 13.0 8.6 11.9 9.7 10.5 9.7 C 9.1 9.7 8.0 8.6 8.0 7.2 C 8.0 5.8 9.1 4.7 10.5 4.7",
            "M 4.2 16.8 L 8.2 16.8",
            "M 13.8 16.8 L 19.8 16.8",
            "M 16.0 16.8 C 16.0 18.2 14.9 19.3 13.5 19.3 C 12.1 19.3 11.0 18.2 11.0 16.8 C 11.0 15.4 12.1 14.3 13.5 14.3"
        )
    }

    val GridView: ImageVector by lazy {
        brokenIcon(
            "BrokenGrid",
            "M 4.2 6.8 L 4.2 5.4 C 4.2 4.7 4.7 4.2 5.4 4.2 L 9.4 4.2 C 10.1 4.2 10.6 4.7 10.6 5.4 L 10.6 9.4 C 10.6 10.1 10.1 10.6 9.4 10.6 L 5.4 10.6",
            "M 13.4 5.4 C 13.4 4.7 13.9 4.2 14.6 4.2 L 18.6 4.2 C 19.3 4.2 19.8 4.7 19.8 5.4 L 19.8 9.4 C 19.8 10.1 19.3 10.6 18.6 10.6 L 14.6 10.6 C 13.9 10.6 13.4 10.1 13.4 9.4 Z",
            "M 4.2 14.6 C 4.2 13.9 4.7 13.4 5.4 13.4 L 9.4 13.4 C 10.1 13.4 10.6 13.9 10.6 14.6 L 10.6 18.6 C 10.6 19.3 10.1 19.8 9.4 19.8 L 5.4 19.8 C 4.7 19.8 4.2 19.3 4.2 18.6 Z",
            "M 13.4 14.6 C 13.4 13.9 13.9 13.4 14.6 13.4 L 18.6 13.4 C 19.3 13.4 19.8 13.9 19.8 14.6 L 19.8 18.6 C 19.8 19.3 19.3 19.8 18.6 19.8 L 16.2 19.8"
        )
    }

    val ViewList: ImageVector by lazy {
        brokenIcon(
            "BrokenList",
            "M 4.5 6.8 L 5.2 6.8 M 8.6 6.8 L 15.8 6.8 M 18.2 6.8 L 19.5 6.8",
            "M 4.5 12.0 L 5.2 12.0 M 8.6 12.0 L 19.5 12.0",
            "M 4.5 17.2 L 5.2 17.2 M 8.6 17.2 L 13.8 17.2 M 16.4 17.2 L 19.5 17.2"
        )
    }

    // File Actions & Tools
    val ContentCopy: ImageVector by lazy {
        brokenIcon(
            "BrokenCopy",
            "M 8.6 7.4 L 8.6 5.6 C 8.6 4.6 9.4 3.8 10.4 3.8 L 17.8 3.8 C 18.8 3.8 19.6 4.6 19.6 5.6 L 19.6 13.8 C 19.6 14.8 18.8 15.6 17.8 15.6 L 16.2 15.6",
            "M 4.4 10.4 C 4.4 9.3 5.3 8.4 6.4 8.4 L 13.6 8.4 C 14.7 8.4 15.6 9.3 15.6 10.4 L 15.6 18.2 C 15.6 19.3 14.7 20.2 13.6 20.2 L 6.4 20.2 C 5.3 20.2 4.4 19.3 4.4 18.2 L 4.4 14.0"
        )
    }

    val DriveFileMove: ImageVector by lazy {
        brokenIcon(
            "BrokenMove",
            "M 3.5 8.2 C 3.5 6.8 4.6 5.7 6.0 5.7 L 9.4 5.7 L 11.3 7.7 L 18.0 7.7 C 19.4 7.7 20.5 8.8 20.5 10.2 L 20.5 16.5 C 20.5 17.9 19.4 19.0 18.0 19.0 L 6.0 19.0 C 4.6 19.0 3.5 17.9 3.5 16.5 L 3.5 13.5",
            "M 9.2 13.4 L 14.8 13.4 M 12.6 11.2 L 14.9 13.4 L 12.6 15.6"
        )
    }

    val Edit: ImageVector by lazy {
        brokenIcon(
            "BrokenEdit",
            "M 4.5 19.5 L 8.4 18.8 L 18.8 8.4 C 19.5 7.7 19.5 6.5 18.8 5.8 L 18.2 5.2 C 17.5 4.5 16.3 4.5 15.6 5.2 L 7.4 13.4",
            "M 5.4 15.4 L 4.5 19.5",
            "M 14.0 7.0 L 17.0 10.0"
        )
    }

    val PushPin: ImageVector by lazy {
        brokenIcon(
            "BrokenPin",
            "M 8.5 4.5 L 15.5 4.5 L 14.6 9.8 L 17.2 12.8 L 6.8 12.8 L 9.4 9.8 L 8.8 6.8",
            "M 12.0 13.0 L 12.0 16.8",
            "M 12.0 19.0 L 12.0 20.2"
        )
    }

    val Share: ImageVector by lazy {
        brokenIcon(
            "BrokenShare",
            "M 17.5 6.5 C 17.5 7.9 16.4 9.0 15.0 9.0 C 13.6 9.0 12.5 7.9 12.5 6.5 C 12.5 5.1 13.6 4.0 15.0 4.0",
            "M 8.5 12.0 C 8.5 13.4 7.4 14.5 6.0 14.5 C 4.6 14.5 3.5 13.4 3.5 12.0 C 3.5 10.6 4.6 9.5 6.0 9.5 C 7.4 9.5 8.5 10.6 8.5 12.0 Z",
            "M 17.5 17.5 C 17.5 18.9 16.4 20.0 15.0 20.0 C 13.6 20.0 12.5 18.9 12.5 17.5 C 12.5 16.1 13.6 15.0 15.0 15.0 C 16.4 15.0 17.5 16.1 17.5 17.5 Z",
            "M 8.3 10.7 L 12.7 7.8 M 8.3 13.3 L 12.7 16.2"
        )
    }

    val Delete: ImageVector by lazy {
        brokenIcon(
            "BrokenDelete",
            "M 4.5 6.8 L 19.5 6.8",
            "M 9.2 6.6 L 9.6 4.5 C 9.8 3.9 10.3 3.5 10.9 3.5 L 13.1 3.5 C 13.7 3.5 14.2 3.9 14.4 4.5 L 14.8 6.6",
            "M 6.5 7.2 L 7.2 18.2 C 7.3 19.4 8.3 20.3 9.5 20.3 L 14.5 20.3 C 15.7 20.3 16.7 19.4 16.8 18.2 L 17.2 12.0",
            "M 17.5 7.2 L 17.4 9.2",
            "M 10.2 10.8 L 10.2 16.4 M 13.8 10.8 L 13.8 16.4"
        )
    }

    val Restore: ImageVector by lazy {
        brokenIcon(
            "BrokenRestore",
            "M 4.4 10.2 C 5.3 6.6 8.5 4.0 12.3 4.0 C 16.8 4.0 20.4 7.6 20.4 12.0 C 20.4 16.4 16.8 20.0 12.3 20.0 C 9.2 20.0 6.5 18.2 5.2 15.6",
            "M 4.0 6.2 L 4.3 10.4 L 8.4 9.8",
            "M 12.2 8.2 L 12.2 12.3 L 15.0 14.0"
        )
    }

    val Wifi: ImageVector by lazy {
        brokenIcon(
            "BrokenWifi",
            "M 3.2 9.2 C 8.1 5.0 15.9 5.0 20.8 9.2",
            "M 6.4 12.5 C 8.8 10.5 12.1 10.0 14.9 11.1",
            "M 17.2 12.2 L 17.6 12.5",
            "M 9.6 15.8 C 11.0 14.7 13.0 14.7 14.4 15.8",
            "M 12.0 18.8 L 12.1 18.8",
            strokeWidth = 1.9f
        )
    }

    val Storage: ImageVector by lazy {
        brokenIcon(
            "BrokenStorage",
            "M 4.2 7.2 C 4.2 5.8 5.3 4.7 6.7 4.7 L 17.3 4.7 C 18.7 4.7 19.8 5.8 19.8 7.2 L 19.8 8.8 C 19.8 10.2 18.7 11.3 17.3 11.3 L 6.7 11.3 C 5.3 11.3 4.2 10.2 4.2 8.8",
            "M 4.2 15.2 C 4.2 13.8 5.3 12.7 6.7 12.7 L 17.3 12.7 C 18.7 12.7 19.8 13.8 19.8 15.2 L 19.8 16.8 C 19.8 18.2 18.7 19.3 17.3 19.3 L 9.0 19.3",
            "M 7.5 8.0 L 7.6 8.0 M 7.5 16.0 L 7.6 16.0"
        )
    }

    val Schedule: ImageVector by lazy {
        brokenIcon(
            "BrokenClock",
            "M 12.0 3.8 C 16.5 3.8 20.2 7.5 20.2 12.0 C 20.2 16.5 16.5 20.2 12.0 20.2 C 7.5 20.2 3.8 16.5 3.8 12.0 C 3.8 9.6 4.8 7.5 6.4 6.0",
            "M 9.0 4.4 L 9.1 4.4",
            "M 12.0 7.6 L 12.0 12.2 L 15.2 14.0"
        )
    }

    val History: ImageVector by lazy { Restore }

    val Palette: ImageVector by lazy {
        brokenIcon(
            "BrokenPalette",
            "M 12.0 3.8 C 16.6 3.8 20.2 7.2 20.2 11.4 C 20.2 13.7 18.5 15.2 16.4 15.2 L 14.6 15.2 C 13.5 15.2 12.8 16.2 13.2 17.2 C 13.6 18.4 12.7 20.2 11.2 20.2 C 6.9 20.2 3.8 16.5 3.8 12.0 C 3.8 9.4 4.9 7.1 6.8 5.5",
            "M 8.2 10.2 L 8.3 10.2 M 11.8 7.8 L 11.9 7.8 M 15.6 9.8 L 15.7 9.8"
        )
    }

    val Build: ImageVector by lazy {
        brokenIcon(
            "BrokenTools",
            "M 14.6 5.2 C 16.4 4.6 18.5 5.2 19.6 6.8 L 16.8 9.6 L 14.4 7.2 L 17.2 4.4",
            "M 13.2 8.6 L 5.2 16.6 C 4.4 17.4 4.4 18.6 5.2 19.4 C 6.0 20.2 7.2 20.2 8.0 19.4 L 12.6 14.8",
            "M 14.8 12.6 L 16.0 11.4"
        )
    }

    val Info: ImageVector by lazy {
        brokenIcon(
            "BrokenInfo",
            "M 12.0 3.8 C 16.5 3.8 20.2 7.5 20.2 12.0 C 20.2 16.5 16.5 20.2 12.0 20.2 C 7.5 20.2 3.8 16.5 3.8 12.0 C 3.8 9.3 5.1 6.9 7.2 5.4",
            "M 12.0 11.2 L 12.0 16.2",
            "M 12.0 8.2 L 12.0 8.3"
        )
    }

    val Verified: ImageVector by lazy {
        brokenIcon(
            "BrokenVerified",
            "M 12.0 3.6 L 14.5 5.2 L 17.5 5.2 L 18.8 7.9 L 20.4 10.4 L 19.5 13.3 L 19.8 16.3 L 17.2 17.9 L 15.0 19.8 L 12.0 19.1 L 9.0 19.8 L 6.8 17.9 L 4.2 16.3 L 4.5 13.3 L 3.6 10.4 L 5.2 7.9 L 6.5 5.2",
            "M 9.0 12.2 L 11.1 14.3 L 15.2 10.0"
        )
    }

    val Code: ImageVector by lazy {
        brokenIcon(
            "BrokenCode",
            "M 8.2 7.5 L 3.8 12.0 L 8.2 16.5",
            "M 15.8 7.5 L 20.2 12.0 L 15.8 16.5",
            "M 13.4 5.5 L 12.3 10.4",
            "M 11.7 13.6 L 10.6 18.5"
        )
    }

    val Send: ImageVector by lazy {
        brokenIcon(
            "BrokenSend",
            "M 3.8 11.2 L 20.2 4.2 L 16.8 19.8 L 11.6 15.2",
            "M 20.0 4.4 L 9.8 13.6 L 9.8 18.2 L 12.4 15.8"
        )
    }

    val AlternateEmail: ImageVector by lazy {
        brokenIcon(
            "BrokenAt",
            "M 15.4 12.0 C 15.4 13.9 13.9 15.4 12.0 15.4 C 10.1 15.4 8.6 13.9 8.6 12.0 C 8.6 10.1 10.1 8.6 12.0 8.6 C 13.9 8.6 15.4 10.1 15.4 12.0 L 15.4 14.2 C 15.4 15.3 16.3 16.2 17.4 16.2 C 18.8 16.2 20.0 14.8 20.0 12.2 C 20.0 7.6 16.4 4.0 12.0 4.0 C 7.6 4.0 4.0 7.6 4.0 12.0 C 4.0 16.4 7.6 20.0 12.0 20.0 C 13.6 20.0 15.1 19.5 16.3 18.7"
        )
    }

    val OpenInNew: ImageVector by lazy {
        brokenIcon(
            "BrokenOpenInNew",
            "M 11.0 5.2 L 6.4 5.2 C 5.2 5.2 4.2 6.2 4.2 7.4 L 4.2 17.6 C 4.2 18.8 5.2 19.8 6.4 19.8 L 16.6 19.8 C 17.8 19.8 18.8 18.8 18.8 17.6 L 18.8 13.0",
            "M 14.4 4.4 L 19.6 4.4 L 19.6 9.6",
            "M 19.4 4.6 L 11.6 12.4"
        )
    }

    // Media & Transport Controls
    val PlayArrow: ImageVector by lazy {
        brokenIcon(
            "BrokenPlay",
            "M 7.2 6.4 C 7.2 5.2 8.5 4.5 9.5 5.1 L 18.4 10.7 C 19.4 11.3 19.4 12.7 18.4 13.3 L 9.5 18.9 C 8.5 19.5 7.2 18.8 7.2 17.6 L 7.2 13.5",
            "M 7.2 10.2 L 7.2 10.3"
        )
    }

    val Pause: ImageVector by lazy {
        brokenIcon(
            "BrokenPause",
            "M 8.5 5.4 L 8.5 10.6 M 8.5 13.6 L 8.5 18.6",
            "M 15.5 5.4 L 15.5 18.6"
        )
    }

    val SkipNext: ImageVector by lazy {
        brokenIcon(
            "BrokenSkipNext",
            "M 5.8 6.2 L 14.4 12.0 L 5.8 17.8 L 5.8 12.8",
            "M 18.2 6.2 L 18.2 17.8"
        )
    }

    val SkipPrevious: ImageVector by lazy {
        brokenIcon(
            "BrokenSkipPrev",
            "M 18.2 6.2 L 9.6 12.0 L 18.2 17.8 L 18.2 12.8",
            "M 5.8 6.2 L 5.8 17.8"
        )
    }

    val Repeat: ImageVector by lazy {
        brokenIcon(
            "BrokenRepeat",
            "M 16.5 4.5 L 19.5 7.5 L 16.5 10.5",
            "M 4.5 11.5 L 4.5 9.8 C 4.5 8.5 5.5 7.5 6.8 7.5 L 19.2 7.5",
            "M 7.5 19.5 L 4.5 16.5 L 7.5 13.5",
            "M 19.5 12.5 L 19.5 14.2 C 19.5 15.5 18.5 16.5 17.2 16.5 L 4.8 16.5"
        )
    }

    val RepeatOne: ImageVector by lazy {
        brokenIcon(
            "BrokenRepeatOne",
            "M 16.5 4.5 L 19.5 7.5 L 16.5 10.5",
            "M 4.5 11.5 L 4.5 9.8 C 4.5 8.5 5.5 7.5 6.8 7.5 L 19.2 7.5",
            "M 7.5 19.5 L 4.5 16.5 L 7.5 13.5",
            "M 19.5 12.5 L 19.5 14.2 C 19.5 15.5 18.5 16.5 17.2 16.5 L 4.8 16.5",
            "M 11.2 10.4 L 12.3 9.6 L 12.3 14.4"
        )
    }

    val Shuffle: ImageVector by lazy {
        brokenIcon(
            "BrokenShuffle",
            "M 4.2 7.2 L 8.2 7.2 L 15.8 16.8 L 19.8 16.8",
            "M 17.4 4.8 L 19.8 7.2 L 17.4 9.6",
            "M 17.4 14.4 L 19.8 16.8 L 17.4 19.2",
            "M 4.2 16.8 L 8.2 16.8 L 10.4 14.0",
            "M 13.6 10.0 L 15.8 7.2 L 19.8 7.2"
        )
    }

    val ChatBubbleOutline: ImageVector by lazy {
        brokenIcon(
            "BrokenLyrics",
            "M 8.5 4.4 L 16.8 4.4 C 18.7 4.4 20.2 5.9 20.2 7.8 L 20.2 14.2 C 20.2 16.1 18.7 17.6 16.8 17.6 L 9.2 17.6 L 5.0 20.2 L 5.0 14.8",
            "M 5.0 11.6 L 5.0 7.8 C 5.0 6.5 5.7 5.4 6.8 4.8",
            "M 9.0 9.6 L 15.6 9.6 M 9.0 12.8 L 13.2 12.8"
        )
    }

    val FormatListBulleted: ImageVector by lazy { ViewList }

    val PlayCircleOutline: ImageVector by lazy {
        brokenIcon(
            "BrokenPlayCircle",
            "M 12.0 3.8 C 16.5 3.8 20.2 7.5 20.2 12.0 C 20.2 16.5 16.5 20.2 12.0 20.2 C 7.5 20.2 3.8 16.5 3.8 12.0 C 3.8 9.2 5.2 6.8 7.3 5.3",
            "M 10.2 8.8 L 15.6 12.0 L 10.2 15.2 Z"
        )
    }

    val Timer: ImageVector by lazy {
        brokenIcon(
            "BrokenTimer",
            "M 9.4 3.2 L 14.6 3.2",
            "M 12.0 5.6 C 16.1 5.6 19.4 8.9 19.4 13.0 C 19.4 17.1 16.1 20.4 12.0 20.4 C 7.9 20.4 4.6 17.1 4.6 13.0 C 4.6 10.4 5.9 8.1 7.9 6.8",
            "M 12.0 9.4 L 12.0 13.2 L 14.6 14.8",
            "M 17.6 6.8 L 19.2 5.2"
        )
    }

    val Speed: ImageVector by lazy {
        brokenIcon(
            "BrokenSpeed",
            "M 4.4 16.8 C 3.6 15.3 3.2 13.6 3.4 11.7 C 3.8 7.4 7.5 4.2 11.8 4.2 C 16.4 4.2 20.2 7.8 20.6 12.3",
            "M 19.6 16.8 L 20.1 15.4",
            "M 12.0 14.2 L 16.2 9.6",
            "M 13.4 14.2 C 13.4 15.0 12.8 15.6 12.0 15.6 C 11.2 15.6 10.6 15.0 10.6 14.2"
        )
    }

    val Equalizer: ImageVector by lazy {
        brokenIcon(
            "BrokenEqualizer",
            "M 6.5 10.5 L 6.5 18.5",
            "M 12.0 5.5 L 12.0 11.5 M 12.0 14.5 L 12.0 18.5",
            "M 17.5 8.5 L 17.5 18.5",
            strokeWidth = 2.1f
        )
    }

    // Video Player Specific Icons
    val Lock: ImageVector by lazy {
        brokenIcon(
            "BrokenLock",
            "M 5.4 13.2 L 5.4 12.2 C 5.4 10.9 6.5 9.8 7.8 9.8 L 16.2 9.8 C 17.5 9.8 18.6 10.9 18.6 12.2 L 18.6 17.8 C 18.6 19.1 17.5 20.2 16.2 20.2 L 7.8 20.2 C 6.5 20.2 5.4 19.1 5.4 17.8 L 5.4 16.2",
            "M 8.4 9.6 L 8.4 7.2 C 8.4 5.2 10.0 3.6 12.0 3.6 C 14.0 3.6 15.6 5.2 15.6 7.2 L 15.6 9.6",
            "M 12.0 14.2 L 12.0 16.0"
        )
    }

    val LockOpen: ImageVector by lazy {
        brokenIcon(
            "BrokenLockOpen",
            "M 5.4 13.2 L 5.4 12.2 C 5.4 10.9 6.5 9.8 7.8 9.8 L 16.2 9.8 C 17.5 9.8 18.6 10.9 18.6 12.2 L 18.6 17.8 C 18.6 19.1 17.5 20.2 16.2 20.2 L 7.8 20.2 C 6.5 20.2 5.4 19.1 5.4 17.8 L 5.4 16.2",
            "M 8.4 9.6 L 8.4 7.2 C 8.4 5.2 10.0 3.6 12.0 3.6 C 13.6 3.6 15.0 4.6 15.4 6.1",
            "M 12.0 14.2 L 12.0 16.0"
        )
    }

    val ScreenRotation: ImageVector by lazy {
        brokenIcon(
            "BrokenRotation",
            "M 7.5 16.5 L 14.5 9.5 C 15.3 8.7 16.5 8.7 17.3 9.5 L 19.5 11.7 C 20.3 12.5 20.3 13.7 19.5 14.5 L 12.5 21.5 C 11.7 22.3 10.5 22.3 9.7 21.5 L 7.5 19.3",
            "M 4.5 11.5 C 4.5 7.4 7.8 4.0 12.0 4.0 L 14.2 4.0 M 12.2 2.2 L 14.4 4.0 L 12.2 5.8"
        )
    }

    val FitScreen: ImageVector by lazy {
        brokenIcon(
            "BrokenFitScreen",
            "M 4.2 8.6 L 4.2 6.0 C 4.2 5.0 5.0 4.2 6.0 4.2 L 8.6 4.2",
            "M 15.4 4.2 L 18.0 4.2 C 19.0 4.2 19.8 5.0 19.8 6.0 L 19.8 8.6",
            "M 19.8 15.4 L 19.8 18.0 C 19.8 19.0 19.0 19.8 18.0 19.8 L 15.4 19.8",
            "M 8.6 19.8 L 6.0 19.8 C 5.0 19.8 4.2 19.0 4.2 18.0 L 4.2 15.4",
            "M 8.6 9.2 L 15.4 9.2 L 15.4 14.8 L 8.6 14.8"
        )
    }

    val Subtitles: ImageVector by lazy {
        brokenIcon(
            "BrokenSubtitles",
            "M 4.0 13.2 L 4.0 7.6 C 4.0 6.2 5.2 5.0 6.6 5.0 L 17.4 5.0 C 18.8 5.0 20.0 6.2 20.0 7.6 L 20.0 16.4 C 20.0 17.8 18.8 19.0 17.4 19.0 L 6.6 19.0 C 5.5 19.0 4.6 18.3 4.2 17.3",
            "M 7.5 12.2 L 11.5 12.2 M 14.2 12.2 L 16.5 12.2",
            "M 7.5 15.2 L 9.8 15.2 M 12.5 15.2 L 16.5 15.2"
        )
    }

    val BrightnessMedium: ImageVector by lazy {
        brokenIcon(
            "BrokenBrightness",
            "M 12.0 8.2 C 14.1 8.2 15.8 9.9 15.8 12.0 C 15.8 14.1 14.1 15.8 12.0 15.8 C 9.9 15.8 8.2 14.1 8.2 12.0 C 8.2 10.6 9.0 9.4 10.1 8.7",
            "M 12.0 3.2 L 12.0 5.0 M 12.0 19.0 L 12.0 20.8 M 3.2 12.0 L 5.0 12.0 M 19.0 12.0 L 20.8 12.0 M 5.8 5.8 L 7.1 7.1 M 16.9 16.9 L 18.2 18.2 M 5.8 18.2 L 7.1 16.9 M 16.9 7.1 L 18.2 5.8"
        )
    }

    val VolumeUp: ImageVector by lazy {
        brokenIcon(
            "BrokenVolume",
            "M 4.2 9.8 L 7.8 9.8 L 12.4 5.8 L 12.4 18.2 L 7.8 14.2 L 4.2 14.2 L 4.2 12.2",
            "M 15.8 9.2 C 17.0 10.7 17.0 13.3 15.8 14.8",
            "M 18.4 6.8 C 20.4 9.7 20.4 14.3 18.4 17.2"
        )
    }

    val Replay10: ImageVector by lazy {
        brokenIcon(
            "BrokenReplay10",
            "M 5.4 9.6 C 6.4 6.6 9.2 4.5 12.5 4.5 C 16.6 4.5 20.0 7.9 20.0 12.0 C 20.0 16.1 16.6 19.5 12.5 19.5 C 9.3 19.5 6.6 17.5 5.5 14.7",
            "M 4.6 6.2 L 5.2 9.8 L 8.8 9.0",
            "M 9.8 10.6 L 10.6 9.8 L 10.6 14.4 M 13.4 11.4 C 13.4 10.4 14.1 9.8 14.9 9.8 C 15.7 9.8 16.4 10.4 16.4 11.4 L 16.4 12.8 C 16.4 13.8 15.7 14.4 14.9 14.4 C 14.1 14.4 13.4 13.8 13.4 12.8 Z"
        )
    }

    val Forward10: ImageVector by lazy {
        brokenIcon(
            "BrokenForward10",
            "M 18.6 9.6 C 17.6 6.6 14.8 4.5 11.5 4.5 C 7.4 4.5 4.0 7.9 4.0 12.0 C 4.0 16.1 7.4 19.5 11.5 19.5 C 14.7 19.5 17.4 17.5 18.5 14.7",
            "M 19.4 6.2 L 18.8 9.8 L 15.2 9.0",
            "M 8.6 10.6 L 9.4 9.8 L 9.4 14.4 M 12.2 11.4 C 12.2 10.4 12.9 9.8 13.7 9.8 C 14.5 9.8 15.2 10.4 15.2 11.4 L 15.2 12.8 C 15.2 13.8 14.5 14.4 13.7 14.4 C 12.9 14.4 12.2 13.8 12.2 12.8 Z"
        )
    }

    val ViewStream: ImageVector by lazy {
        brokenIcon(
            "BrokenViewStream",
            "M 4.5 9.2 L 4.5 6.2 C 4.5 5.3 5.2 4.6 6.1 4.6 L 17.9 4.6 C 18.8 4.6 19.5 5.3 19.5 6.2 L 19.5 9.2 C 19.5 10.1 18.8 10.8 17.9 10.8 L 8.2 10.8",
            "M 4.5 17.8 L 4.5 14.8 C 4.5 13.9 5.2 13.2 6.1 13.2 L 15.8 13.2 M 19.5 14.8 L 19.5 17.8 C 19.5 18.7 18.8 19.4 17.9 19.4 L 6.1 19.4"
        )
    }

    val PageSingle: ImageVector by lazy {
        brokenIcon(
            "BrokenPageSingle",
            "M 6.0 13.5 L 6.0 5.4 C 6.0 4.5 6.7 3.8 7.6 3.8 L 16.4 3.8 C 17.3 3.8 18.0 4.5 18.0 5.4 L 18.0 18.6 C 18.0 19.5 17.3 20.2 16.4 20.2 L 7.6 20.2 C 6.7 20.2 6.0 19.5 6.0 18.6 L 6.0 16.8",
            "M 9.2 8.8 L 14.8 8.8 M 9.2 12.2 L 14.8 12.2 M 9.2 15.6 L 12.8 15.6"
        )
    }

    val Brush: ImageVector by lazy {
        brokenIcon(
            "BrokenBrush",
            "M 15.5 4.2 L 19.8 8.5 L 10.4 17.9 L 5.2 19.2 L 6.5 14.0 L 13.4 7.1",
            "M 13.0 6.7 L 17.3 11.0"
        )
    }

    val Highlight: ImageVector by lazy {
        brokenIcon(
            "BrokenHighlight",
            "M 15.8 3.8 L 20.2 8.2 L 11.8 16.6 L 7.4 12.2 L 13.8 5.8",
            "M 7.4 12.2 L 4.8 16.4 L 7.6 19.2 L 11.8 16.6",
            "M 4.2 20.4 L 19.8 20.4"
        )
    }

    val LaserPointer: ImageVector by lazy {
        brokenIcon(
            "BrokenLaserPointer",
            "M 12.0 12.0 m -2.4 0 a 2.4 2.4 0 1 0 4.8 0 a 2.4 2.4 0 1 0 -4.8 0",
            "M 12.0 3.6 L 12.0 6.2 M 12.0 17.8 L 12.0 20.4 M 3.6 12.0 L 6.2 12.0 M 17.8 12.0 L 20.4 12.0",
            "M 6.2 6.2 L 7.9 7.9 M 16.1 16.1 L 17.8 17.8"
        )
    }

    val Eraser: ImageVector by lazy {
        brokenIcon(
            "BrokenEraser",
            "M 14.8 4.4 L 20.0 9.6 C 20.6 10.2 20.6 11.2 20.0 11.8 L 12.4 19.4 L 7.2 19.4 L 4.0 16.2 C 3.4 15.6 3.4 14.6 4.0 14.0 L 12.0 6.0",
            "M 8.6 9.4 L 14.6 15.4 M 12.4 19.4 L 20.2 19.4"
        )
    }

    val Undo: ImageVector by lazy {
        brokenIcon(
            "BrokenUndo",
            "M 8.4 6.2 L 4.4 10.2 L 8.4 14.2",
            "M 4.8 10.2 L 14.4 10.2 C 17.4 10.2 19.6 12.4 19.6 15.2 C 19.6 17.6 17.8 19.4 15.4 19.4 L 11.6 19.4"
        )
    }

    val Redo: ImageVector by lazy {
        brokenIcon(
            "BrokenRedo",
            "M 15.6 6.2 L 19.6 10.2 L 15.6 14.2",
            "M 19.2 10.2 L 9.6 10.2 C 6.6 10.2 4.4 12.4 4.4 15.2 C 4.4 17.6 6.2 19.4 8.6 19.4 L 12.4 19.4"
        )
    }

    val Compress: ImageVector by lazy {
        brokenIcon(
            "BrokenCompress",
            "M 12.0 3.6 L 12.0 9.2 M 9.2 6.6 L 12.0 9.4 L 14.8 6.6",
            "M 12.0 20.4 L 12.0 14.8 M 9.2 17.4 L 12.0 14.6 L 14.8 17.4",
            "M 4.2 12.0 L 9.2 12.0 M 14.8 12.0 L 19.8 12.0"
        )
    }

    val Print: ImageVector by lazy {
        brokenIcon(
            "BrokenPrint",
            "M 7.2 8.8 L 7.2 4.4 L 16.8 4.4 L 16.8 8.8",
            "M 6.8 16.4 L 5.4 16.4 C 4.4 16.4 3.6 15.6 3.6 14.6 L 3.6 10.6 C 3.6 9.6 4.4 8.8 5.4 8.8 L 18.6 8.8 C 19.6 8.8 20.4 9.6 20.4 10.6 L 20.4 14.6 C 20.4 15.6 19.6 16.4 18.6 16.4 L 17.2 16.4",
            "M 7.2 13.6 L 16.8 13.6 L 16.8 19.8 L 7.2 19.8 L 7.2 15.8"
        )
    }

    val Save: ImageVector by lazy {
        brokenIcon(
            "BrokenSave",
            "M 4.4 14.5 L 4.4 5.8 C 4.4 4.8 5.2 4.0 6.2 4.0 L 16.2 4.0 L 19.6 7.4 L 19.6 18.2 C 19.6 19.2 18.8 20.0 17.8 20.0 L 6.2 20.0 C 5.2 20.0 4.4 19.2 4.4 18.2",
            "M 8.0 4.0 L 8.0 9.0 L 15.0 9.0 L 15.0 4.0",
            "M 8.2 20.0 L 8.2 14.0 L 15.8 14.0 L 15.8 20.0"
        )
    }

    val Export: ImageVector by lazy {
        brokenIcon(
            "BrokenExport",
            "M 5.0 13.5 L 5.0 17.6 C 5.0 18.9 6.1 20.0 7.4 20.0 L 16.6 20.0 C 17.9 20.0 19.0 18.9 19.0 17.6 L 19.0 13.5",
            "M 12.0 14.8 L 12.0 4.4",
            "M 8.2 8.2 L 12.0 4.2 L 15.8 8.2"
        )
    }

    val PdfDoc: ImageVector by lazy {
        brokenIcon(
            "BrokenPdfDoc",
            "M 4.6 7.8 L 4.6 5.2 C 4.6 3.9 5.7 2.8 7.0 2.8 L 14.4 2.8 L 19.4 7.8 L 19.4 18.8 C 19.4 20.1 18.3 21.2 17.0 21.2 L 7.0 21.2 C 5.7 21.2 4.6 20.1 4.6 18.8 L 4.6 11.4",
            "M 14.0 3.0 L 14.0 8.2 L 19.2 8.2",
            "M 8.6 17.4 L 8.6 11.0 L 11.4 11.0 C 12.9 11.0 13.9 11.9 13.9 13.1 C 13.9 14.4 12.9 15.2 11.4 15.2 L 8.6 15.2",
            "M 15.8 17.4 L 15.8 17.3",
            strokeWidth = 2.35f
        )
    }

    val PptSlide: ImageVector by lazy {
        brokenIcon(
            "BrokenPptSlide",
            "M 2.4 4.0 L 21.6 4.0",
            "M 3.8 4.2 L 3.8 14.8 C 3.8 16.0 4.8 17.0 6.0 17.0 L 18.0 17.0 C 19.2 17.0 20.2 16.0 20.2 14.8 L 20.2 9.8",
            "M 20.2 4.2 L 20.2 6.6",
            "M 12.0 17.2 L 12.0 21.0 M 8.0 21.0 L 12.0 18.2 L 16.0 21.0",
            "M 7.8 13.6 L 7.8 10.6 M 12.0 13.6 L 12.0 7.8 M 16.2 13.6 L 16.2 9.6",
            strokeWidth = 2.35f
        )
    }

    val WordDoc: ImageVector by lazy {
        brokenIcon(
            "BrokenWordDoc",
            "M 4.6 7.8 L 4.6 5.2 C 4.6 3.9 5.7 2.8 7.0 2.8 L 14.4 2.8 L 19.4 7.8 L 19.4 18.8 C 19.4 20.1 18.3 21.2 17.0 21.2 L 7.0 21.2 C 5.7 21.2 4.6 20.1 4.6 18.8 L 4.6 11.4",
            "M 14.0 3.0 L 14.0 8.2 L 19.2 8.2",
            "M 7.6 11.8 L 9.3 17.4 L 11.5 13.0 L 13.7 17.4 L 15.4 11.8",
            strokeWidth = 2.35f
        )
    }

    val Spreadsheet: ImageVector by lazy {
        brokenIcon(
            "BrokenSpreadsheet",
            "M 9.0 3.2 L 18.2 3.2 C 19.8 3.2 21.0 4.4 21.0 6.0 L 21.0 18.0 C 21.0 19.6 19.8 20.8 18.2 20.8 L 5.8 20.8 C 4.2 20.8 3.0 19.6 3.0 18.0 L 3.0 6.0 C 3.0 4.8 3.8 3.8 4.9 3.4",
            "M 3.2 8.8 L 20.8 8.8",
            "M 3.2 14.6 L 20.8 14.6",
            "M 9.4 9.0 L 9.4 20.6",
            strokeWidth = 2.35f
        )
    }

    val CodeFile: ImageVector by lazy {
        brokenIcon(
            "BrokenCodeFile",
            "M 4.6 7.8 L 4.6 5.2 C 4.6 3.9 5.7 2.8 7.0 2.8 L 14.4 2.8 L 19.4 7.8 L 19.4 18.8 C 19.4 20.1 18.3 21.2 17.0 21.2 L 7.0 21.2 C 5.7 21.2 4.6 20.1 4.6 18.8 L 4.6 11.4",
            "M 14.0 3.0 L 14.0 8.2 L 19.2 8.2",
            "M 9.8 12.2 L 7.4 14.6 L 9.8 17.0",
            "M 14.2 12.2 L 16.6 14.6 L 14.2 17.0",
            "M 12.8 11.4 L 11.2 17.8",
            strokeWidth = 2.25f
        )
    }

    val Refresh: ImageVector by lazy {
        brokenIcon(
            "BrokenRefresh",
            "M 18.8 8.4 C 17.4 5.8 14.9 4.2 11.8 4.2 C 7.5 4.2 4.2 7.6 4.2 12.0 C 4.2 16.4 7.5 19.8 11.8 19.8 C 15.4 19.8 18.4 17.5 19.4 14.2",
            "M 14.8 8.6 L 19.2 8.6 L 19.2 4.2"
        )
    }

    val AmbientGlow: ImageVector by lazy {
        brokenIcon(
            "BrokenAmbientGlow",
            "M 12.0 3.4 L 13.8 8.4 L 18.8 10.2 L 13.8 12.0 L 12.0 17.0 L 10.2 12.0 L 5.2 10.2 L 10.2 8.4 Z",
            "M 18.2 15.2 L 19.0 17.2 L 21.0 18.0 L 19.0 18.8 L 18.2 20.8 L 17.4 18.8 L 15.4 18.0 L 17.4 17.2 Z"
        )
    }

    val Fullscreen: ImageVector by lazy {
        brokenIcon(
            "BrokenFullscreen",
            "M 4.5 9.0 L 4.5 4.5 L 9.0 4.5",
            "M 15.0 4.5 L 19.5 4.5 L 19.5 9.0",
            "M 19.5 15.0 L 19.5 19.5 L 15.0 19.5",
            "M 9.0 19.5 L 4.5 19.5 L 4.5 15.0",
            strokeWidth = 2.15f
        )
    }

    val FullscreenExit: ImageVector by lazy {
        brokenIcon(
            "BrokenFullscreenExit",
            "M 9.0 4.5 L 9.0 9.0 L 4.5 9.0",
            "M 15.0 4.5 L 15.0 9.0 L 19.5 9.0",
            "M 19.5 15.0 L 15.0 15.0 L 15.0 19.5",
            "M 9.0 19.5 L 9.0 15.0 L 4.5 15.0",
            strokeWidth = 2.15f
        )
    }

    val DragHandle: ImageVector by lazy {
        brokenIcon(
            "BrokenDragHandle",
            "M 5.5 8.5 L 18.5 8.5",
            "M 5.5 12.0 L 18.5 12.0",
            "M 5.5 15.5 L 18.5 15.5",
            strokeWidth = 2.0f
        )
    }
}
