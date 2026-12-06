<p align="center">
  <img src="docs/screenshots/home.png" width="240" alt="Главная">
  <img src="docs/screenshots/analytics-overview.png" width="240" alt="Аналитика">
  <img src="docs/screenshots/calendar.png" width="240" alt="Календарь">
</p>

<h1 align="center">Портфель</h1>

<p align="center">
  Android-приложение для учёта инвестиционного портфеля на Московской бирже:<br>
  акции, ОФЗ и корпоративные облигации, фонды, валюта и кэш.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white" alt="Compose">
  <img src="https://img.shields.io/badge/minSdk-26-3D7EDB" alt="minSdk 26">
  <img src="https://img.shields.io/badge/данные-MOEX%20ISS-17A673" alt="MOEX ISS">
  <img src="https://img.shields.io/badge/offline--first-local%20only-15161A" alt="offline-first">
</p>

---

## Что внутри

- **Портфель целиком.** Стоимость, вложенные средства, свободный кэш, НКД, прибыль и дневное изменение — в одной сводке.
- **Доходность.** XIRR, TWR, сравнение с IMOEX, разбивка прибыли по позициям и классам активов.
- **Пассивный доход.** Дивиденды и купоны: факт, прогноз, календарь выплат и доходность на вложенный капитал.
- **Облигации.** НКД, амортизации, погашения, YTM и грязная/чистая цена.
- **Импорт отчётов.** XLSX СберИнвестиций, HTML СберИнвестиций, PDF Т-Банка, CSV Snowball Income.
- **Онлайн-котировки.** MOEX ISS без API-ключа; SmartLab — как запасной источник.
- **Offline-first.** Все операции, отчёты и настройки хранятся только на устройстве.
- **Темы.** Светлая и тёмная, системная или принудительная.

## Экраны

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="220"><br><sub>Главная</sub></td>
    <td align="center"><img src="docs/screenshots/analytics-overview.png" width="220"><br><sub>Аналитика</sub></td>
    <td align="center"><img src="docs/screenshots/analytics-dividends.png" width="220"><br><sub>Дивиденды</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/analytics-allocation.png" width="220"><br><sub>Диверсификация</sub></td>
    <td align="center"><img src="docs/screenshots/calendar.png" width="220"><br><sub>Календарь</sub></td>
    <td align="center"><img src="docs/screenshots/portfolio.png" width="220"><br><sub>Портфель</sub></td>
  </tr>
</table>

<p align="center"><sub>На скриншотах — синтетические данные из <a href="sample/snowball-sample.csv">sample/snowball-sample.csv</a>.</sub></p>

## Как считаются деньги

Деньги хранятся в минорных единицах (`Long`), проценты — в процентах (`3.42`), доли и ставки — в долях (`0.0342`). Это убирает накопление ошибок округления в длинных цепочках операций.

- **Сделки** — FIFO-леджер с учётом комиссий, НКД, амортизаций и корпоративных действий.
- **Денежный поток** — отдельный кэш-леджер; пополнения и выводы не считаются прибылью.
- **XIRR** — Ньютон + бисекция по сетке `ln(1+r)`, ACT/365; результат помечается ненадёжным на коротком периоде.
- **TWR** — дневная цепочка с внешними потоками.
- **Облигации** — НКД по купонному периоду, амортизация по графику, YTM по грязной цене.
- **Налоги** — ставка и прогрессия из настроек; дивиденды и купоны считаются отдельно.

## Стек

| Слой | Технологии |
|---|---|
| UI | Kotlin, Jetpack Compose, Material 3, Canvas-графики |
| Данные | Room 2.6.1 + KSP, kotlinx-serialization, OkHttp |
| Архитектура | MVVM, StateFlow, репозитории, offline-first |
| Сеть | MOEX ISS API, ЦБ РФ, SmartLab (fallback) |
| Сборка | AGP 8.7.3, Gradle 8.11.1, JDK 17/21, minSdk 26, targetSdk 35 |

## Сборка

Нужны Android SDK 35 и JDK 17+.

```bash
git clone https://github.com/UglyRacoon/portfolio-android.git
cd portfolio-android
export ANDROID_HOME="$HOME/Android/Sdk"   # путь к вашему SDK
./gradlew :app:assembleDebug
```

APK появится в `app/build/outputs/apk/debug/app-debug.apk`.

Или откройте проект в Android Studio и запустите конфигурацию `app`.

### Тесты

```bash
./gradlew :app:testDebugUnitTest
```

Покрыты расчёты XIRR/облигаций и парсеры CSV Snowball / HTML СберИнвестиций. Тестовые файлы — синтетические.

## Импорт

1. Откройте **Профиль → Импорт отчётов**.
2. Выберите файл. Поддерживаются:
   - `.xlsx` — отчёт СберИнвестиций;
   - `.html` — выписка СберИнвестиций;
   - `.pdf` — отчёт Т-Банка;
   - `.csv` — экспорт Snowball Income.
3. Проверьте предпросмотр: новые операции, дубликаты и ошибки.
4. Нажмите **Импортировать**.

Повторная загрузка того же файла не создаёт дубликаты: операции сопоставляются по отпечатку.

## Демо-данные

В репозитории лежит [sample/snowball-sample.csv](sample/snowball-sample.csv) — 45 синтетических операций: пополнения, покупки SBER/GAZP/LKOH/SNGSP, дивиденды и продажи. Его можно импортировать, чтобы посмотреть приложение без реального брокерского отчёта.

Все суммы, даты и количества в демо-файле вымышлены. Реальных счетов, имён, адресов и контактов в репозитории нет.

## Приватность

- Приложение не отправляет портфель на серверы и не требует аккаунта.
- Отчёты брокеров разбираются локально; в сеть уходят только запросы котировок MOEX/ЦБ.
- В репозиторий не входят базы данных, брокерские отчёты, скриншоты реального портфеля, ключи и `local.properties`.
- Скриншоты в README сняты на синтетических данных.

## Ограничения

- Многосекционный XLSX Т-Банка пока не разбирается — поддержан PDF.
- IMOEX и история индекса появляются после синхронизации; без сети сравнение недоступно.
- SmartLab используется только как публичный fallback и может быть недоступен.
- Приложение не является инвестиционной рекомендацией.

## Структура

```
app/src/main/java/ru/portfolio/app/
├── data/        Room, импорт отчётов, сеть, настройки
├── domain/      модели, FIFO/кэш-леджеры, XIRR, TWR, облигации
├── ui/          Compose-экраны, графики, тема
└── work/        фоновая синхронизация

app/src/test/    unit-тесты и синтетические фикстуры
sample/          демонстрационный CSV
docs/screenshots скриншоты для README
```

## Лицензия

MIT. См. [LICENSE](LICENSE).
