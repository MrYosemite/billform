# Model comparison

Written from the files in `results/comparison/` (by `mvn spring-boot:run -Dspring-boot.run.profiles=measure -Dspring-boot.run.arguments=--compare`). Measured 3 of 6 readings, on 2026-12-24 to 2026-12-25 (UTC).

Each setting reads each fictional sample bill at most once, so this is a very small sample: it shows whether a setting can read these bills, what it costs and roughly how long it takes, not how accurate it is on real bills. There is no second reading here. Runs that stopped because the service failed are in `stopped-runs.txt`.

## By setting

| Setting | Model, thinking | Bills read | Fields right | Response time per bill | Failed attempts before an answer | Average cost per bill |
|---|---|---|---|---|---|---|
| A_flash-3.8_medium | gemini-3.8-flash, medium | 1 of 2 | 5 of 5 | 26.5 s | 0 | EUR 0.005783 |
| B_flash-3.8_low | gemini-3.8-flash, low | 0 of 2 | | | |  |
| C_flash-lite-3.5_minimal | gemini-3.5-flash-lite, minimal | 2 of 2 | 10 of 10 | 2.3 s, 3.0 s | 0 | EUR 0.001339 |

Response time is the successful call alone. A failed attempt has no known tokens or cost, so it is only counted.

## By bill

| Result | Fields right | Wrong or missing | Response time | Time with retries and waits | Tokens in / out | Cost |
|---|---|---|---|---|---|---|
| [A_flash-3.8_medium/sample_1](comparison/A_flash-3.8_medium/sample_1.json) | 5 of 5 | none | 26.5 s | 26.8 s | 3043 / 1060 | EUR 0.005783 |
| [C_flash-lite-3.5_minimal/sample_1](comparison/C_flash-lite-3.5_minimal/sample_1.json) | 5 of 5 | none | 2.3 s | 2.4 s | 3043 / 240 | EUR 0.001398 |
| [C_flash-lite-3.5_minimal/sample_2](comparison/C_flash-lite-3.5_minimal/sample_2.json) | 5 of 5 | none | 3.0 s | 3.1 s | 3043 / 189 | EUR 0.001280 |

Output tokens include the model's thinking. Costs are the paid tier's prices, with their source and date in each file.

## Not measured yet (3)

A_flash-3.8_medium/sample_2, B_flash-3.8_low/sample_1, B_flash-3.8_low/sample_2
