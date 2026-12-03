# FreeCrack — сайт

Статический лендинг: без сборки, зависимостей и фреймворка.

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
- `app.js` — год и копирование ссылки;
- `vercel.json` — статический режим и заголовки;
- `favicon.svg` — иконка.

После нового релиза обновить версию и размер в блоке «Сборка» в `index.html`.
Кнопка скачивания уже ведёт на `releases/latest`.
