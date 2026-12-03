# FreeCrack — сайт

Статическая визитка для скачивания приложения: без сборки, зависимостей и фреймворка.

Кнопка скачивания ведёт на постоянный адрес файла:

```
https://github.com/mopidplus-max/freecrack/releases/latest/download/FreeCrack-latest.apk
```

`FreeCrack-latest.apk` — копия apk из последнего релиза. Её создаёт шаг
«Постоянное имя файла» в `.github/workflows/build.yml`, поэтому имя файла
не меняется от версии к версии и ссылка на сайте остаётся рабочей.

## Подключить к Vercel

Ссылка активации:

```
https://vercel.com/new/clone?repository-url=https%3A%2F%2Fgithub.com%2Fmopidplus-max%2Ffreecrack&root-directory=site&project-name=freecrack
```

Она открывает Vercel, подставляет репозиторий и папку `site`, создаёт проект
после входа в аккаунт. Ничего настраивать не нужно: Framework Preset — Other,
Build Command — пусто.

Если Vercel пишет, что репозиторий уже существует, — импорт напрямую:

```
https://vercel.com/new/import?s=https%3A%2F%2Fgithub.com%2Fmopidplus-max%2Ffreecrack
```

и Root Directory `site`.

Если проект уже создан вручную:

1. Vercel → Add New → Project → Import Git Repository.
2. Выбрать `mopidplus-max/freecrack`.
3. Root Directory: `site`.
4. Framework Preset: Other.
5. Deploy.

## Локально

```bash
cd site
python3 -m http.server 8080
```

Открыть `http://localhost:8080`.

## Файлы

- `index.html` — страница;
- `styles.css` — оформление;
- `app.js` — год в подвале;
- `vercel.json` — статический режим и заголовки;
- `favicon.svg` — иконка.

После нового релиза обновить версию и размер в двух местах `index.html`:
в шапке героя и в блоке «Сборка». Ссылка на apk при этом не меняется.
