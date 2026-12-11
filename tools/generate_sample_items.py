#!/usr/bin/env python3
"""Generate the sample store room items for Bright Future School.

All of this data is made up. The output is a CSV file that the app loads
into its database the first time it starts:

    python3 tools/generate_sample_items.py            # writes app/src/main/assets/sample_items.csv
    python3 tools/generate_sample_items.py --seed 7   # different quantities

The same seed always gives the same file.
"""
import argparse
import csv
import random
import re
from pathlib import Path

# (category, code prefix, [(name, unit, lowest, highest expected quantity)])
# "{a|b|c}" in a name makes one item per option.
CATALOGUE = [
    ("Stationery", "STA", [
        ("A4 copy paper 80 gsm", "ream", 20, 80),
        ("Exercise book {80|120|200} pages", "pcs", 100, 400),
        ("Ballpoint pen {blue|black|red} (box of 50)", "box", 4, 20),
        ("HB pencil (box of 12)", "box", 10, 40),
        ("Eraser", "pcs", 50, 200),
        ("Ruler 30 cm", "pcs", 30, 120),
        ("Glue stick 40 g", "pcs", 30, 150),
        ("Staples 24/6 (box of 1000)", "box", 5, 30),
        ("Whiteboard marker {black|blue|red}", "pcs", 20, 100),
        ("White chalk (box of 100)", "box", 5, 40),
        ("Chart paper", "sheet", 50, 300),
    ]),
    ("Science lab", "LAB", [
        ("Beaker {100|250|500} ml", "pcs", 10, 40),
        ("Test tube 15 x 150 mm", "pcs", 50, 200),
        ("Bunsen burner", "pcs", 5, 20),
        ("Safety goggles", "pcs", 20, 45),
        ("Litmus paper {red|blue} (pack of 100)", "pack", 3, 15),
        ("Thermometer -10 to 110 C", "pcs", 10, 30),
        ("Petri dish 90 mm", "pcs", 20, 100),
        ("Measuring cylinder 100 ml", "pcs", 10, 30),
    ]),
    ("Sports", "SPO", [
        ("Football size {4|5}", "pcs", 4, 15),
        ("Cricket bat", "pcs", 4, 12),
        ("Cricket ball", "pcs", 6, 24),
        ("Netball", "pcs", 4, 12),
        ("Skipping rope", "pcs", 10, 40),
        ("Training cone", "pcs", 20, 60),
        ("Badminton shuttlecock (tube of 12)", "tube", 5, 20),
        ("Whistle", "pcs", 5, 15),
    ]),
    ("Cleaning", "CLN", [
        ("Floor cleaner 5 L", "bottle", 4, 20),
        ("Liquid hand soap 500 ml", "bottle", 10, 60),
        ("Toilet paper", "roll", 100, 400),
        ("Bin bags (roll of 50)", "roll", 10, 40),
        ("Mop head", "pcs", 5, 20),
        ("Broom", "pcs", 5, 15),
        ("Dusters (pack of 10)", "pack", 5, 20),
    ]),
    ("IT and AV", "ITC", [
        ("USB flash drive 32 GB", "pcs", 5, 25),
        ("HDMI cable 3 m", "pcs", 4, 15),
        ("USB keyboard", "pcs", 5, 20),
        ("USB mouse", "pcs", 5, 25),
        ("Printer toner cartridge black", "pcs", 2, 10),
        ("AA battery (pack of 4)", "pack", 10, 40),
        ("Extension lead 4-way", "pcs", 3, 12),
    ]),
    ("First aid", "MED", [
        ("First aid kit", "pcs", 3, 10),
        ("Adhesive plasters (box of 100)", "box", 3, 15),
        ("Crepe bandage 7.5 cm", "roll", 10, 40),
        ("Disposable gloves (box of 100)", "box", 3, 15),
        ("Antiseptic wipes (pack of 50)", "pack", 5, 20),
    ]),
    ("Art", "ART", [
        ("Poster paint 500 ml {red|blue|yellow}", "bottle", 3, 15),
        ("Wax crayons (box of 24)", "box", 10, 40),
    ]),
]


def expand(name):
    match = re.search(r"\{([^}]*)\}", name)
    if not match:
        return [name]
    return [name[:match.start()] + option + name[match.end():]
            for option in match.group(1).split("|")]


def generate(seed):
    rng = random.Random(seed)
    items = []
    for category, prefix, entries in CATALOGUE:
        number = 0
        for name, unit, low, high in entries:
            for full_name in expand(name):
                number += 1
                quantity = rng.randint(low, high)
                if high >= 100:  # big stock is kept in round numbers
                    quantity = round(quantity, -1)
                items.append((f"{prefix}-{number:03d}", full_name, category, unit, quantity))
    return items


def main():
    root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--seed", type=int, default=2026)
    parser.add_argument("--out", type=Path, default=root / "app/src/main/assets/sample_items.csv")
    args = parser.parse_args()

    items = generate(args.seed)
    codes = [item[0] for item in items]
    assert len(set(codes)) == len(codes), "item codes must be unique"
    assert all("," not in field for item in items for field in item[1:4]), "no commas in text"

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f, lineterminator="\n")
        writer.writerow(["code", "name", "category", "unit", "expected_quantity"])
        writer.writerows(items)
    print(f"Wrote {len(items)} sample items to {args.out}")


if __name__ == "__main__":
    main()
