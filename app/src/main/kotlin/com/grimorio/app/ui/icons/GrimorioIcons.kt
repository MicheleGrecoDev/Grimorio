package com.grimorio.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Ultra-lightweight vector icon set containing ONLY the 20 icons used by Grimorio,
 * eliminating ~32 MB of `material-icons-extended` DEX classes and speeding up builds dramatically.
 */
object GrimorioIcons {

    private inline fun icon(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).apply(block).build()

    private val FillBlack = SolidColor(Color.Black)

    val Settings: ImageVector by lazy {
        icon("Settings") {
            addPath(
                pathData = addPathNodes(
                    "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58 " +
                        "c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96 " +
                        "c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84 " +
                        "c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33 " +
                        "c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58 " +
                        "C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61 " +
                        "l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54 " +
                        "c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54 " +
                        "c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32 " +
                        "c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94z M12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6 " +
                        "s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(fill = FillBlack) {
                moveTo(9f, 16.17f); lineTo(4.83f, 12f); lineToRelative(-1.42f, 1.41f); lineTo(9f, 19f)
                lineTo(21f, 7f); lineToRelative(-1.41f, -1.41f); close()
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            path(fill = FillBlack) {
                moveTo(19f, 9f); horizontalLineToRelative(-4f); verticalLineTo(3f); horizontalLineTo(9f)
                verticalLineToRelative(6f); horizontalLineTo(5f); lineToRelative(7f, 7f); close()
                moveTo(5f, 18f); verticalLineToRelative(2f); horizontalLineToRelative(14f); verticalLineToRelative(-2f); close()
            }
        }
    }
    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack", autoMirror = true) {
            path(fill = FillBlack) {
                moveTo(20f, 11f); horizontalLineTo(7.83f); lineToRelative(5.59f, -5.59f)
                lineTo(12f, 4f); lineToRelative(-8f, 8f); lineToRelative(8f, 8f)
                lineToRelative(1.41f, -1.41f); lineTo(7.83f, 13f); horizontalLineTo(20f); close()
            }
        }
    }

    val Sort: ImageVector by lazy {
        icon("Sort", autoMirror = true) {
            path(fill = FillBlack) {
                moveTo(3f, 18f); horizontalLineToRelative(6f); verticalLineToRelative(-2f); horizontalLineTo(3f); close()
                moveTo(3f, 6f); verticalLineToRelative(2f); horizontalLineToRelative(18f); verticalLineTo(6f); close()
                moveTo(3f, 13f); horizontalLineToRelative(12f); verticalLineToRelative(-2f); horizontalLineTo(3f); close()
            }
        }
    }

    val AutoStories: ImageVector by lazy {
        icon("AutoStories") {
            path(fill = FillBlack) {
                moveTo(19f, 3f); curveToRelative(-1.9f, 0f, -4.05f, 0.4f, -5.5f, 1.5f)
                curveTo(12.05f, 3.4f, 9.9f, 3f, 8f, 3f); curveTo(5.5f, 3f, 3.15f, 3.65f, 1.5f, 4.9f)
                verticalLineToRelative(14.65f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                curveToRelative(0.2f, 0f, 0.35f, -0.05f, 0.5f, -0.15f)
                curveTo(4.5f, 19.55f, 6.45f, 19f, 8f, 19f); curveToRelative(1.9f, 0f, 4.05f, 0.4f, 5.5f, 1.5f)
                curveToRelative(1.35f, -0.85f, 3.8f, -1.5f, 5.5f, -1.5f)
                curveToRelative(1.65f, 0f, 3.35f, 0.3f, 4.75f, 1.05f)
                curveToRelative(0.45f, 0.25f, 0.75f, -0.1f, 0.75f, -0.55f); verticalLineTo(4.9f)
                curveTo(22.85f, 3.65f, 20.5f, 3f, 19f, 3f); close()
                moveTo(21f, 17.5f); curveToRelative(-1.1f, -0.35f, -2.3f, -0.5f, -3.5f, -0.5f)
                curveToRelative(-1.7f, 0f, -4.15f, 0.65f, -5.5f, 1.5f); verticalLineTo(6.5f)
                curveToRelative(1.35f, -0.85f, 3.8f, -1.5f, 5.5f, -1.5f)
                curveToRelative(1.2f, 0f, 2.4f, 0.15f, 3.5f, 0.5f); verticalLineTo(17.5f); close()
            }
        }
    }

    val BookmarkFilled: ImageVector by lazy {
        icon("BookmarkFilled") {
            path(fill = FillBlack) {
                moveTo(17f, 3f); horizontalLineTo(7f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(16f); lineToRelative(7f, -3f); lineToRelative(7f, 3f)
                verticalLineTo(5f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
            }
        }
    }

    val BookmarkOutline: ImageVector by lazy {
        icon("BookmarkOutline") {
            path(fill = FillBlack) {
                moveTo(17f, 3f); horizontalLineTo(7f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(16f); lineToRelative(7f, -3f); lineToRelative(7f, 3f)
                verticalLineTo(5f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(17f, 18f); lineToRelative(-5f, -2.18f); lineTo(7f, 18f); verticalLineTo(5f)
                horizontalLineToRelative(10f); verticalLineToRelative(13f); close()
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle") {
            path(fill = FillBlack) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.48f, 10f, 10f, 10f); reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(10f, 17f); lineToRelative(-5f, -5f); lineToRelative(1.41f, -1.41f)
                lineTo(10f, 14.17f); lineToRelative(7.59f, -7.59f); lineTo(19f, 8f); close()
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(fill = FillBlack) {
                moveTo(19f, 6.41f); lineTo(17.59f, 5f); lineTo(12f, 10.59f)
                lineTo(6.41f, 5f); lineTo(5f, 6.41f); lineTo(10.59f, 12f)
                lineTo(5f, 17.59f); lineTo(6.41f, 19f); lineTo(12f, 13.41f)
                lineTo(17.59f, 19f); lineTo(19f, 17.59f); lineTo(13.41f, 12f); close()
            }
        }
    }

    val History: ImageVector by lazy {
        icon("History", autoMirror = true) {
            addPath(
                pathData = addPathNodes(
                    "M13,3c-4.97,0 -9,4.03 -9,9L1,12l3.89,3.89 0.07,0.14L9,12L6,12c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9zM12,8v5l4.28,2.54 0.72,-1.21 -3.5,-2.08L13.5,8L12,8z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Casino: ImageVector by lazy {
        icon("Casino") {
            addPath(
                pathData = addPathNodes(
                    "M19,3H5C3.9,3 3,3.9 3,5v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V5C21,3.9 20.1,3 19,3zM7.5,18c-0.83,0 -1.5,-0.67 -1.5,-1.5S6.67,15 7.5,15s1.5,0.67 1.5,1.5S8.33,18 7.5,18zM7.5,9C6.67,9 6,8.33 6,7.5S6.67,6 7.5,6S9,6.67 9,7.5S8.33,9 7.5,9zM12,13.5c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5s1.5,0.67 1.5,1.5S12.83,13.5 12,13.5zM16.5,18c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5s1.5,0.67 1.5,1.5S17.33,18 16.5,18zM16.5,9C15.67,9 15,8.33 15,7.5S15.67,6 16.5,6S18,6.67 18,7.5S17.33,9 16.5,9z",
                ),
                fill = FillBlack, pathFillType = PathFillType.EvenOdd,
            )
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            addPath(
                pathData = addPathNodes(
                    "M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z",
                ),
                fill = FillBlack,
            )
        }
    }

    val DragHandle: ImageVector by lazy {
        icon("DragHandle") {
            addPath(
                pathData = addPathNodes(
                    "M20,9H4v2h16V9zM4,15h16v-2H4V15z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            addPath(
                pathData = addPathNodes(
                    "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z",
                ),
                fill = FillBlack,
            )
        }
    }

    val DeleteOutline: ImageVector by lazy {
        icon("DeleteOutline") {
            path(fill = FillBlack) {
                moveTo(6f, 19f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(8f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(7f); horizontalLineTo(6f); close()
                moveTo(8f, 9f); horizontalLineToRelative(8f); verticalLineToRelative(10f); horizontalLineTo(8f); close()
                moveTo(15.5f, 4f); lineToRelative(-1f, -1f); horizontalLineToRelative(-5f)
                lineToRelative(-1f, 1f); horizontalLineTo(5f); verticalLineToRelative(2f)
                horizontalLineToRelative(14f); verticalLineTo(4f); close()
            }
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            path(fill = FillBlack) {
                moveTo(3f, 17.25f); verticalLineTo(21f); horizontalLineToRelative(3.75f)
                lineTo(17.81f, 9.94f); lineToRelative(-3.75f, -3.75f); close()
                moveTo(20.71f, 7.04f); curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineToRelative(-2.34f, -2.34f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineToRelative(-1.83f, 1.83f); lineToRelative(3.75f, 3.75f); close()
            }
        }
    }

    val ErrorOutline: ImageVector by lazy {
        icon("ErrorOutline") {
            path(fill = FillBlack) {
                moveTo(11f, 15f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
                moveTo(11f, 7f); horizontalLineToRelative(2f); verticalLineToRelative(6f); horizontalLineToRelative(-2f); close()
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.48f, 10f, 10f, 10f); reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveToRelative(-4.41f, 0f, -8f, -3.59f, -8f, -8f)
                reflectiveCurveToRelative(3.59f, -8f, 8f, -8f); reflectiveCurveToRelative(8f, 3.59f, 8f, 8f)
                reflectiveCurveToRelative(-3.59f, 8f, -8f, 8f); close()
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            path(fill = FillBlack) {
                moveTo(10f, 4f); horizontalLineTo(4f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(12f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(8f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineToRelative(-8f); close()
            }
        }
    }

    val FolderOpen: ImageVector by lazy {
        icon("FolderOpen") {
            path(fill = FillBlack) {
                moveTo(20f, 6f); horizontalLineToRelative(-8f); lineToRelative(-2f, -2f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(12f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(8f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(8f); horizontalLineToRelative(16f); close()
            }
        }
    }

    val GridView: ImageVector by lazy {
        icon("GridView") {
            path(fill = FillBlack) {
                moveTo(3f, 3f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineTo(3f); close()
                moveTo(13f, 3f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
                moveTo(3f, 13f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineTo(3f); close()
                moveTo(13f, 13f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
            }
        }
    }

    val Image: ImageVector by lazy {
        icon("Image") {
            path(fill = FillBlack) {
                moveTo(21f, 19f); verticalLineTo(5f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                horizontalLineTo(5f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(14f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); close()
                moveTo(8.5f, 13.5f); lineToRelative(2.5f, 3.01f); lineTo(14.5f, 12f)
                lineToRelative(4.5f, 6f); horizontalLineTo(5f); close()
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            path(fill = FillBlack) {
                moveTo(18f, 8f); horizontalLineToRelative(-1f); verticalLineTo(6f)
                curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f); reflectiveCurveTo(7f, 3.24f, 7f, 6f)
                verticalLineToRelative(2f); horizontalLineTo(6f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(10f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(12f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(10f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(9f, 6f); curveToRelative(0f, -1.66f, 1.34f, -3f, 3f, -3f)
                reflectiveCurveToRelative(3f, 1.34f, 3f, 3f); verticalLineToRelative(2f); horizontalLineTo(9f); close()
            }
        }
    }

    val PlayArrow: ImageVector by lazy {
        icon("PlayArrow") {
            path(fill = FillBlack) {
                moveTo(8f, 5f); verticalLineToRelative(14f); lineToRelative(11f, -7f); close()
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            path(fill = FillBlack) {
                moveTo(17.65f, 6.35f); curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
                curveToRelative(-4.42f, 0f, -7.99f, 3.58f, -7.99f, 8f); reflectiveCurveToRelative(3.57f, 8f, 7.99f, 8f)
                curveToRelative(3.73f, 0f, 6.84f, -2.55f, 7.73f, -6f); horizontalLineToRelative(-2.08f)
                curveToRelative(-0.82f, 2.33f, -3.04f, 4f, -5.65f, 4f); curveToRelative(-3.31f, 0f, -6f, -2.69f, -6f, -6f)
                reflectiveCurveToRelative(2.69f, -6f, 6f, -6f); curveToRelative(1.66f, 0f, 3.14f, 0.69f, 4.22f, 1.78f)
                lineTo(13f, 11f); horizontalLineToRelative(7f); verticalLineTo(4f); close()
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(fill = FillBlack) {
                moveTo(15.5f, 14f); horizontalLineToRelative(-0.79f); lineToRelative(-0.28f, -0.27f)
                curveTo(15.41f, 12.59f, 16f, 11.11f, 16f, 9.5f); curveTo(16f, 5.91f, 13.09f, 3f, 9.5f, 3f)
                reflectiveCurveTo(3f, 5.91f, 3f, 9.5f); reflectiveCurveTo(5.91f, 16f, 9.5f, 16f)
                curveToRelative(1.61f, 0f, 3.09f, -0.59f, 4.23f, -1.57f); lineToRelative(0.27f, 0.28f)
                verticalLineToRelative(0.79f); lineToRelative(5f, 4.99f); lineTo(20.49f, 19f); close()
                moveTo(9.5f, 14f); curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f)
                reflectiveCurveTo(7.01f, 5f, 9.5f, 5f); reflectiveCurveTo(14f, 7.01f, 14f, 9.5f)
                reflectiveCurveTo(11.99f, 14f, 9.5f, 14f); close()
            }
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            path(fill = FillBlack) {
                moveTo(3f, 17f); verticalLineToRelative(2f); horizontalLineToRelative(6f); verticalLineToRelative(-2f); close()
                moveTo(3f, 5f); verticalLineToRelative(2f); horizontalLineToRelative(10f); verticalLineTo(5f); close()
                moveTo(13f, 21f); verticalLineToRelative(-2f); horizontalLineToRelative(8f); verticalLineToRelative(-2f)
                horizontalLineToRelative(-8f); verticalLineToRelative(-2f); horizontalLineToRelative(-2f); verticalLineToRelative(6f); close()
                moveTo(7f, 9f); verticalLineToRelative(2f); horizontalLineTo(3f); verticalLineToRelative(2f)
                horizontalLineToRelative(4f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineTo(9f); close()
                moveTo(21f, 13f); verticalLineToRelative(-2f); horizontalLineTo(11f); verticalLineToRelative(2f); close()
                moveTo(15f, 9f); horizontalLineToRelative(2f); verticalLineTo(7f); horizontalLineToRelative(4f)
                verticalLineTo(5f); horizontalLineToRelative(-4f); verticalLineTo(3f); horizontalLineToRelative(-2f); close()
            }
        }
    }

    val WifiOff: ImageVector by lazy {
        icon("WifiOff") {
            path(fill = FillBlack) {
                moveTo(2.28f, 3f); lineTo(1f, 4.27f); lineToRelative(2.47f, 2.47f)
                curveTo(2.35f, 7.39f, 1.4f, 8.15f, 0.6f, 9f); lineTo(12f, 21.5f); lineToRelative(3.9f, -4.3f)
                lineToRelative(3.83f, 3.83f); lineTo(21f, 19.76f); close()
                moveTo(12f, 3f); curveToRelative(-2.6f, 0f, -5.05f, 0.6f, -7.2f, 1.65f)
                lineToRelative(1.55f, 1.55f); curveTo(8.1f, 5.45f, 10f, 5f, 12f, 5f)
                curveToRelative(3.85f, 0f, 7.35f, 1.45f, 10f, 3.85f); lineToRelative(1.4f, -1.55f)
                curveTo(20.3f, 4.65f, 16.35f, 3f, 12f, 3f); close()
            }
        }
    }

    val Wifi: ImageVector by lazy {
        icon("Wifi") {
            addPath(
                pathData = addPathNodes(
                    "M1,9l2,2c4.97,-4.97 13.03,-4.97 18,0l2,-2C16.93,2.93 7.08,2.93 1,9zm8,8l3,3 3,-3c-1.65,-1.66 -4.34,-1.66 -6,0zm-4,-4l2,2c2.76,-2.76 7.24,-2.76 10,0l2,-2C15.14,9.14 8.87,9.14 5,13z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Notes: ImageVector by lazy {
        icon("Notes", autoMirror = true) {
            addPath(
                pathData = addPathNodes(
                    "M14,2H6C4.9,2 4,2.9 4,4v16c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V8L14,2zM16,18H8v-2h8V18zM16,14H8v-2h8V14zM13,9V3.5L18.5,9H13z",
                ),
                fill = FillBlack,
            )
        }
    }

    val ContentCut: ImageVector by lazy {
        icon("ContentCut") {
            addPath(
                pathData = addPathNodes(
                    "M9.64,7.64c0.23,-0.5 0.36,-1.05 0.36,-1.64c0,-2.21 -1.79,-4 -4,-4S2,3.79 2,6s1.79,4 4,4c0.59,0 1.14,-0.13 1.64,-0.36L10,12l-2.36,2.36C7.14,14.13 6.59,14 6,14c-2.21,0 -4,1.79 -4,4s1.79,4 4,4s4,-1.79 4,-4c0,-0.59 -0.13,-1.14 -0.36,-1.64L12,14l7,7h3v-1L9.64,7.64zM6,8C4.9,8 4,7.11 4,6s0.9,-2 2,-2s2,0.89 2,2S7.1,8 6,8zm0,12c-1.1,0 -2,-0.89 -2,-2s0.9,-2 2,-2s2,0.89 2,2S7.1,20 6,20zm6,-7.5c-0.28,0 -0.5,-0.22 -0.5,-0.5s0.22,-0.5 0.5,-0.5s0.5,0.22 0.5,0.5S12.28,12.5 12,12.5zM19,3l-6,6l2,2l7,-7V3H19z",
                ),
                fill = FillBlack,
            )
        }
    }

    val BarChart: ImageVector by lazy {
        icon("BarChart") {
            addPath(
                pathData = addPathNodes(
                    "M5,9.2h3V19H5V9.2zM10.6,5h2.8v14h-2.8V5zm5.6,8H19v6h-2.8V13z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            addPath(
                pathData = addPathNodes(
                    "M18,16.08c-0.76,0 -1.44,0.3 -1.96,0.77L8.91,12.7c0.05,-0.23 0.09,-0.46 0.09,-0.7s-0.04,-0.47 -0.09,-0.7l7.05,-4.11c0.54,0.5 1.25,0.81 2.04,0.81c1.66,0 3,-1.34 3,-3s-1.34,-3 -3,-3s-3,1.34 -3,3c0,0.24 0.04,0.47 0.09,0.7L8.04,9.81C7.5,9.31 6.79,9 6,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3c0.79,0 1.5,-0.31 2.04,-0.81l7.12,4.16c-0.05,0.21 -0.08,0.43 -0.08,0.65c0,1.61 1.31,2.92 2.92,2.92s2.92,-1.31 2.92,-2.92S19.61,16.08 18,16.08z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Archive: ImageVector by lazy {
        icon("Archive") {
            addPath(
                pathData = addPathNodes(
                    "M20.54,5.23l-1.39,-1.68C18.88,3.21 18.47,3 18,3H6C5.53,3 5.12,3.21 4.84,3.55L3.46,5.23C3.17,5.57 3,6.02 3,6.5V19c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V6.5C21,6.02 20.83,5.57 20.54,5.23zM12,17.5L6.5,12H10v-2h4v2h3.5L12,17.5zM5.12,5l0.81,-1h12l0.94,1H5.12z",
                ),
                fill = FillBlack,
            )
        }
    }

    val FormatQuote: ImageVector by lazy {
        icon("FormatQuote") {
            addPath(
                pathData = addPathNodes(
                    "M6,17h3l2,-4V7H5v6h3L6,17zm8,0h3l2,-4V7h-6v6h3L14,17z",
                ),
                fill = FillBlack,
            )
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight", autoMirror = true) {
            path(fill = FillBlack) {
                moveTo(10f, 6f); lineTo(8.59f, 7.41f); lineTo(13.17f, 12f)
                lineTo(8.59f, 16.59f); lineTo(10f, 18f); lineToRelative(6f, -6f); close()
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft", autoMirror = true) {
            path(fill = FillBlack) {
                moveTo(15.41f, 7.41f); lineTo(14f, 6f); lineToRelative(-6f, 6f)
                lineToRelative(6f, 6f); lineToRelative(1.41f, -1.41f); lineTo(10.83f, 12f); close()
            }
        }
    }

    val ArrowForward: ImageVector by lazy {
        icon("ArrowForward", autoMirror = true) {
            path(fill = FillBlack) {
                moveTo(12f, 4f); lineToRelative(-1.41f, 1.41f); lineTo(16.17f, 11f); horizontalLineTo(4f)
                verticalLineToRelative(2f); horizontalLineToRelative(12.17f); lineToRelative(-5.58f, 5.59f)
                lineTo(12f, 20f); lineToRelative(8f, -8f); close()
            }
        }
    }

    val ArrowUpward: ImageVector by lazy {
        icon("ArrowUpward") {
            path(fill = FillBlack) {
                moveTo(4f, 12f); lineToRelative(1.41f, 1.41f); lineTo(11f, 7.83f); verticalLineTo(20f)
                horizontalLineToRelative(2f); verticalLineTo(7.83f); lineToRelative(5.58f, 5.59f)
                lineTo(20f, 12f); lineToRelative(-8f, -8f); close()
            }
        }
    }

    val ArrowDownward: ImageVector by lazy {
        icon("ArrowDownward") {
            path(fill = FillBlack) {
                moveTo(20f, 12f); lineToRelative(-1.41f, -1.41f); lineTo(13f, 16.17f); verticalLineTo(4f)
                horizontalLineToRelative(-2f); verticalLineToRelative(12.17f); lineToRelative(-5.58f, -5.59f)
                lineTo(4f, 12f); lineToRelative(8f, 8f); close()
            }
        }
    }

    val Menu: ImageVector by lazy {
        icon("Menu") {
            path(fill = FillBlack) {
                moveTo(3f, 18f); horizontalLineToRelative(18f); verticalLineToRelative(-2f); horizontalLineTo(3f); close()
                moveTo(3f, 13f); horizontalLineToRelative(18f); verticalLineToRelative(-2f); horizontalLineTo(3f); close()
                moveTo(3f, 6f); verticalLineToRelative(2f); horizontalLineToRelative(18f); verticalLineTo(6f); close()
            }
        }
    }

    val FitScreen: ImageVector by lazy {
        icon("FitScreen") {
            path(fill = FillBlack) {
                moveTo(17f, 4f); horizontalLineToRelative(3f); curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f)
                verticalLineToRelative(2f); horizontalLineToRelative(-2f); verticalLineTo(6f); horizontalLineToRelative(-3f); close()
                moveTo(4f, 8f); verticalLineTo(6f); horizontalLineToRelative(3f); verticalLineTo(4f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(2f); close()
                moveTo(20f, 16f); verticalLineToRelative(2f); horizontalLineToRelative(-3f); verticalLineToRelative(2f)
                horizontalLineToRelative(3f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-2f); close()
                moveTo(7f, 18f); horizontalLineTo(4f); verticalLineToRelative(-2f); horizontalLineTo(2f); verticalLineToRelative(2f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(3f); close()
                moveTo(18f, 8f); horizontalLineTo(6f); verticalLineToRelative(8f); horizontalLineToRelative(12f); close()
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        icon("OpenInNew", autoMirror = true) {
            path(fill = FillBlack) {
                moveTo(19f, 19f); horizontalLineTo(5f); verticalLineTo(5f); horizontalLineToRelative(7f)
                verticalLineTo(3f); horizontalLineTo(5f); curveToRelative(-1.11f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(14f); curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f); horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-7f); horizontalLineToRelative(-2f); close()
                moveTo(14f, 3f); verticalLineToRelative(2f); horizontalLineToRelative(3.59f)
                lineToRelative(-9.83f, 9.83f); lineToRelative(1.41f, 1.41f); lineTo(19f, 6.41f)
                verticalLineTo(10f); horizontalLineToRelative(2f); verticalLineTo(3f); close()
            }
        }
    }

    val Palette: ImageVector by lazy {
        icon("Palette") {
            addPath(
                pathData = addPathNodes(
                    "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9c0.83,0 1.5,-0.67 1.5,-1.5c0,-0.39 -0.15,-0.74 -0.39,-1.01c-0.23,-0.26 -0.38,-0.61 -0.38,-0.99c0,-0.83 0.67,-1.5 1.5,-1.5H16c2.76,0 5,-2.24 5,-5C21,6.58 16.97,3 12,3zM6.5,12C5.67,12 5,11.33 5,10.5S5.67,9 6.5,9S8,9.67 8,10.5S7.33,12 6.5,12zm3,-4C8.67,8 8,7.33 8,6.5S8.67,5 9.5,5S11,5.67 11,6.5S10.33,8 9.5,8zm5,0c-0.83,0 -1.5,-0.67 -1.5,-1.5S13.67,5 14.5,5S16,5.67 16,6.5S15.33,8 14.5,8zm3,4c-0.83,0 -1.5,-0.67 -1.5,-1.5S16.67,9 17.5,9S19,9.67 19,10.5S18.33,12 17.5,12z",
                ),
                fill = FillBlack,
            )
        }
    }

    val TextFields: ImageVector by lazy {
        icon("TextFields") {
            path(fill = FillBlack) {
                moveTo(2.5f, 4f); verticalLineToRelative(3f); horizontalLineToRelative(5f); verticalLineToRelative(12f)
                horizontalLineToRelative(3f); verticalLineTo(7f); horizontalLineToRelative(5f); verticalLineTo(4f); close()
                moveTo(21.5f, 9f); horizontalLineToRelative(-9f); verticalLineToRelative(3f); horizontalLineToRelative(3f)
                verticalLineToRelative(7f); horizontalLineToRelative(3f); verticalLineToRelative(-7f); horizontalLineToRelative(3f); close()
            }
        }
    }

    val SwapHoriz: ImageVector by lazy {
        icon("SwapHoriz") {
            path(fill = FillBlack) {
                moveTo(6.99f, 11f); lineTo(3f, 15f); lineToRelative(3.99f, 4f); verticalLineToRelative(-3f)
                horizontalLineTo(14f); verticalLineToRelative(-2f); horizontalLineTo(6.99f); close()
                moveTo(21f, 9f); lineToRelative(-3.99f, -4f); verticalLineToRelative(3f); horizontalLineTo(10f)
                verticalLineToRelative(2f); horizontalLineToRelative(7.01f); verticalLineToRelative(3f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        icon("Visibility") {
            addPath(
                pathData = addPathNodes(
                    "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5s5,2.24 5,5s-2.24,5 -5,5zm0,-8c-1.66,0 -3,1.34 -3,3s1.34,3 3,3s3,-1.34 3,-3s-1.34,-3 -3,-3z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Fullscreen: ImageVector by lazy {
        icon("Fullscreen") {
            path(fill = FillBlack) {
                moveTo(7f, 14f); horizontalLineTo(5f); verticalLineToRelative(5f); horizontalLineToRelative(5f)
                verticalLineToRelative(-2f); horizontalLineTo(7f); verticalLineToRelative(-3f); close()
                moveTo(5f, 10f); horizontalLineToRelative(2f); verticalLineTo(7f); horizontalLineToRelative(3f)
                verticalLineTo(5f); horizontalLineTo(5f); verticalLineToRelative(5f); close()
                moveTo(17f, 17f); horizontalLineToRelative(-3f); verticalLineToRelative(2f); horizontalLineToRelative(5f)
                verticalLineToRelative(-5f); horizontalLineToRelative(-2f); verticalLineToRelative(3f); close()
                moveTo(14f, 5f); verticalLineToRelative(2f); horizontalLineToRelative(3f); verticalLineToRelative(3f)
                horizontalLineToRelative(2f); verticalLineTo(5f); horizontalLineToRelative(-5f); close()
            }
        }
    }

    val FullscreenExit: ImageVector by lazy {
        icon("FullscreenExit") {
            path(fill = FillBlack) {
                moveTo(5f, 16f); horizontalLineToRelative(3f); verticalLineToRelative(3f); horizontalLineToRelative(2f)
                verticalLineToRelative(-5f); horizontalLineTo(5f); verticalLineToRelative(2f); close()
                moveTo(8f, 8f); horizontalLineTo(5f); verticalLineToRelative(2f); horizontalLineToRelative(5f)
                verticalLineTo(5f); horizontalLineTo(8f); verticalLineToRelative(3f); close()
                moveTo(14f, 19f); horizontalLineToRelative(2f); verticalLineToRelative(-3f); horizontalLineToRelative(3f)
                verticalLineToRelative(-2f); horizontalLineToRelative(-5f); verticalLineToRelative(5f); close()
                moveTo(16f, 8f); verticalLineTo(5f); horizontalLineToRelative(-2f); verticalLineToRelative(5f)
                horizontalLineToRelative(5f); verticalLineTo(8f); horizontalLineToRelative(-3f); close()
            }
        }
    }

    val Brightness: ImageVector by lazy {
        icon("Brightness") {
            addPath(
                pathData = addPathNodes(
                    "M20,8.69V4h-4.69L12,0.69 8.69,4H4v4.69L0.69,12 4,15.31V20h4.69L12,23.31 15.31,20H20v-4.69L23.31,12 20,8.69zM12,18c-3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6 6,2.69 6,6 -2.69,6 -6,6zm0,-10c-2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4 -1.79,-4 -4,-4z",
                ),
                fill = FillBlack,
            )
        }
    }

    val AutoAwesome: ImageVector by lazy {
        icon("AutoAwesome") {
            addPath(
                pathData = addPathNodes(
                    "M19,9l1.25,-2.75L23,5l-2.75,-1.25L19,1l-1.25,2.75L15,5l2.75,1.25L19,9zm-7.5,0.5L9,4 6.5,9.5 1,12l5.5,2.5L9,20l2.5,-5.5L17,12l-5.5,-2.5zM19,15l-1.25,2.75L15,19l2.75,1.25L19,23l1.25,-2.75L23,19l-2.75,-1.25L19,15z",
                ),
                fill = FillBlack,
            )
        }
    }

    val Vibration: ImageVector by lazy {
        icon("Vibration") {
            path(fill = FillBlack) {
                moveTo(0f, 15f); horizontalLineToRelative(2f); verticalLineTo(9f); horizontalLineTo(0f); verticalLineToRelative(6f); close()
                moveTo(3f, 17f); horizontalLineToRelative(2f); verticalLineTo(7f); horizontalLineTo(3f); verticalLineToRelative(10f); close()
                moveTo(22f, 9f); verticalLineToRelative(6f); horizontalLineToRelative(2f); verticalLineTo(9f); horizontalLineToRelative(-2f); close()
                moveTo(19f, 17f); horizontalLineToRelative(2f); verticalLineTo(7f); horizontalLineToRelative(-2f); verticalLineToRelative(10f); close()
                moveTo(16.5f, 3f); horizontalLineToRelative(-9f); curveTo(6.67f, 3f, 6f, 3.67f, 6f, 4.5f)
                verticalLineToRelative(15f); curveToRelative(0f, 0.83f, 0.67f, 1.5f, 1.5f, 1.5f); horizontalLineToRelative(9f)
                curveToRelative(0.83f, 0f, 1.5f, -0.67f, 1.5f, -1.5f); verticalLineToRelative(-15f)
                curveToRelative(0f, -0.83f, -0.67f, -1.5f, -1.5f, -1.5f); close()
                moveTo(16f, 19f); horizontalLineTo(8f); verticalLineTo(5f); horizontalLineToRelative(8f); verticalLineToRelative(14f); close()
            }
        }
    }
}
