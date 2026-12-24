"""Turns what scripts/load.sh wrote down into short tables. Python alone is enough for it.

    report.py morning <file of JMeter> <seconds to leave out at the start> <seconds>
    report.py race    <file of JMeter> <people>                          exit 1 unless exactly one wins each round
    report.py outage  <file of JMeter> <stop asked for, ms> <stopped, ms>
    report.py spread  <counts before> <counts after>
    report.py facts   <facts of Kafka> <appointments of the database>    exit 1 when one is missing or there twice
"""

import csv
import json
import math
import sys
from collections import Counter, defaultdict

ORDER = ["Look for a free time", "Hold it", "Book it", "Open the day", "Open a record"]


def read(path):
    with open(path, newline="") as file:
        for row in csv.DictReader(file):
            yield {
                "at": int(row["timeStamp"]),
                "took": int(row["elapsed"]),
                "label": row["label"],
                "code": row["responseCode"],
                "ok": row["success"] == "true",
                "problem": row["failureMessage"] or row["responseMessage"],
            }


def percentile(sorted_values, percent):
    """The smallest value that is at least as big as this share of them (nearest rank)."""
    return sorted_values[max(0, math.ceil(len(sorted_values) * percent / 100) - 1)]


def line(name, rows, seconds):
    took = sorted(row["took"] for row in rows)
    failed = sum(not row["ok"] for row in rows)
    print(
        f"  {name:<22}{len(rows):>9}{len(rows) / seconds:>9.1f}"
        + "".join(f"{percentile(took, percent):>7} ms" for percent in (50, 95, 99))
        + f"{took[-1]:>7} ms{failed:>8}"
    )


def problems(rows):
    seen = Counter((row["label"], row["code"], row["problem"][:90]) for row in rows if not row["ok"])
    for (label, code, problem), times in seen.most_common(8):
        print(f"  {times:>5} x {label}: {code} {problem}")


def morning(path, left_out, seconds):
    rows = list(read(path))
    start = min(row["at"] for row in rows) + int(left_out) * 1000
    seconds = int(seconds)
    rows = [row for row in rows if start <= row["at"] < start + seconds * 1000]
    print(f"  {'':<22}{'requests':>9}{'per s':>9}{'median':>10}{'95 %':>10}{'99 %':>10}{'longest':>10}{'errors':>8}")
    for label in ORDER:
        mine = [row for row in rows if row["label"] == label]
        if mine:
            line(label, mine, seconds)
    line("all", rows, seconds)
    taken = sum(row["code"] == "409" for row in rows)
    print(f"  Somebody else was quicker (409, not an error): {taken}")
    problems(rows)


def race(path, people):
    rounds = defaultdict(list)
    for row in read(path):
        if row["label"].startswith(("hold ", "book ")):
            rounds[row["label"]].append(row)
    wrong = 0
    for kind, won in (("hold", "200"), ("book", "201")):
        mine = {label: rows for label, rows in rounds.items() if label.startswith(kind)}
        if not mine:
            print(f"  FAIL  nobody tried to {kind}")
            wrong += 1
            continue
        for label, rows in sorted(mine.items()):
            codes = Counter(row["code"] for row in rows)
            if codes != Counter({won: 1, "409": int(people) - 1}):
                print(f"  FAIL  {label}: {dict(codes)}")
                wrong += 1
        everybody = [row for rows in mine.values() for row in rows]
        codes = Counter(row["code"] for row in everybody)
        took = sorted(row["took"] for row in everybody)
        # From the first request that left to the last one: how close to "the same moment" it was
        apart = sorted(max(r["at"] for r in rows) - min(r["at"] for r in rows) for rows in mine.values())
        print(
            f"  {kind}: {len(mine)} rounds of {people} people, answers {dict(sorted(codes.items()))}, "
            f"sent within {percentile(apart, 50)} ms, median {percentile(took, 50)} ms, "
            f"95 % {percentile(took, 95)} ms, longest {took[-1]} ms"
        )
    print("  ok    one wins, the others get a 409, nobody gets an error" if not wrong else f"  {wrong} rounds went wrong")
    return wrong > 0


def outage(path, asked, stopped):
    asked, stopped = int(asked), int(stopped)
    rows = list(read(path))
    failed = [row for row in rows if not row["ok"]]
    after = [row for row in rows if row["at"] + row["took"] >= asked]
    print(f"  The copy took {(stopped - asked) / 1000:.1f} s to stop. {len(after)} requests ended after it was asked to")
    if not failed:
        print("  No request failed")
    else:
        first, last = min(row["at"] for row in failed), max(row["at"] + row["took"] for row in failed)
        print(
            f"  {len(failed)} failed ({100 * len(failed) / len(after):.2f} %), from {(first - asked) / 1000:+.1f} s "
            f"to {(last - asked) / 1000:+.1f} s"
        )
        each = Counter((row["at"] - asked) // 1000 for row in failed)
        worst = ", ".join(f"{second:+d} s: {times}" for second, times in each.most_common(3))
        print(f"  Failures in {len(each)} different seconds, most in {worst}")
    slow = [row for row in after if row["took"] >= 1000]
    print(f"  {len(slow)} took a second or longer, the longest {max(row['took'] for row in after)} ms")


def spread(before, after):
    def counts(path):
        with open(path) as file:
            return {tuple(line.split()[:3]): float(line.split()[3]) for line in file if len(line.split()) == 4}

    old, new = counts(before), counts(after)
    calls = defaultdict(dict)
    for (service, kind, copy), count in new.items():
        calls[service, kind][copy] = count - old.get((service, kind, copy), 0)
    for (service, kind), copies in sorted(calls.items()):
        total = sum(copies.values())
        if total:
            shares = ", ".join(f"copy {copy}: {count:.0f} ({100 * count / total:.0f} %)" for copy, count in sorted(copies.items()))
            print(f"  {service:<20}{kind:<6}{shares}")


def facts(published, saved):
    with open(published) as file:
        booked = [fact for fact in map(json.loads, file) if fact["type"] == "appointment.booked"]
    with open(saved) as file:
        appointments = {line.strip() for line in file if line.strip()}
    told = Counter(fact["subject"] for fact in booked)
    ids = Counter(fact["id"] for fact in booked)
    missing = appointments - told.keys()
    twice = [subject for subject, times in told.items() if times > 1]
    # Facts of a booking that isn't in the database would mean that somebody was told about something that never happened
    invented = told.keys() - appointments
    print(
        f"  {len(appointments)} appointments booked, {len(booked)} facts in Kafka: {len(missing)} missing, "
        f"{len(twice)} published twice, {len(invented)} about nothing"
    )
    return bool(missing or twice or invented or max(ids.values(), default=0) > 1 or not appointments)


if __name__ == "__main__":
    commands = {"morning": morning, "race": race, "outage": outage, "spread": spread, "facts": facts}
    if len(sys.argv) < 2 or sys.argv[1] not in commands:
        sys.exit(__doc__)
    sys.exit(1 if commands[sys.argv[1]](*sys.argv[2:]) else 0)
