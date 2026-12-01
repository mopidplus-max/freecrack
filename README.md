# FreeCrack

Клиент под Android: каталог и поиск по четырём сайтам модов, разматывание ссылки
до файла и загрузка с докачкой. Версия 0.2.

## Источники

| сайт | список | файл | как достаём |
|---|---|---|---|
| 5play.info | 30 | **да** | `/download/ID` → `download.php?resolve=1` → JSON `href` → Яндекс.Диск |
| androeed.io | 30 | **да** | `/download?id=X` → `/go?t=<b64>` → `get_file.php` → `.apk` |
| appda.ru | 12 | **да** | `/download/ID` → `mirror.appda.net/...apk` |
| passgame.ru | 20 | **да** | прямые `.apk` на `firsts3.ru` со страницы |

Каталог: игры у всех четырёх, программы — только у 5play (`/programms`) и androeed (`/apps`).
У appda и passgame софта нет, парсер возвращает пустой список.

Проверяется живьём: `python3 tools/verify.py`. Ожидаемо `4/4`.

5mod убран: финальный хост `modsfire.com` под cloudflare и отдаёт файл только скриптом,
а часть файлов вообще закрыта за «premium». Держать в приложении источник, который
работает через раз, — хуже, чем не держать.

## Две ловушки, на которых всё ломалось

1. **Range-запрос убивает html.** Часть сайтов отвечает `206` даже на страницу, и тело
   режется до одного байта. `Resolver.probe()` сначала смотрит `Content-Type`, и только
   если это текст — читает тело.
2. **Яндекс.Диск отдаёт 403 на чужой Referer.** На `403` резолвер повторяет запрос без
   `Referer` — и файл отдаётся.

## Функции

**Каталог**
- «Игры» и «Программы» без поиска — листается бесконечно
- страницы со всех сайтов перемешиваются, а не идут блоками
- фильтр источников, общий с поиском

**Поиск**
- веер по четырём сайтам параллельно, кто не ответил за 15 с — выпадает
- чипы источников: отключить сайт одним тапом
- вставка ссылки из буфера — сразу открывает страницу, без поиска
- перехват ссылок из браузера (`5play.info`, `androeed.io`, `appda.ru`, `passgame.ru`)

**Страница приложения**
- варианты загрузки списком (у passgame — по файлу на каждый мод)
- размер, версия, бейдж MOD

**Загрузки**
- очередь до двух параллельно, пауза, продолжение, отмена
- докачка через `Range`: переживает обрыв и убийство процесса
- прогресс, скорость, foreground-сервис с уведомлением
- отдельное уведомление «готово» с переходом в приложение
- «убрать завершённые»

**Установка**
- проверка архива перед установкой: пакет, версия, `minSdk`, размер, split
- `PackageInstaller`-сессия (сразу готова под xapk/apks)
- онбординг разрешения «неизвестные источники»

## Структура

```
app/src/main/java/io/freecrack/
├── core/
│   ├── Http.kt             OkHttp + cookies + импорт cookies из WebView
│   ├── Models.kt           Site, AppCard, Variant, AppPage, FileTarget
├── net/
│   ├── SiteParsers.kt      интерфейс SiteParser + четыре реализации
│   ├── Resolver.kt         хопы: XFS-форма, JSON href, meta refresh, .apk
│   ├── WebViewResolver.kt  fallback: cloudflare и кнопки, нарисованные скриптом
├── download/
│   ├── Downloader.kt       стрим на диск, докачка
│   ├── Downloads.kt        очередь (StateFlow), пауза/резюм
│   ├── DownloadService.kt  foreground + прогресс
│   ├── Notifier.kt         «скачано»
├── install/
│   ├── ApkInspector.kt     разбор архива до установки
│   └── ApkInstaller.kt     PackageInstaller-сессия
└── ui/
    ├── MainActivity.kt     Compose M3
    ├── MainViewModel.kt    веер, фильтры, страница
    └── Theme.kt            тёмная схема, акцент #00E5A0
```

## Сборка

### Локально

Открыть папку `freecrack` в Android Studio (Ladybug+), `minSdk 26`, JDK 17.

### GitHub Actions

`.github/workflows/build.yml` собирает `debug` apk на каждый push и на каждый тег `v*`.
Тег дополнительно прикрепляет apk к релизу.

```bash
git init && git add . && git commit -m "freecrack"
git remote add origin git@github.com:<ты>/freecrack.git
git push -u origin main

git tag v0.1 && git push origin v0.1   # соберёт и повесит apk на релиз
```

Забрать apk из обычного прогона: вкладка **Actions** → нужный run → **Artifacts** → `FreeCrack-debug`.

Wrapper в репозиторий не кладётся: CI ставит gradle 8.9 сам через `gradle/actions/setup-gradle`.

## Что дальше

- проверка обновлений: сравнение `versionCode` установленного с версией на сайте
- watchlist + WorkManager раз в сутки
- split-установка xapk/apks (`session.openWrite` на каждый apk)
- сравнение сборок одной игры между сайтами: где свежее, где меньше весит
