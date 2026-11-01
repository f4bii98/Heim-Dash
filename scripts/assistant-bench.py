#!/usr/bin/env python3
"""Holt die Durchläufe des Assistent-Testlabors vom Tablet und vergleicht die Kombinationen.

    python3 scripts/assistant-bench.py                 # vom Tablet holen, letzte Sitzung auswerten
    python3 scripts/assistant-bench.py --all           # alle Sitzungen
    python3 scripts/assistant-bench.py --file runs.jsonl   # lokale Datei statt Tablet
    python3 scripts/assistant-bench.py --sentences     # zusätzlich Fehler pro Satz

Die App schreibt jede Zeile nach Android/data/de.heimdash/files/assistant-bench/runs.jsonl
(Einstellungen → Sprache → Assistent ausprobieren). Eine Kopie landet in scripts/out/assistant-bench.jsonl.

Spalten: Wortfehlerrate (Ersetzungen + Auslassungen + Einfügungen / Wörter der vorgelesenen Sätze), Sätze ganz
richtig, passendes Werkzeug, Mittel und Median der Zeiten in Sekunden:
  Text  = Ende des Sprechens bis erkannter Text
  Reakt = erkannter Text bis erstes Wort/Werkzeug der KI bzw. lokales Ergebnis
  TTS   = erkannter Text bis die Sprachausgabe hörbar beginnt
  Ges.  = Ende des Sprechens bis hörbare Antwort
"""
import argparse
import json
import os
import shutil
import statistics
import subprocess
import sys

REMOTE = "/sdcard/Android/data/de.heimdash/files/assistant-bench/runs.jsonl"
HERE = os.path.dirname(os.path.abspath(__file__))
LOCAL = os.path.join(HERE, "out", "assistant-bench.jsonl")


def adb():
    found = shutil.which("adb")
    if found:
        return found
    sdk = os.environ.get("ANDROID_HOME", os.path.expanduser("~/Library/Android/sdk"))
    return os.path.join(sdk, "platform-tools", "adb")


def pull():
    os.makedirs(os.path.dirname(LOCAL), exist_ok=True)
    out = subprocess.run([adb(), "exec-out", "cat", REMOTE], capture_output=True)
    if out.returncode != 0 or not out.stdout:
        sys.exit(f"Keine Durchläufe auf dem Tablet ({REMOTE}). {out.stderr.decode(errors='replace').strip()}")
    with open(LOCAL, "wb") as f:
        f.write(out.stdout)
    return LOCAL


def load(path):
    runs = []
    with open(path, encoding="utf-8") as f:
        for n, line in enumerate(f, 1):
            line = line.strip()
            if not line:
                continue
            try:
                runs.append(json.loads(line))
            except json.JSONDecodeError:
                print(f"Zeile {n} übersprungen (kein JSON)", file=sys.stderr)
    return runs


def secs(values, fn):
    values = [v for v in values if v is not None]
    return f"{fn(values) / 1000:.2f}" if values else "–"


def ai_name(model):
    return {
        None: "keine",
        "claude-haiku-5-5": "Haiku",
        "claude-sonnet-5-5": "Sonnet",
        "claude-opus-5-5": "Opus",
    }.get(model, model)


def combo(run):
    return (run["stt"], ai_name(run.get("ai")), run["tts"], run["mode"])


def table(rows, header):
    widths = [max(len(str(r[i])) for r in [header] + rows) for i in range(len(header))]
    line = lambda r: "  ".join(str(c).ljust(w) if i < 4 else str(c).rjust(w) for i, (c, w) in enumerate(zip(r, widths)))
    print(line(header))
    print("  ".join("-" * w for w in widths))
    for r in rows:
        print(line(r))


def summarize(runs):
    groups = {}
    for run in runs:
        groups.setdefault(combo(run), []).append(run)
    rows = []
    for key, items in sorted(groups.items(), key=lambda kv: kv[0]):
        scored = [r for r in items if r.get("reference_words")]
        refs = sum(r["reference_words"] for r in scored)
        errors = sum(r["word_errors"] for r in scored)
        exact = sum(1 for r in scored if r["word_errors"] == 0)
        checked = [r["action_ok"] for r in items if "action_ok" in r]
        failed = sum(1 for r in items if r.get("error"))
        cost = sum(r.get("cost_usd", 0) for r in items)
        rows.append([
            *key,
            len(items),
            f"{100 * errors / refs:.1f} %" if refs else "–",
            f"{exact}/{len(scored)}" if scored else "–",
            f"{sum(checked)}/{len(checked)}" if checked else "–",
            failed,
            secs([r.get("stt_ms") for r in items], statistics.mean),
            secs([r.get("first_ms") for r in items], statistics.mean),
            secs([r.get("tts_ms") for r in items], statistics.mean),
            secs([r.get("total_ms") for r in items], statistics.mean),
            secs([r.get("total_ms") for r in items], statistics.median),
            f"{cost:.3f}" if cost else "–",
        ])
    table(rows, ["Erkennung", "KI", "Stimme", "Ablauf", "n", "WER", "Satz ok", "Aktion", "Fehler",
                 "Text", "Reakt", "TTS", "Ges.", "Ges.Med", "USD"])


def per_sentence(runs):
    print("\nPro Satz (Wortfehler / Wörter, über alle Kombinationen; falsches Werkzeug mit !):")
    by = {}
    for run in runs:
        if run.get("sentence"):
            by.setdefault(run["sentence"], []).append(run)
    for sid, items in by.items():
        refs = sum(r.get("reference_words", 0) for r in items)
        errors = sum(r.get("word_errors", 0) for r in items)
        wrong = [f"{r['stt']}/{ai_name(r.get('ai'))}" for r in items if r.get("action_ok") is False]
        print(f"  {sid:22} {errors:3}/{refs:<4} {items[0]['expected']}")
        for r in items:
            if r.get("word_errors"):
                print(f"      {r['stt']:14} „{r['heard']}“")
        if wrong:
            print(f"      ! Werkzeug falsch: {', '.join(wrong)}")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--file", help="lokale runs.jsonl statt vom Tablet")
    p.add_argument("--all", action="store_true", help="alle Sitzungen statt nur der letzten")
    p.add_argument("--session", help="nur diese Sitzung (Zeitstempel wie auf der Seite)")
    p.add_argument("--sentences", action="store_true", help="Fehler pro Satz zeigen")
    args = p.parse_args()

    runs = load(args.file or pull())
    if not runs:
        sys.exit("Keine Durchläufe.")
    if args.session:
        runs = [r for r in runs if r["session"] == args.session]
    elif not args.all:
        last = max(r["session"] for r in runs)
        runs = [r for r in runs if r["session"] == last]
    aborted = [r for r in runs if (r.get("error") or "").startswith("Abgebrochen")]
    runs = [r for r in runs if r not in aborted]
    if aborted:
        print(f"{len(aborted)} abgebrochene Durchläufe nicht gewertet.")
    if not runs:
        sys.exit("Keine gewerteten Durchläufe.")
    sessions = sorted({r["session"] for r in runs})
    print(f"{len(runs)} Durchläufe aus {len(sessions)} Sitzung(en): {', '.join(sessions)}")
    live = sum(1 for r in runs if r.get("live"))
    if live:
        print(f"Davon {live} mit echt ausgeführten Aktionen.")
    print()
    summarize(runs)
    if args.sentences:
        per_sentence(runs)


if __name__ == "__main__":
    main()
