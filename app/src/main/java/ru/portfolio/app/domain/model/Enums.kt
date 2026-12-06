package ru.portfolio.app.domain.model

enum class OperationType(
    val label: String,
    val dayOrder: Int,
    val isExternalFlow: Boolean = false,
    val isIncome: Boolean = false,
    val isTrade: Boolean = false
) {
    DEPOSIT("Пополнение", 0, isExternalFlow = true),
    TRANSFER_IN("Перевод (приход)", 0),
    FX_EXCHANGE("Обмен валюты", 1),
    BUY("Покупка", 2, isTrade = true),
    SELL("Продажа", 3, isTrade = true),
    DIVIDEND("Дивиденд", 4, isIncome = true),
    COUPON("Купон", 4, isIncome = true),
    INTEREST("Проценты на остаток", 4, isIncome = true),
    AMORTIZATION("Амортизация", 4),
    REDEMPTION("Погашение", 4),
    WRITE_OFF("Списание", 5),
    FEE("Комиссия", 6),
    TAX("Налог", 6),
    TRANSFER_OUT("Перевод (расход)", 7),
    WITHDRAW("Вывод", 7, isExternalFlow = true);

    val isPayout: Boolean
        get() = this == DIVIDEND || this == COUPON || this == AMORTIZATION ||
            this == REDEMPTION || this == INTEREST

    val changesQuantity: Boolean
        get() = this == BUY || this == SELL || this == REDEMPTION || this == WRITE_OFF ||
            this == TRANSFER_IN || this == TRANSFER_OUT
}

enum class AssetClass(val label: String, val isBond: Boolean = false) {
    STOCK("Акции"),
    BOND_OFZ("ОФЗ", true),
    BOND_CORP("Корпоративные облигации", true),
    FUND("Фонды"),
    CURRENCY("Валюта"),
    INDEX("Индекс"),
    OTHER("Прочее");

    val showInPortfolio: Boolean get() = this != INDEX
}

enum class AccountKind(val label: String) {
    BROKER("Брокерский"),
    IIS("ИИС")
}

enum class Broker(val label: String) {
    TINKOFF("Тинькофф Инвестиции"),
    SBER("СберИнвестиции"),
    OTHER("Другой")
}

enum class OperationSource { MANUAL, IMPORT }

enum class DividendStatus { PAID, ANNOUNCED }

enum class DividendSource { ISS, SMARTLAB, MANUAL }

enum class BondPaymentKind(val label: String) {
    COUPON("Купон"),
    AMORT("Амортизация"),
    MATURITY("Погашение"),
    OFFER("Оферта")
}

enum class CorporateActionType(val label: String) {
    SPLIT("Сплит"),
    BONUS("Бонусная эмиссия"),
    ISIN_SWAP("Смена ISIN")
}

enum class GoalTargetType(val label: String) {
    CAPITAL("Капитал"),
    MONTHLY_INCOME("Доход в месяц")
}

enum class FxSource { CBR, MOEX }

enum class ThemeMode(val label: String) {
    SYSTEM("Системная"),
    LIGHT("Светлая"),
    DARK("Тёмная")
}

inline fun <reified T : Enum<T>> String?.toEnumOrNull(): T? {
    if (this == null) return null
    return enumValues<T>().firstOrNull { it.name == this }
}
