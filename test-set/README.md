# Test set

Bills beyond the two sample bills, to see how the reading holds up on harder copies, and how the app answers
files that are not bills. `manifest.json` lists every file, where it comes from and what it should give.

| Folder | What | In git |
|---|---|---|
| `variants/<sample>/` | 12 harder copies of each sample: blur (2 levels), turned 90° and 180°, skewed 10°, dark, low resolution, JPEG quality 10, a corner cut off, glare, page 2 only, pages swapped | No: rebuilt by the script |
| `negative/` | Files that should be refused or recognised as not a bill: blank page, password-protected PDF, corrupted PDF, 0 bytes, a text file named `.pdf`, a shop invoice, a HEIC photo | Yes (no personal data) |
| `private/` | Your own real bills, with their own `private/manifest.json`; their results go to `private/results/` | **Never** |

## Make the generated files

```bash
python3 -m venv .venv
.venv/bin/pip install -r tools/test-set/requirements.txt
.venv/bin/python tools/test-set/make_test_set.py
```

## Measure

Needs `GEMINI_API_KEY` for the files that reach the model; the refused files run without a key and cost
nothing. Each run skips files already measured (unless their bytes changed), and the report is written
again from every stored result.

```bash
set -a; source .env; set +a
mvn spring-boot:run "-Dspring-boot.run.profiles=measure" "-Dspring-boot.run.arguments=--test-set --only=sample_1/ --limit=12"
```

- `--only=prefix,prefix`: only entries whose id starts with one of these (`sample_1/`, `negative/`, `private/`).
- `--limit=N`: read at most N files that need the model in this run (refused files don't count).
- `--force`: measure again files that already have a result.
- A run stops at the first "quota used up" or "service unavailable" answer, to the first reading or the
  second, and stores nothing for that file; the next run starts there. Each stop is a line in
  `results/stopped-runs.txt`. To go on past a file the service keeps failing on, name the others with `--only`.

Results: one JSON per file in `results/test-set/`, and `results/test-set-report.md`, which holds counts and
codes only, never a field's value.

## Adding your own bills

Put the files in `test-set/private/` and describe them in `test-set/private/manifest.json`, with the
values read by hand from each bill (ids get a `private/` prefix in the report):

```json
{
  "entries": [
    {
      "id": "phone-photo-1",
      "file": "phone-photo-1.jpg",
      "category": "phone photo",
      "source": "own bill, photographed on a table",
      "expect": { "values": { "fullName": "…", "streetAddress": "…", "postalCode": "…", "cityArea": "…", "supplyNumber": "…" } },
      "notes": ""
    }
  ]
}
```

A field you leave out of `values` is not judged; list it under `"absent": [...]` if the bill doesn't show
it and the app should leave it empty or highlighted. Everything under `private/` is git-ignored, its results included; the report lists those files by id only.
