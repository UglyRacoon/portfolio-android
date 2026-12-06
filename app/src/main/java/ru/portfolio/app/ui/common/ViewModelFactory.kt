package ru.portfolio.app.ui.common

/*
 * Допущения, не подтверждённые контекстом (при расхождении правятся точечно):
 *  - ru.portfolio.app.data.db.AppDatabase (используется только в InstrumentViewModel);
 *  - формат процентов: formatPercent принимает "проценты" (5.3 = 5,3 %), как поля *Pct;
 *  - поля сущностей/моделей: InstrumentEntity(secid,name,isin,board,currency,lotSize,faceValue,couponValue,maturityDate,assetClass),
 *    QuoteEntity(price,yieldPct,accruedInterest), DividendEntity/BondPaymentEntity(date,amount[,type]),
 *    Operation(date,type,qty,price,amountMinor), PayoutEvent(date,secid,type,netMinor),
 *    элемент history(date), элемент indexSeries(date,close);
 *  - ChartSeries(label, values: List<Double>), BarItem(label, value: Double);
 *  - GoalParams(kind,startMinor,targetMinor,targetDate: LocalDate?,monthlyContribMinor,contribGrowthPct,returnPct,inflationPct,reinvest),
 *    результат project(): scenarios, yearsToTarget, requiredContribMinor;
 *  - DenseRow(title, subtitle?, onClick?, trailing), PortfolioCard { }, MetricBlock(label, value), StaleBadge(),
 *    StatusTone.Positive / StatusTone.Neutral, EmptyState(title, message).
 */

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.portfolio.app.ui.components.EmptyState
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatPercent
import ru.portfolio.app.ui.theme.portfolio
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

class ViewModelFactory(private val producer: () -> ViewModel) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = producer() as T
}

@Composable
inline fun <reified VM : ViewModel> rememberViewModel(key: String? = null, noinline producer: () -> VM): VM =
    viewModel<VM>(key = key, factory = ViewModelFactory(producer))

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Error(val message: String) : Load<Nothing>
    data class Data<out T>(val value: T) : Load<T>
}

suspend fun <T> loadCatching(block: suspend () -> T): Load<T> = try {
    Load.Data(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Load.Error(e.message ?: "Неизвестная ошибка")
}

@Composable
fun <T> LoadBox(
    load: Load<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    content: @Composable (T) -> Unit,
) {
    when (load) {
        is Load.Loading -> Box(modifier, Alignment.Center) { CircularProgressIndicator() }
        is Load.Error -> Column(
            modifier.padding(24.dp),
            Arrangement.Center,
            Alignment.CenterHorizontally,
        ) {
            EmptyState("Не удалось загрузить данные", description = load.message)
            TextButton(onClick = onRetry) { Text("Повторить") }
        }
        is Load.Data -> Box(modifier) { content(load.value) }
    }
}

@Composable
fun SignedText(
    text: String,
    value: Double,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
) {
    val p = MaterialTheme.portfolio
    val color = when {
        value > 0.0 -> p.gain
        value < 0.0 -> p.loss
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(text, modifier, color = color, style = style)
}

fun signedMoney(minor: Long): String = (if (minor > 0) "+" else "") + formatMoney(minor)
fun signedPct(pct: Double): String = (if (pct > 0) "+" else "") + formatPercent(pct)

private val RU: Locale = Locale.forLanguageTag("ru")

fun monthShort(ym: YearMonth): String = ym.month.getDisplayName(JTextStyle.SHORT, RU).trimEnd('.')
fun monthTitle(ym: YearMonth): String =
    ym.month.getDisplayName(JTextStyle.FULL_STANDALONE, RU).replaceFirstChar { it.uppercase() } + " " + ym.year

private fun ymd(v: Long): LocalDate? =
    runCatching { LocalDate.of((v / 10000).toInt(), (v / 100 % 100).toInt(), (v % 100).toInt()) }.getOrNull()

/** Дата из LocalDate / Int yyyyMMdd / Long (yyyyMMdd или epochDay) / ISO-строки. */
fun dateOf(v: Any?): LocalDate? = when (v) {
    is LocalDate -> v
    is Int -> ymd(v.toLong())
    is Long -> if (v > 10_000_000L) ymd(v) else LocalDate.ofEpochDay(v)
    is String -> runCatching { LocalDate.parse(v) }.getOrNull()
    else -> null
}

/** Дата из epoch day (формат дат ISS, импорта и истории цен). */
fun epochDate(v: Int?): LocalDate? = v?.let { LocalDate.ofEpochDay(it.toLong()) }

fun dateInt(d: LocalDate): Int = d.year * 10000 + d.monthValue * 100 + d.dayOfMonth

fun numOrNull(v: Any?): Double? = (v as? Number)?.toDouble()?.takeIf { !it.isNaN() }
fun numOf(v: Any?): Double = numOrNull(v) ?: 0.0

fun anyText(v: Any?): String = when (v) {
    null -> "—"
    is BigDecimal -> v.stripTrailingZeros().toPlainString()
    is Double -> if (v.isNaN()) "—" else BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
    is LocalDate -> formatDate(v)
    is String -> v.ifBlank { "—" }
    else -> v.toString()
}

/** Long — копейки; BigDecimal/Double — рубли. */
fun moneyOf(v: Any?): String = when (v) {
    is Long -> formatMoney(v)
    is BigDecimal -> formatMoney(v)
    is Number -> formatMoney(BigDecimal.valueOf(v.toDouble()))
    else -> "—"
}

fun classLabel(raw: String): String = when (raw.uppercase()) {
    "STOCK", "SHARE", "EQUITY" -> "Акции"
    "BOND" -> "Облигации"
    "BOND_OFZ" -> "ОФЗ"
    "BOND_CORP" -> "Корп. облигации"
    "FUND", "ETF", "PIF" -> "Фонды"
    "CURRENCY", "CASH" -> "Валюта"
    "METAL" -> "Металлы"
    "INDEX" -> "Индекс"
    "OTHER" -> "Прочее"
    else -> raw
}

fun kindLabel(raw: String): String {
    val u = raw.uppercase()
    return when {
        "DIV" in u -> "Дивиденд"
        "COUPON" in u -> "Купон"
        "REDEMP" in u || "MATUR" in u -> "Погашение"
        "AMORT" in u -> "Амортизация"
        else -> raw
    }
}
