#!/usr/bin/env python3
"""Generate the embedded models.json resource from the census-0185
source JSONs. Pins are copied field-for-field; a gate test asserts
byte-equality of sizeBytes/sha256/downloadURL/modelFile against the
sources. Usage: gen_models.py <model-entries.json> <gate-families.json> <out>"""
import json, sys

KEEP = ["id", "name", "version", "tagline", "description", "license",
        "minMacOS", "status", "sizeBytes", "sha256", "downloadURL",
        "sourceURL", "modelFile", "ollamaTag", "cluster"]

def main():
    entries_path, gates_path, out_path = sys.argv[1:4]
    entries = json.load(open(entries_path, encoding="utf-8"))
    gates = json.load(open(gates_path, encoding="utf-8"))
    assert len(entries) == 40, f"expected 40 pinned entries, got {len(entries)}"
    assert len(gates) == 6, f"expected 6 gated families, got {len(gates)}"
    models = []
    for e in entries:
        m = {k: e.get(k) for k in KEEP}
        assert isinstance(m["sizeBytes"], int) and m["sizeBytes"] > 0, e["id"]
        assert len(m["sha256"]) == 64, e["id"]
        assert m["downloadURL"].startswith("https://"), e["id"]
        assert m["modelFile"] and "/" not in m["modelFile"], e["id"]
        models.append(m)
    gated = [{"family": g["family"], "maker": g["maker"],
              "license": g["license"], "reason": g["reason"]} for g in gates]
    doc = {"generatedFrom": "model-entries.json + gate-families.json "
                            "(census 0185, 2026-12-26)",
           "models": models, "gated": gated}
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(doc, f, ensure_ascii=False, indent=1, sort_keys=False)
        f.write("\n")
    print(f"models.json: {len(models)} pinned + {len(gated)} gated -> {out_path}")

if __name__ == "__main__":
    main()
