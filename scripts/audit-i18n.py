#!/usr/bin/env python3
"""Audita chaves de strings nos módulos i18n (moko-resources)."""
import re
import glob
import collections

MODS = ["i18n", "i18n-aniyomi", "i18n-at"]

data = {}
for m in MODS:
    files = glob.glob(f"{m}/src/commonMain/moko-resources/base/strings.xml")
    if not files:
        data[m] = None
        continue
    txt = open(files[0], encoding="utf-8").read()
    keys = re.findall(r'<string name="([^"]+)"', txt)
    plur = re.findall(r'<plurals name="([^"]+)"', txt)
    data[m] = {"strings": keys, "plurals": plur, "total": len(keys) + len(plur)}

for m, d in data.items():
    if d is None:
        print(f"{m}: SEM base/strings.xml")
        continue
    counter = collections.Counter(d["strings"])
    dup = [k for k, c in counter.items() if c > 1]
    print(f"{m}: strings={len(d['strings'])} plurals={len(d['plurals'])} total={d['total']} duplicatas_internas={len(dup)}")
    if dup:
        print("   dups:", dup[:15])

sets = {m: set(d["strings"]) for m, d in data.items() if d}
names = list(sets)
for i in range(len(names)):
    for j in range(i + 1, len(names)):
        a, b = names[i], names[j]
        inter = sets[a] & sets[b]
        print(f"sobreposição {a} ∩ {b}: {len(inter)} chaves")
        if inter:
            print("   ex:", sorted(list(inter))[:10])
