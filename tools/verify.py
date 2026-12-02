#!/usr/bin/env python3
"""
Эталонная реализация того, что делает Kotlin-код в app/src/main/java/io/freecrack.

Задача: проверить на живых сайтах, что парсинг списка, парсинг страницы и
разматывание ссылки до файла работают. Если поправил селекторы тут — перенеси в Kotlin.

    python3 tools/verify.py
"""
import json
import re
import sys
from urllib.parse import urljoin, unquote, quote

import requests
from bs4 import BeautifulSoup

UA = ("Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")

S = requests.Session()
S.headers.update({
    "User-Agent": UA,
    "Accept-Language": "ru-RU,ru;q=0.9,en;q=0.8",
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
})

APK_RE = re.compile(r".*\.(apk|xapk|apks|apkm)(\?.*)?$", re.I)


def soup(url, referer=None):
    h = {"Referer": referer} if referer else {}
    r = S.get(url, headers=h, timeout=25)
    r.raise_for_status()
    return BeautifulSoup(r.text, "lxml"), r.url


def absu(base, href):
    return urljoin(base, href.strip())


# ------------------------------------------------------------------ списки

def list_5play(cat="games"):
    doc, base = soup(f"https://5play.info/{cat}")
    out = []
    for el in doc.select("div.entry.entry-app div.item"):
        a = el.select_one("h2.title a.item-link")
        if not a:
            continue
        info = [s.get_text(strip=True) for s in el.select("ul.entry-app-info li span.truncate")]
        img = el.select_one("figure.img img")
        out.append({
            "title": a.get_text(strip=True),
            "url": absu(base, a["href"]),
            "icon": absu(base, img.get("data-src") or img.get("src")) if img else None,
            "version": info[-1] if info else None,
            "mod": el.select_one("span.post__modpaid") is not None,
        })
    return out


def list_androeed():
    doc, _ = soup("https://androeed.io/games")
    for tag in doc.select('script[type="application/ld+json"]'):
        try:
            data = json.loads(tag.string or "")
        except Exception:
            continue
        if isinstance(data, dict) and data.get("@type") == "ItemList":
            return [{
                "title": i["item"]["name"],
                "url": i["item"]["url"],
                "icon": i["item"].get("image"),
                "version": i["item"].get("softwareVersion"),
                "size": i["item"].get("fileSize"),
            } for i in data["itemListElement"]]
    return []


def list_pdalife():
    # каталог отдаёт всё разом, без страниц
    doc, base = soup("https://pdalife.to/android/igry/")
    out = []
    for el in doc.select("li.slim-app__item"):
        a = el.select_one("a.slim-app__link[href]")
        if not a:
            continue
        t = el.select_one(".slim-app__title-inner")
        img = el.select_one("img.slim-app__picture")
        out.append({
            "title": (t.get_text(strip=True) if t else (a.get("title") or "").strip()),
            "url": absu(base, a["href"]),
            "icon": absu(base, img.get("data-src") or img.get("src")) if img else None,
        })
    return out


def list_passgame():
    doc, base = soup("https://passgame.ru/games/")
    out = []
    for a in doc.select("a.post-card[href]"):
        t = a.select_one(".post-card__title span[itemprop=headline]") or a.select_one(".post-card__title")
        if not t:
            continue
        img = a.select_one(".post-card__thumbnail img") or a.select_one("img")
        ver = a.select_one(".game_version span:not(.game_info_item_title)")
        out.append({
            "title": t.get_text(strip=True),
            "url": absu(base, a["href"]),
            "icon": absu(base, img.get("data-src") or img.get("src")) if img else None,
            "version": ver.get_text(strip=True) if ver else None,
        })
    return out




# ------------------------------------------------------------------ страницы

def variants_5play(url):
    doc, base = soup(url)
    return [{
        "label": a.get_text(strip=True) or "Скачать",
        "url": absu(base, a["href"]),
        "kind": "JSON_HREF",
    } for a in doc.select("a[href*='files.5play.info/download/']")]


def variants_androeed(url):
    doc, base = soup(url)
    a = (doc.select_one("a.download_button.download_start[href*='/download']")
         or doc.select_one("a[href*='/download?id=']"))
    if not a:
        return []
    return [{"label": a.get_text(strip=True), "url": absu(base, a["href"]), "kind": "HTML_HOP"}]


def variants_pdalife(url):
    doc, base = soup(url)
    out = []
    # кнопки BooVPN-рекламы ведут на другой домен, поэтому только /dwn/
    for a in doc.select("a.game-versions__downloads-button[href^='/dwn/']"):
        li = a.parent
        mod = li.select_one(".game-versions__downloads-mod") if li else None
        size = li.select_one(".game-versions__downloads-size") if li else None
        label = " · ".join(x for x in [
            mod.get_text(strip=True) if mod else "Оригинал",
            size.get_text(strip=True) if size else None,
        ] if x)
        out.append({"label": label, "url": absu(base, a["href"]), "kind": "HTML_HOP"})
    return out


def variants_passgame(url):
    doc, base = soup(url)
    out = []
    for a in doc.select("a[href]"):
        href = a["href"]
        if href.startswith("//"):
            href = "https:" + href
        href = absu(base, href)
        if APK_RE.match(href):
            out.append({"label": unquote(href.rsplit("/", 1)[-1].split("?")[0]),
                        "url": href, "kind": "DIRECT"})
    return out




# ------------------------------------------------------------------ резолвер

def probe(url, referer=None, _retry=True):
    h = {"Accept": "*/*"}
    if referer:
        h["Referer"] = referer
    # Range не отправляем: часть сайтов отдаёт 206 на html и текст обрезается до байта.
    r = S.get(url, headers=h, timeout=30, stream=True)
    ctype = r.headers.get("Content-Type", "")
    is_html = "html" in ctype or "json" in ctype or not ctype
    body = r.text if is_html else ""
    size = None
    if r.headers.get("Content-Length"):
        try:
            size = int(r.headers["Content-Length"])
        except ValueError:
            size = None
    cr = r.headers.get("Content-Range")
    if cr and "/" in cr:
        tail = cr.rsplit("/", 1)[-1]
        size = int(tail) if tail.isdigit() else size
    info = {
        "url": r.url, "code": r.status_code, "type": ctype,
        "size": size, "disposition": r.headers.get("Content-Disposition"),
        "body": body, "is_html": is_html,
    }
    r.close()

    # CDN вроде Яндекс.Диска отбивают запросы с чужим Referer
    if info["code"] == 403 and referer and _retry:
        return probe(url, None, _retry=False)
    return info


def find_direct(doc, page_url=""):
    # 1) явная кнопка «скачать» — у 5wip-file реальная ссылка лежит в a.download,
    #    просто показана после таймера
    a = doc.select_one("a.download[href]")
    if a and a["href"].startswith("http"):
        return a["href"]

    # 2) pdalife: на /dwn/<hash>.html кнопка — это "#/download/имя.apk".
    #    Собираем обычный адрес, но только на самом pdalife: у хостинга
    #    такая же разметка и ведёт в никуда.
    if "pdalife.to" in page_url:
        a = doc.select_one("a[href^='#/download/']")
        if a:
            return a["href"][1:]

    best = None
    for a in doc.select("a[href]"):
        href = a.get("href", "")
        if href.startswith("#"):
            continue  # якорь, а не файл
        if APK_RE.match(href):
            return href
        if ("dl.cgi" in href or "modsfire" in href) and best is None:
            best = href
    if best:
        return best
    # androeed: подписанный редирект /go?t=...
    a = doc.select_one("a[href*='/go?t=']")
    return a["href"] if a else None


CF_MARKERS = ("Just a moment", "cf_chl", "Enable JavaScript and cookies")


class NeedsWebView(RuntimeError):
    """Сайт защищён так, что без браузера не пройти. В приложении это делает WebView."""


def is_cloudflare(p):
    if p["code"] in (403, 503):
        return any(m in p["body"] for m in CF_MARKERS)
    return any(m in p["body"] for m in CF_MARKERS)


def resolve(variant, verbose=True):
    url, referer = variant["url"], variant.get("referer")
    seen = set()

    for hop in range(10):
        if url in seen:
            raise RuntimeError(f"цикл на {url}")
        seen.add(url)

        if APK_RE.match(url):
            p = probe(url, referer)
            return p

        p = probe(url, referer)
        if verbose:
            print(f"    hop{hop}: {p['code']} {p['type'][:28]:28} {p['url'][:90]}")
        if is_cloudflare(p):
            raise NeedsWebView(f"cloudflare challenge на {p['url']}")
        # pdalife/mobdisc: Turnstile, кнопке ссылку подставляет скрипт
        if "data-turnstile-sitekey" in p["body"] or "js-dwn-btn" in p["body"]:
            raise NeedsWebView(f"Turnstile на {p['url']}")
        if not p["is_html"]:
            return p

        body = p["body"]
        doc = BeautifulSoup(body, "lxml")

        m = re.search(r"""RESOLVE_URL\s*=\s*["']([^"']+)["']""", body)
        if m:
            url, referer = urljoin(p["url"], m.group(1)), p["url"]
            continue

        m = re.search(r'"href"\s*:\s*"([^"]+)"', body)
        if m:
            url, referer = m.group(1).replace("\\/", "/"), p["url"]
            continue

        form = doc.select_one("form:has(input[name=op])")
        if form:
            fields = {i.get("name"): i.get("value", "") for i in form.select("input[name]")}
            if fields.get("op", "").startswith("download"):
                action = absu(p["url"], form.get("action") or "")
                r = S.post(action, data=fields, headers={"Referer": p["url"]}, timeout=30)
                link = find_direct(BeautifulSoup(r.text, "lxml"), p["url"])
                if not link:
                    raise RuntimeError("XFS не отдал ссылку")
                url, referer = link, p["url"]
                continue

        meta = doc.select_one("meta[http-equiv=refresh]")
        if meta and "url=" in (meta.get("content") or ""):
            url, referer = urljoin(p["url"], meta["content"].split("url=", 1)[1]), p["url"]
            continue

        link = find_direct(doc, p["url"])
        if link:
            url, referer = urljoin(p["url"], link), p["url"]
            continue

        raise RuntimeError(f"не нашёл файл на {p['url']}")

    raise RuntimeError("слишком длинная цепочка")


def filename_of(p):
    d = p.get("disposition") or ""
    m = re.search(r"filename\*\s*=\s*UTF-8''([^;]+)", d, re.I)
    if m:
        return unquote(m.group(1))
    m = re.search(r'filename\s*=\s*"([^"]+)"', d, re.I)
    if m:
        return m.group(1)
    return unquote(p["url"].rsplit("/", 1)[-1].split("?")[0]) or "download.apk"


# ------------------------------------------------------------------ main

def mb(n):
    return f"{n / (1 << 20):.1f} МБ" if n else "?"


def main():
    sites = [
        ("5play", list_5play, variants_5play),
        ("androeed", list_androeed, variants_androeed),
        ("pdalife", list_pdalife, variants_pdalife),
        ("passgame", list_passgame, variants_passgame),
    ]

    ok = 0
    for name, list_fn, var_fn in sites:
        print(f"\n=== {name}")
        try:
            cards = list_fn()
        except Exception as e:
            print(f"  список упал: {e}")
            continue
        print(f"  карточек: {len(cards)}")
        if not cards:
            continue
        c = cards[0]
        print(f"  первая: {c['title'][:60]}")
        print(f"  {c['url']}")

        try:
            vs = var_fn(c["url"])
        except Exception as e:
            print(f"  страница упала: {e}")
            continue
        print(f"  вариантов: {len(vs)}")
        for v in vs[:2]:
            print(f"    · {v['label'][:50]}  [{v['kind']}]")

        if not vs:
            continue
        target = dict(vs[0], referer=c["url"])
        try:
            p = resolve(target)
            print(f"  ФАЙЛ: {filename_of(p)[:70]}")
            print(f"        {mb(p['size'])}  {p['type']}")
            ok += 1
        except NeedsWebView as e:
            print(f"  ФАЙЛ: только через WebView ({e})")
            ok += 1
        except Exception as e:
            print(f"  резолв упал: {e}")

    print(f"\nитого резолвнулось: {ok}/4")
    return 0 if ok == 4 else 1


if __name__ == "__main__":
    sys.exit(main())
