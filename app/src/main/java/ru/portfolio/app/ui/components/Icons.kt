package ru.portfolio.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun vector(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

private fun ImageVector.Builder.stroke(vararg paths: String) {
    for (d in paths) {
        addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}

private fun ImageVector.Builder.solid(vararg paths: String) {
    for (d in paths) {
        addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = SolidColor(Color.Black),
        )
    }
}

/** Собственные линейные иконки 24x24, штрих 1.5. Цвет задаётся через tint. */
object AppIcons {
    val Back: ImageVector by lazy {
        vector("Back") { stroke("M19 12H5M11 6l-6 6 6 6") }
    }
    val Plus: ImageVector by lazy {
        vector("Plus") { stroke("M12 5v14M5 12h14") }
    }
    val Search: ImageVector by lazy {
        vector("Search") {
            stroke(
                "M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 1 0 0-13z",
                "M15.5 15.5L20 20",
            )
        }
    }
    val Settings: ImageVector by lazy {
        vector("Settings") {
            stroke(
                "M4 7h9M17 7h3M4 17h3M11 17h9",
                "M15 5a2 2 0 1 0 0 4 2 2 0 1 0 0-4z",
                "M9 15a2 2 0 1 0 0 4 2 2 0 1 0 0-4z",
            )
        }
    }
    val HomeTab: ImageVector by lazy {
        vector("HomeTab") {
            stroke(
                "M4 10.5L12 4l8 6.5",
                "M6 9.5V20h12V9.5",
                "M10 20v-5h4v5",
            )
        }
    }
    val Person: ImageVector by lazy {
        vector("Person") {
            stroke(
                "M12 12a4 4 0 1 0 0-8 4 4 0 1 0 0 8z",
                "M4.5 20c.8-3.5 3.8-5.5 7.5-5.5s6.7 2 7.5 5.5",
            )
        }
    }
    val Wallet: ImageVector by lazy {
        vector("Wallet") {
            stroke(
                "M4 8a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z",
                "M20 12h-4a1.5 1.5 0 0 0 0 3h4",
            )
        }
    }
    val Chart: ImageVector by lazy {
        vector("Chart") { stroke("M4 4v16h16", "M8 14l3-4 3 2 5-6") }
    }
    val Calendar: ImageVector by lazy {
        vector("Calendar") {
            stroke(
                "M5 6h14a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z",
                "M4 10h16",
                "M8 4v4M16 4v4",
            )
        }
    }
    val More: ImageVector by lazy {
        vector("More") {
            solid(
                "M12 4.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 1 0 0-3z",
                "M12 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 1 0 0-3z",
                "M12 16.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 1 0 0-3z",
            )
        }
    }
    val ChevronDown: ImageVector by lazy {
        vector("ChevronDown") { stroke("M6 9l6 6 6-6") }
    }
    val ChevronRight: ImageVector by lazy {
        vector("ChevronRight") { stroke("M9 6l6 6-6 6") }
    }
    val Close: ImageVector by lazy {
        vector("Close") { stroke("M6 6l12 12M18 6L6 18") }
    }
    val Check: ImageVector by lazy {
        vector("Check") { stroke("M5 12.5l4.5 4.5L19 7.5") }
    }
    val Sort: ImageVector by lazy {
        vector("Sort") {
            stroke("M8 19V5M4.5 8.5L8 5l3.5 3.5M16 5v14M12.5 15.5L16 19l3.5-3.5")
        }
    }
    val Import: ImageVector by lazy {
        vector("Import") { stroke("M12 4v11M7.5 10.5L12 15l4.5-4.5M5 19h14") }
    }
    val Refresh: ImageVector by lazy {
        vector("Refresh") { stroke("M19 12a7 7 0 1 1-2.05-4.95", "M19.5 4v4h-4") }
    }
    val Eye: ImageVector by lazy {
        vector("Eye") {
            stroke(
                "M3 12Q7.5 5 12 5T21 12Q16.5 19 12 19T3 12z",
                "M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 1 0 0-5z",
            )
        }
    }
    val EyeOff: ImageVector by lazy {
        vector("EyeOff") {
            stroke(
                "M3 12Q7.5 5 12 5T21 12Q16.5 19 12 19T3 12z",
                "M4 4l16 16",
            )
        }
    }
}
