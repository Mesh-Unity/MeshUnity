#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Automatic translation of the app's texts (stage 2 of docs/plano-traducao.md).

English (res/values/strings.xml) is the source. For each language in tools/i18n/languages.json this script translates
only the keys that are new or whose English changed since the last run, and writes res/values-xx/strings.xml.

- tools/i18n/cache.json keeps, per language and key, a fingerprint of the English text that was translated. A key
  already present in values-xx/strings.xml but missing from the cache counts as a hand-made translation: it is kept and
  adopted, never translated again until its English changes.
- tools/i18n/overrides/xx.json holds hand corrections ({"key": "text"} or {"key": {"one": "...", "other": "..."}});
  they always win and are never overwritten.
- tools/i18n/glossary.json lists names that are never translated and fixed terms per language.
- Every translation is checked before it is written: same placeholders (%1$s, %2$d...), valid XML, Android escapes.
  A failed key is left out (the app shows English) and reported. A button text much longer than its English is
  reported too, because buttons must not wrap (project UI rule).
- The languages shown in the app (res/values/languages.xml) and Android's list (res/xml/locales_config.xml) are
  rewritten with every language whose file is complete enough.

Translation uses the Claude API (Anthropic Python SDK); the key comes from ANTHROPIC_API_KEY, kept as a repository
secret for the GitHub Action (.github/workflows/translate.yml). Without a key, --dry-run lists what would be translated
and --fake writes marked copies of the English, for testing the whole path.

Usage: python tools/translate.py [--dry-run | --fake] [--only xx,yy] [--report file.md] [--workers N] [--effort LEVEL]
"""
import concurrent.futures
import hashlib
import json
import os
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
I18N = ROOT / "tools/i18n"
MODEL = "claude-opus-5-5"
BATCH = 60

# Plural categories Android asks for in each language (CLDR, integer counts).
PLURAL_FORMS = {
    "ja": ["other"], "zh": ["other"], "ko": ["other"],
    "pl": ["one", "few", "many", "other"], "ru": ["one", "few", "many", "other"], "uk": ["one", "few", "many", "other"],
    "cs": ["one", "few", "many", "other"],
}
PLACEHOLDER = re.compile(r"%(\d+\$)?[-#+0,(]*\d*(\.\d+)?[sdfxXc]")
STRING = re.compile(r'^\s*<string name="([^"]+)"([^>]*)>(.*?)</string>', re.S | re.M)
PLURALS = re.compile(r'^\s*<plurals name="([^"]+)"[^>]*>(.*?)</plurals>', re.S | re.M)
ITEM = re.compile(r'<item quantity="([a-z]+)">(.*?)</item>', re.S)


# ---------------------------------------------------------------- Android string resource text

def decode(raw):
    """Inner XML of a <string> as Android shows it: entities, quotes and backslash escapes resolved."""
    text = "".join(ET.fromstring("<x>" + raw + "</x>").itertext())
    out, quoted, space = [], False, False
    i = 0
    while i < len(text):
        c = text[i]
        if c == "\\" and i + 1 < len(text):
            n = text[i + 1]
            out.append({"n": "\n", "t": "\t"}.get(n, n))
            i += 2
            space = False
            continue
        if c == '"':
            quoted = not quoted
        elif not quoted and c.isspace():
            if not space:
                out.append(" ")
            space = True
        else:
            out.append(c)
            space = False
        i += 1
    result = "".join(out)
    return result if text.strip().startswith('"') else result.strip()


def encode(text):
    """Plain text as the inner XML of an Android <string>."""
    body = (text.replace("\\", "\\\\").replace('"', '\\"').replace("'", "\\'")
            .replace("\n", "\\n").replace("\t", "\\t"))
    body = body.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    if body[:1] in ("@", "?"):
        body = "\\" + body
    if text != text.strip() or "  " in text:
        body = '"' + body + '"'
    return body


def placeholders(text):
    return sorted(m.group(0) for m in PLACEHOLDER.finditer(text))


def read_resources(path):
    """{key: ("string", raw) or ("plurals", {quantity: raw})} with the raw inner XML, untranslatable keys left out."""
    if not path.exists():
        return {}
    source = path.read_text(encoding="utf-8")
    found = {}
    for name, attrs, raw in STRING.findall(source):
        if 'translatable="false"' not in attrs:
            found[name] = ("string", raw)
    for name, body in PLURALS.findall(source):
        found[name] = ("plurals", dict(ITEM.findall(body)))
    order = {name: source.find('name="%s"' % name) for name in found}
    return dict(sorted(found.items(), key=lambda item: order[item[0]]))


def plain(entry):
    kind, raw = entry
    return decode(raw) if kind == "string" else {q: decode(r) for q, r in raw.items()}


def fingerprint(entry):
    return hashlib.sha1(json.dumps(plain(entry), ensure_ascii=False, sort_keys=True).encode()).hexdigest()[:12]


def write_resources(path, lang, entries):
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- SPDX-License-Identifier: GPL-3.0-only -->",
             "<!-- Written by tools/translate.py from values/strings.xml (English). Fix a translation in "
             f"tools/i18n/overrides/{lang}.json, never here: this file is rewritten. -->", "<resources>"]
    for key, (kind, raw) in entries.items():
        if kind == "string":
            lines.append(f'    <string name="{key}">{raw}</string>')
        else:
            lines.append(f'    <plurals name="{key}">')
            lines.extend(f'        <item quantity="{q}">{r}</item>' for q, r in raw.items())
            lines.append("    </plurals>")
    lines.append("</resources>")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


# ---------------------------------------------------------------- translators

class Problem(Exception):
    """A batch that could not be translated. fatal: no other request can work either (no credit, bad key)."""

    def __init__(self, text, fatal=False):
        super().__init__(text)
        self.fatal = fatal


def fake_translate(lang, items, config):
    """Testing without a key: the English marked with the language code, placeholders kept."""
    out = {}
    for item in items:
        if "forms" in item:
            out[item["key"]] = {q: f"[{lang}] {item['forms'].get(q, item['forms']['other'])}" for q in item["want"]}
        else:
            out[item["key"]] = f"[{lang}] {item['text']}"
    return out


def system_prompt(lang, config, glossary):
    terms = glossary.get("terms", {}).get(lang, {})
    style = config["styles"].get(lang, "")
    return (
        "You translate the user interface of Mesh Unity, an Android app that sends text, voice and images over LoRa "
        "mesh radios (Meshtastic and MeshCore). Translate from English into " + config["names"][lang] + ".\n"
        "Rules:\n"
        "- Keep every placeholder exactly (%1$s, %2$d, %1$.1f, %%) and the same count of each; reorder them if the "
        "grammar needs it.\n"
        "- Never translate these names: " + ", ".join(glossary.get("keep", [])) + ".\n"
        + ("- Use these fixed terms: " + "; ".join(f"{k} → {v}" for k, v in terms.items()) + ".\n" if terms else "")
        + "- Keep line breaks, the '·' and '›' separators, emoji, units and punctuation style.\n"
        "- Short, natural UI language. Buttons and menu items must stay about as short as the English: they never "
        "wrap to a second line.\n"
        "- Each item gives its resource key and the Portuguese original as context; translate the English.\n"
        "- For plural items, write every requested CLDR quantity form.\n"
        + (style + "\n" if style else "")
        + "Answer only with the JSON object."
    )


SCHEMA = {
    "type": "object",
    "properties": {"items": {"type": "array", "items": {
        "type": "object",
        "properties": {
            "key": {"type": "string"},
            "text": {"type": "string"},
            "forms": {"type": "array", "items": {
                "type": "object",
                "properties": {"quantity": {"type": "string"}, "text": {"type": "string"}},
                "required": ["quantity", "text"], "additionalProperties": False}},
        },
        "required": ["key", "text", "forms"], "additionalProperties": False}}},
    "required": ["items"], "additionalProperties": False,
}


def claude_translate(lang, items, config, glossary, effort):
    import anthropic  # only needed for real runs

    client = claude_translate.client
    if client is None:
        client = claude_translate.client = anthropic.Anthropic(max_retries=8)
    request = []
    for item in items:
        entry = {"key": item["key"], "portuguese": item.get("pt")}
        if "forms" in item:
            entry.update(english_forms=item["forms"], write_quantities=item["want"])
        else:
            entry["english"] = item["text"]
        request.append(entry)
    user = ("Translate these items. For a plain item fill \"text\" and leave \"forms\" empty; for a plural item fill "
            "\"forms\" with one entry per quantity in write_quantities and leave \"text\" empty.\n"
            + json.dumps(request, ensure_ascii=False, indent=1))
    try:
        response = client.beta.messages.create(
            model=MODEL,
            max_tokens=16000,
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
            output_config={"effort": effort, "format": {"type": "json_schema", "schema": SCHEMA}},
            system=system_prompt(lang, config, glossary),
            messages=[{"role": "user", "content": user}],
        )
    except anthropic.APIStatusError as error:
        message = re.sub(r"\s*\(request_id:.*", "", str(error.message))
        fatal = error.status_code in (401, 403, 404) or "credit balance" in message
        raise Problem(f"API {error.status_code}: {message}", fatal)
    except anthropic.APIConnectionError:
        raise Problem("sem conexão com a API")
    if response.stop_reason == "max_tokens":
        raise Problem("max_tokens")
    if response.stop_reason == "refusal":
        raise Problem("recusado pelo modelo")
    text = next((block.text for block in response.content if block.type == "text"), "")
    out = {}
    for row in json.loads(text).get("items", []):
        if row.get("forms"):
            out[row["key"]] = {form["quantity"]: form["text"] for form in row["forms"]}
        else:
            out[row["key"]] = row.get("text", "")
    return out


claude_translate.client = None


# ---------------------------------------------------------------- checks

def check(item, result):
    """Error text, or None when the translation can be written."""
    if "forms" in item:
        if not isinstance(result, dict):
            return "plural sem formas"
        missing = [q for q in item["want"] if not result.get(q, "").strip()]
        if missing:
            return "faltam as formas " + ", ".join(missing)
        wanted = placeholders(item["forms"]["other"])
        for q in item["want"]:
            # "one" may drop the number in some languages ("un mensaje"), but may not invent placeholders.
            got = placeholders(result[q])
            if got != wanted and not (q == "one" and set(got) <= set(wanted)):
                return f"marcadores de {q}: {got} ≠ {wanted}"
        return None
    if not isinstance(result, str) or not result.strip():
        return "texto vazio"
    if placeholders(result) != placeholders(item["text"]):
        return f"marcadores {placeholders(result)} ≠ {placeholders(item['text'])}"
    if result.count("%%") != item["text"].count("%%"):
        return "%% diferente"
    return None


def long_button(item, result):
    if "forms" in item or not isinstance(result, str):
        return False
    english = item["text"]
    return len(english) <= 24 and len(result) > len(english) * 1.6 + 4


# ---------------------------------------------------------------- main

def main(args):
    mode = "dry" if "--dry-run" in args else "fake" if "--fake" in args else "claude"
    only = set(args[args.index("--only") + 1].split(",")) if "--only" in args else None
    report_path = pathlib.Path(args[args.index("--report") + 1]) if "--report" in args else None
    workers = int(args[args.index("--workers") + 1]) if "--workers" in args else 4
    effort = args[args.index("--effort") + 1] if "--effort" in args else "low"

    config = json.loads((I18N / "languages.json").read_text(encoding="utf-8"))
    glossary = json.loads((I18N / "glossary.json").read_text(encoding="utf-8"))
    cache_path = I18N / "cache.json"
    cache = json.loads(cache_path.read_text(encoding="utf-8")) if cache_path.exists() else {}
    english = read_resources(RES / "values/strings.xml")
    portuguese = read_resources(RES / "values-pt/strings.xml")
    report = []
    changed_any = False
    broken = []  # languages where nothing could be translated
    stop = []  # a fatal API error: every later request is skipped
    actions = os.environ.get("GITHUB_ACTIONS") == "true"

    for lang in config["auto"]:
        if only and lang not in only:
            continue
        path = RES / f"values-{lang}/strings.xml"
        local = read_resources(path)
        overrides_path = I18N / "overrides" / f"{lang}.json"
        overrides = json.loads(overrides_path.read_text(encoding="utf-8")) if overrides_path.exists() else {}
        seen = cache.setdefault(lang, {})
        want_forms = PLURAL_FORMS.get(lang, ["one", "other"])

        result, pending = {}, []
        for key, entry in english.items():
            mark = fingerprint(entry)
            if key in overrides:
                value = overrides[key]
                result[key] = ("string", encode(value)) if isinstance(value, str) else (
                    "plurals", {q: encode(t) for q, t in value.items()})
                seen[key] = mark
            elif key in local and seen.get(key, mark) == mark:
                result[key] = local[key]  # translated before, or by hand: kept as written
                seen[key] = mark
            else:
                item = {"key": key, "pt": plain(portuguese[key]) if key in portuguese else None}
                if entry[0] == "string":
                    item["text"] = plain(entry)
                else:
                    item["forms"] = plain(entry)
                    item["want"] = want_forms
                pending.append(item)
        removed = sorted(set(local) - set(english))
        for key in removed:
            seen.pop(key, None)

        print(f"{lang}: {len(pending)} para traduzir, {len(result)} mantidos, {len(removed)} removidos")
        if mode == "dry":
            for item in pending[:40]:
                print("   ", item["key"])
            continue

        failed, long = [], []
        if stop:
            print(f"{lang}: não traduzido, {stop[0]}")
        batches = [pending[i:i + BATCH] for i in range(0, len(pending), BATCH)]

        def run(batch):
            if stop:
                return batch, None, stop[0]
            if mode == "fake":
                return batch, fake_translate(lang, batch, config), None
            try:
                return batch, claude_translate(lang, batch, config, glossary, effort), None
            except Problem as problem:
                if str(problem) == "max_tokens" and len(batch) > 1:
                    half = len(batch) // 2
                    a, b = run(batch[:half]), run(batch[half:])
                    merged = dict(a[1] or {})
                    merged.update(b[1] or {})
                    return batch, merged, a[2] or b[2]
                if problem.fatal:
                    stop.append(str(problem))
                return batch, None, str(problem)

        translated = {}
        with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
            for batch, out, error in pool.map(run, batches):
                for item in batch:
                    value = (out or {}).get(item["key"])
                    problem = error if out is None else check(item, value)
                    if problem:
                        failed.append((item["key"], problem))
                        continue
                    translated[item["key"]] = value
                    if long_button(item, value):
                        long.append((item["key"], item["text"], value))

        for key in english:
            if key in translated:
                value = translated[key]
                result[key] = ("string", encode(value)) if isinstance(value, str) else (
                    "plurals", {q: encode(value[q]) for q in want_forms})
                seen[key] = fingerprint(english[key])
        ordered = {key: result[key] for key in english if key in result}
        if translated or removed or list(ordered) != list(local) or any(ordered[k] != local.get(k) for k in ordered):
            write_resources(path, lang, ordered)
            changed_any = True
        cache_path.write_text(json.dumps(cache, ensure_ascii=False, indent=1, sort_keys=True) + "\n", encoding="utf-8")

        report.append(f"### {config['names'][lang]} ({lang})")
        report.append(f"- {len(translated)} textos traduzidos, {len(removed)} removidos, "
                      f"{len(english) - len(ordered)} ainda em inglês.")
        by_problem = {}
        for key, problem in failed:
            by_problem.setdefault(problem, []).append(key)
        for problem, keys in by_problem.items():
            shown = ", ".join(f"`{key}`" for key in keys[:10]) + (" ..." if len(keys) > 10 else "")
            report.append(f"- ⚠️ {len(keys)} não traduzidos ({problem}): {shown}")
        for key, source, value in long:
            report.append(f"- 📏 `{key}` ficou longo para um botão: \"{source}\" → \"{value}\"")
        print(f"{lang}: {len(translated)} traduzidos, {len(failed)} com problema, {len(long)} longos")
        if actions:
            # Annotations show on the run page (and in the API) without opening the log.
            for problem in sorted(by_problem)[:5]:
                print(f"::warning title=Tradução {lang}::{problem}".replace("\n", " "))
        if pending and not translated:
            broken.append(lang)

    if mode != "dry":
        write_language_list(config, english)
    if report_path:
        report_path.write_text("\n".join(report) + "\n", encoding="utf-8")
    if broken:
        print(("::error::" if actions else "ERRO: ") + "nada traduzido em " + ", ".join(broken))
        return 1
    return 0


def write_language_list(config, english):
    """Languages offered in the app: the hand-written ones plus every automatic one at least 98% translated."""
    codes = ["pt", "en"]
    for lang in config["auto"]:
        local = read_resources(RES / f"values-{lang}/strings.xml")
        if english and len(set(local) & set(english)) >= 0.98 * len(english):
            codes.append(lang)
    items = "\n".join(f"        <item>{code}</item>" for code in codes)
    (RES / "values/languages.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- SPDX-License-Identifier: GPL-3.0-only -->\n'
        "<!-- Written by tools/translate.py: the languages offered in Ajustes › Aplicativo (Lang.java). -->\n"
        f'<resources>\n    <string-array name="app_languages" translatable="false">\n{items}\n    </string-array>\n'
        "</resources>\n", encoding="utf-8", newline="\n")
    tags = "\n".join(f'    <locale android:name="{"pt-BR" if code == "pt" else code}" />' for code in codes)
    (RES / "xml/locales_config.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- SPDX-License-Identifier: GPL-3.0-only -->\n'
        "<!-- Written by tools/translate.py: languages offered in Android 13+ Settings › Apps › Mesh Unity › "
        "Language. -->\n"
        '<locale-config xmlns:android="http://schemas.android.com/apk/res/android">\n'
        f"{tags}\n</locale-config>\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
