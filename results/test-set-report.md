# Test set report

Generated 2026-12-24T10:04:44.559130Z from the stored results and `test-set/manifest.json` (by `mvn spring-boot:run -Dspring-boot.run.profiles=measure -Dspring-boot.run.arguments=--test-set`). Measured 25 of 31 files. Read by the model on 2026-12-24 (UTC). No field values appear here.

- firstReading: gemini-3.5-flash-lite, thinking minimal, one retry after 2 s, 20 s per call
- secondReading: gemini-3.8-flash, thinking low, 60 s per call, only if a field is LOW or fails validation

A field is **correct** if it matches the expected value (spacing ignored; postal code and supply number by their digits), or is empty where the manifest expects it empty. **Confidently wrong**: wrong, HIGH confidence and not highlighted. **Highlighted**: of the wrong and missing values, those the page marks for checking (a bill the model could not read counts as highlighted: the card says so).

## Key numbers

| | |
|---|---|
| Confidently wrong | **1 field(s) in 1 file(s)** |
| Wrong or missing values highlighted | 0 of 1 |
| False alarms (right values highlighted) | 0 |
| Refused files answered with the expected code | 5 of 5 |
| Crashes (UNEXPECTED) | 0 |
| Log lines holding a bill value | 0 |
| Model calls, cost | 23, EUR 0.02130710 |

## Bills, by category

| Category | Files | Correct | Wrong | Missing | Confidently wrong | Highlighted | False alarms |
|---|---|---|---|---|---|---|---|
| blur-light | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| blur-heavy | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| rotated-90 | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| rotated-180 | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| skewed-10 | 1 | 4 | 1 | 0 | 1 | 0 of 1 | 0 |
| dark | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| low-resolution | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| jpeg-quality-10 | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| glare | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| pages-swapped | 2 | 10 | 0 | 0 | 0 | 0 of 0 | 0 |
| corner-cut | 1 | 5 | 0 | 0 | 0 | 0 of 0 | 0 |

## Bills, by file

| File | Expected | Outcome | Correct | Wrong | Missing | Confidently wrong | Not highlighted | Notes |
|---|---|---|---|---|---|---|---|---|
| sample_1/blur-light | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_1/blur-heavy | all 5 values | read, 2 call(s) | 5 | 0 | 0 |  |  |  |
| sample_1/rotated-90 | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_1/rotated-180 | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_1/skewed-10 | all 5 values | read, 1 call(s) | 4 | 1 | 0 | fullName | fullName |  |
| sample_1/dark | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_1/low-resolution | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_1/jpeg-quality-10 | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_1/glare | all 5 values | read, 2 call(s) | 5 | 0 | 0 |  |  | The spot falls on the payment totals, above the supply details. |
| sample_1/pages-swapped | all 5 values | read, 2 call(s) | 5 | 0 | 0 |  |  | The values are on what is now page 2. |
| sample_2/blur-light | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_2/blur-heavy | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_2/rotated-90 | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_2/rotated-180 | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_2/dark | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_2/low-resolution | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_2/jpeg-quality-10 | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  |  |
| sample_2/corner-cut | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  | The cut covers the payment-code box, not the five fields. |
| sample_2/glare | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  | The spot falls on the consumption chart, below the holder block. |
| sample_2/pages-swapped | all 5 values | read, 1 call(s) | 5 | 0 | 0 |  |  | The values are on what is now page 2. |

## Files that should be refused

| File | Expected | Answer | Clean |
|---|---|---|---|
| negative/password-protected | PDF_PASSWORD_PROTECTED | 422 PDF_PASSWORD_PROTECTED | yes |
| negative/corrupted | PDF_UNREADABLE | 422 PDF_UNREADABLE | yes |
| negative/empty | EMPTY_FILE | 400 EMPTY_FILE | yes |
| negative/text-renamed | UNSUPPORTED_FILE_TYPE | 415 UNSUPPORTED_FILE_TYPE | yes |
| negative/photo-heic | UNSUPPORTED_FILE_TYPE | 415 UNSUPPORTED_FILE_TYPE | yes |

## Not measured yet (6)

sample_1/corner-cut, sample_1/page-2-only, sample_2/skewed-10, sample_2/page-2-only, negative/blank-page, negative/invoice-not-a-bill
