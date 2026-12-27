#!/usr/bin/env python3
"""Build the Russian HXTM model and its deterministic held-out swipe sentences.

    python3 build-russian-model.py WORKDIR [--output PATH] [--held-out PATH]

The pinned Tatoeba Russian sentence export is the reproducible compact source. Ten percent
of sentence IDs are held out before any vocabulary or pair counts are computed. The input
archive is cached only in WORKDIR and is never packaged.
"""
import argparse
import bz2
import collections
import hashlib
import importlib.util
import random
import re
import struct
import sys
import unicodedata
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
URL = "https://downloads.tatoeba.org/exports/per_language/rus/rus_sentences_detailed.tsv.bz2"
ARCHIVE_SIZE = 23_911_649
ARCHIVE_SHA256 = "cfdecc586e863919f49cbcb641e7a34a8b7943fe5403767130be37a58464deca"
EXPORT_DATE = "2026-12-26"
ALPHABET = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"
TOKEN = re.compile(r"^[а-яё]+$")
PUNCT = ".,!?;:…—–-()[]{}«»\"'„“”"
TEST_MODULUS = 10
TEST_REMAINDER = 0
HELD_OUT_LIMIT = 2_000
SEED = 2_374

spec = importlib.util.spec_from_file_location("shared_builder", HERE / "build-typing-model.py")
builder = importlib.util.module_from_spec(spec)
spec.loader.exec_module(builder)
builder.LETTERS["ru"] = ALPHABET
builder.MAX_WORDS["ru"] = 100_000
builder.MIN_PAIR = 20


def pin_archive(work: Path) -> Path:
    path = work / "rus_sentences_detailed.tsv.bz2"
    work.mkdir(parents=True, exist_ok=True)
    if not path.exists():
        partial = path.with_suffix(path.suffix + ".part")
        with urllib.request.urlopen(URL, timeout=60) as source, partial.open("wb") as out:
            while block := source.read(1 << 20):
                out.write(block)
        partial.replace(path)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if path.stat().st_size != ARCHIVE_SIZE or digest != ARCHIVE_SHA256:
        raise ValueError(f"Unexpected Tatoeba export: {path.stat().st_size} bytes, SHA-256 {digest}")
    return path


def nfc(text: str) -> str:
    return unicodedata.normalize("NFC", text).lower()


def tokens(sentence: str) -> list[str]:
    result = []
    for raw in sentence.split():
        word = nfc(raw.strip(PUNCT))
        if TOKEN.fullmatch(word):
            result.append(word)
    return result


def token_slots(sentence: str) -> list[str | None]:
    """One slot per whitespace token; punctuation is a boundary, never a bridge."""
    slots = []
    for raw in sentence.split():
        word = nfc(raw.strip(PUNCT))
        slots.append(word if TOKEN.fullmatch(word) else None)
    return slots


def read_export(path: Path):
    with bz2.open(path, "rt", encoding="utf-8", newline="") as source:
        for row in source:
            fields = row.rstrip("\n").split("\t")
            if len(fields) < 4 or fields[1] != "rus":
                continue
            yield fields[0], fields[2], fields[3]


def held_out(path: Path, output: Path):
    rows = []
    for sentence_id, sentence, owner in read_export(path):
        if not sentence_id.isdecimal() or int(sentence_id) % TEST_MODULUS != TEST_REMAINDER:
            continue
        slots = token_slots(sentence)
        if any(word is None for word in slots):
            continue
        words = [word for word in slots if word is not None]
        if not 3 <= len(words) <= 14:
            continue
        # Keep the source's casing for the proper-name benchmark slice; punctuation is omitted.
        original = [raw.strip(PUNCT) for raw in sentence.split()]
        if len(original) != len(words):
            continue
        normalized = " ".join(unicodedata.normalize("NFC", w) for w in original)
        rows.append((int(sentence_id), owner, normalized))
    rng = random.Random(SEED)
    rng.shuffle(rows)
    rows = sorted(rows[:HELD_OUT_LIMIT], key=lambda row: row[0])
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("w", encoding="utf-8", newline="\n") as dest:
        for sentence_id, owner, sentence in rows:
            dest.write(f"{sentence_id}\t{owner}\t{sentence}\n")
    print(f"held-out: {len(rows)} sentences, {sum(len(tokens(s)) for _, _, s in rows)} tokens -> {output}")


def build(path: Path, output: Path):
    unigrams = collections.Counter()
    pairs = collections.Counter()
    total = 0
    sentences = 0
    distinct_yo = set()
    for sentence_id, sentence, _ in read_export(path):
        if not sentence_id.isdecimal() or int(sentence_id) % TEST_MODULUS == TEST_REMAINDER:
            continue
        slots = token_slots(sentence)
        row = [word for word in slots if word is not None]
        if not row:
            continue
        sentences += 1
        unigrams.update(row)
        total += len(row)
        pairs.update((a, b) for a, b in zip(slots, slots[1:]) if a is not None and b is not None)
        distinct_yo.update(w for w in row if "ё" in w)
    # Only surface forms are retained: inflections remain separate words. Pair counts are
    # restricted to adjacent, alphabet-valid tokens from one source sentence.
    ranked = sorted(unigrams, key=lambda w: (-unigrams[w], w.encode("utf-8")))[:builder.MAX_WORDS["ru"]]
    vocab = {word: unigrams[word] for word in ranked}
    kept_pairs = {(a + " " + b).encode("utf-8"): count for (a, b), count in pairs.items()
                  if a in vocab and b in vocab}
    output.parent.mkdir(parents=True, exist_ok=True)
    builder.write_model("ru", vocab, total, kept_pairs, str(output))
    verify_written_model(output, vocab)
    print(f"ru source: {sentences} training sentences, {total} tokens, {len(unigrams)} surface forms, "
          f"{len(distinct_yo)} distinct ё forms, {len(kept_pairs)} in-vocabulary pairs")
    print("sample words:", ", ".join(w for w in ("книга", "книгу", "книгой", "все", "всё", "ёлка", "съезд")
                                       if w in vocab))


def verify_written_model(path: Path, vocab: dict[str, int]):
    """Round-trip every encoded surface word and validate every retained context row."""
    data = path.read_bytes()
    if data[:4] != b"HXTM":
        raise ValueError("HXTM magic mismatch")
    version, words, pairs, blob_bytes, alphabet = struct.unpack_from("<IIIII", data, 4)
    if version != 3 or words != len(vocab) or alphabet != len(ALPHABET) or data[24:26] != b"ru":
        raise ValueError("Russian HXTM header mismatch")
    table = 28
    chars = [""] * (alphabet + 1)
    for i in range(alphabet):
        scalar, code, _, _ = struct.unpack_from("<IBBH", data, table + i * 8)
        chars[code] = chr(scalar)
    codes = {character: code for code, character in enumerate(chars) if code}
    starts = table + alphabet * 8
    offsets = struct.unpack_from(f"<{words + 1}I", data, starts)
    unigram = starts + 4 * (words + 1)
    rows = (unigram + words + 3) & -4
    row_offsets = struct.unpack_from(f"<{words + 1}I", data, rows)
    seconds_at = rows + 4 * (words + 1)
    seconds = struct.unpack_from(f"<{pairs}I", data, seconds_at) if pairs else ()
    blob_at = seconds_at + 4 * pairs + pairs
    if blob_at + blob_bytes != len(data) or offsets[-1] != blob_bytes or row_offsets[-1] != pairs:
        raise ValueError("Russian HXTM offsets mismatch")
    expected = sorted(vocab, key=lambda w: bytes(codes[c] for c in w))
    for i, word in enumerate(expected):
        encoded = data[blob_at + offsets[i]:blob_at + offsets[i + 1]]
        decoded = "".join(chars[code] for code in encoded)
        if decoded != word:
            raise ValueError(f"Russian HXTM word round-trip failed at {i}: {word}")
    for first in range(words):
        lo, hi = row_offsets[first:first + 2]
        if not 0 <= lo <= hi <= pairs or any(value >= words for value in seconds[lo:hi]):
            raise ValueError(f"Russian HXTM context row is invalid at {first}")
        if any(a >= b for a, b in zip(seconds[lo:hi], seconds[lo + 1:hi])):
            raise ValueError(f"Russian HXTM context row is unsorted at {first}")
    print(f"verified: {words} word round-trips and {pairs} context entries")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("workdir", type=Path)
    parser.add_argument("--output", type=Path, default=HERE.parents[1] / "app/src/main/assets/typing/ru.hextm")
    parser.add_argument("--held-out", type=Path, default=HERE / "held-out/ru.tsv")
    args = parser.parse_args()
    archive = pin_archive(args.workdir)
    held_out(archive, args.held_out)
    build(archive, args.output)


if __name__ == "__main__":
    main()
