package ru.portfolio.app.ui.nav

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList

sealed interface Route {
    data object Home : Route
    data object Assets : Route
    data object Calendar : Route
    data object Analytics : Route
    data object More : Route
    data class Instrument(val id: Long) : Route
    data object Journal : Route
    data object Goal : Route
    data object Import : Route
    data object Portfolios : Route
    data object Settings : Route
    data object AddOperation : Route
}

/** Вкладки нижней панели в порядке отображения. */
val mainTabs: List<Pair<Route, String>> = listOf(
    Route.Home to "Главная",
    Route.Analytics to "Аналитика",
    Route.Calendar to "Календарь",
    Route.Assets to "Портфель",
    Route.More to "Профиль",
)

val Route.isTopLevel: Boolean
    get() = when (this) {
        Route.Home, Route.Assets, Route.Calendar, Route.Analytics, Route.More -> true
        else -> false
    }

val Route.title: String
    get() = when (this) {
        Route.Home -> "Главная"
        Route.Assets -> "Портфель"
        Route.Calendar -> "Календарь"
        Route.Analytics -> "Аналитика"
        Route.More -> "Профиль"
        is Route.Instrument -> "Инструмент"
        Route.Journal -> "Журнал операций"
        Route.Goal -> "Цель"
        Route.Import -> "Импорт"
        Route.Portfolios -> "Портфели"
        Route.Settings -> "Настройки"
        Route.AddOperation -> "Новая операция"
    }

private const val INSTRUMENT_PREFIX = "instrument:"

fun Route.encode(): String = when (this) {
    Route.Home -> "home"
    Route.Assets -> "assets"
    Route.Calendar -> "calendar"
    Route.Analytics -> "analytics"
    Route.More -> "more"
    is Route.Instrument -> "$INSTRUMENT_PREFIX$id"
    Route.Journal -> "journal"
    Route.Goal -> "goal"
    Route.Import -> "import"
    Route.Portfolios -> "portfolios"
    Route.Settings -> "settings"
    Route.AddOperation -> "add_operation"
}

fun decodeRoute(raw: String): Route {
    if (raw.startsWith(INSTRUMENT_PREFIX)) {
        val id = raw.removePrefix(INSTRUMENT_PREFIX).toLongOrNull() ?: return Route.Home
        return Route.Instrument(id)
    }
    return when (raw) {
        "assets" -> Route.Assets
        "calendar" -> Route.Calendar
        "analytics" -> Route.Analytics
        "more" -> Route.More
        "journal" -> Route.Journal
        "goal" -> Route.Goal
        "import" -> Route.Import
        "portfolios" -> Route.Portfolios
        "settings" -> Route.Settings
        "add_operation" -> Route.AddOperation
        else -> Route.Home
    }
}

/** Saver для back stack: список строк переживает пересоздание активити и процесса. */
val RouteStackSaver: Saver<SnapshotStateList<Route>, Any> =
    listSaver<SnapshotStateList<Route>, String>(
        save = { stack -> stack.map { route -> route.encode() } },
        restore = { saved ->
            val routes = saved.map { s -> decodeRoute(s) }
            (if (routes.isEmpty()) listOf<Route>(Route.Home) else routes).toMutableStateList()
        },
    )
