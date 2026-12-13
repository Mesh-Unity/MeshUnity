#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Translation checks for Mesh Unity (docs/plano-traducao.md).

1. Every res/values-xx/strings.xml has the same keys, plurals and placeholders (%1$s, %2$d...) as the English default
   in res/values/strings.xml. Any difference is an error.
2. Counts the Portuguese texts still written in the Java code, outside the protocol files whose texts travel over the
   radio and must never be translated. The count measures how far the move to strings.xml has gone; with --max N the
   check fails when the count grows past N, so new screens do not add texts to the code.

Usage: python tools/check-strings.py [--max N] [--list]
"""
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
JAVA = ROOT / "app/src/main/java/org/meshunity/app"

# Texts that go over the radio or are read by the official apps: fixed in every language.
PROTOCOL_FILES = {
    "Reactions.java", "BridgeText.java", "Mentions.java", "GroupInvite.java", "GroupPacket.java", "Gateway.java",
    "Cot.java", "ContactLink.java", "OpenDirect.java", "Wire.java", "RadioPackets.java",
    # Message states stored in the database: the Portuguese text is the key, the screen shows a string resource.
    "StateText.java",
}
# A line ending with one of these comments holds a text that must not be translated inside an ordinary file: a protocol
# text sent over the radio, or an internal key (a message state stored in the database and compared by the code).
PROTOCOL_MARKS = ("// protocolo", "// chave interna")
# Portuguese is the language of today's users: it must have every key. Other languages fall back to English.
COMPLETE = {"pt"}

PLACEHOLDER = re.compile(r"%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[sdfxXc%]")
LITERAL = re.compile(r'"((?:[^"\\]|\\.)*)"')
PORTUGUESE = re.compile(r"[ãõçáéíóúâêôà]|\b(não|para|com|sem|uma?|do|da|dos|das|no|na|ao|à|toque|rádio|mensage[mn]s?|"
                        r"conversas?|enviar|enviada|recebida|ligad[oa]|desligad[oa]|aguard\w*|tentativa\w*|contato\w*)\b",
                        re.IGNORECASE)


def strings(path):
    """{key: (kind, text or {quantity: text})} of one strings.xml; untranslatable entries left out."""
    found = {}
    for node in ET.parse(path).getroot():
        if node.get("translatable") == "false":
            continue
        name = node.get("name")
        if node.tag == "string":
            found[name] = ("string", "".join(node.itertext()))
        elif node.tag == "plurals":
            found[name] = ("plurals", {item.get("quantity"): "".join(item.itertext()) for item in node})
    return found


def placeholders(text):
    return sorted(match.group(0) for match in PLACEHOLDER.finditer(text) if match.group(0) != "%%")


def check_resources():
    errors, missing = [], {}
    default = strings(RES / "values/strings.xml")
    for folder in sorted(RES.glob("values-*")):
        path = folder / "strings.xml"
        if not path.exists():
            continue
        local = strings(path)
        lang = folder.name[len("values-"):]
        absent = sorted(set(default) - set(local))
        if lang in COMPLETE:
            errors.extend(f"{lang}: falta a chave {key}" for key in absent)
        elif absent:
            missing[lang] = len(absent)
        for key in sorted(set(local) - set(default)):
            errors.append(f"{lang}: chave {key} não existe no inglês")
        for key in sorted(set(default) & set(local)):
            kind, text = default[key]
            other_kind, other = local[key]
            if kind != other_kind:
                errors.append(f"{lang}: {key} é {other_kind}, no inglês é {kind}")
                continue
            if kind == "string":
                if placeholders(text) != placeholders(other):
                    errors.append(f"{lang}: {key} tem marcadores {placeholders(other)}, no inglês {placeholders(text)}")
            else:
                wanted = placeholders(text.get("other", ""))
                for quantity, value in other.items():
                    if placeholders(value) != wanted:
                        errors.append(f"{lang}: {key}[{quantity}] tem marcadores {placeholders(value)}, no inglês {wanted}")
    return errors, missing


def code_texts():
    """[(file, line number, text)] of the Portuguese literals still in the code."""
    found = []
    for path in sorted(JAVA.glob("*.java")):
        if path.name in PROTOCOL_FILES:
            continue
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            stripped = line.strip()
            if stripped.startswith(("//", "*", "/*")) or stripped.endswith(PROTOCOL_MARKS):
                continue
            code = line.split(" // ")[0]
            for match in LITERAL.finditer(code):
                text = match.group(1)
                if PORTUGUESE.search(text):
                    found.append((path.name, number, text))
    return found


def main(args):
    errors, missing = check_resources()
    for error in errors:
        print("ERRO", error)
    for lang, count in sorted(missing.items()):
        print(f"Aviso: {count} textos ainda sem tradução em {lang} (aparecem em inglês)")
    texts = code_texts()
    per_file = {}
    for name, _, _ in texts:
        per_file[name] = per_file.get(name, 0) + 1
    if "--list" in args:
        for name, number, text in texts:
            print(f"{name}:{number}: {text}")
    print("Textos em português ainda no código:")
    for name, count in sorted(per_file.items(), key=lambda item: -item[1]):
        print(f"  {count:5d}  {name}")
    print(f"  {len(texts):5d}  total")
    limit = None
    if "--max" in args:
        limit = int(args[args.index("--max") + 1])
    if limit is not None and len(texts) > limit:
        print(f"ERRO: {len(texts)} textos no código, o limite é {limit}. Ponha os textos novos em res/values*/strings.xml.")
        return 1
    if errors:
        return 1
    print("Chaves e marcadores iguais em todos os idiomas.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
