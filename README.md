# billform: Greek electricity bill → auto-filled contract form

billform reads Greek household electricity bills (PDF, JPG or PNG) with a vision language model
(Google Gemini) and fills in a contract form: the holder's name, the supply address, postal code,
city or area, and the supply number (αριθμός παροχής). It works from the image of the page, with no
template per supplier: it is designed to work with bills from any Greek supplier, but the published
measurements cover only two fictional bills and copies of them. The form highlights the fields the model was
unsure of or that fail a check; the operator compares the form with the bill shown beside it, corrects it and
submits. Every model call is measured: on the two fictional sample bills, all 10 fields came out right,
with one call per bill, 3.2 and 1.8 seconds, and about €0.0013 per bill. On the 20 of 24 harder copies of
them measured so far, 99 of 100 fields came out right; the wrong one was not highlighted. A check for that
error has been added since, covered by tests but not yet measured with the model (see
[Measured results](#measured-results)). Each submission records which fields the operator changed, so that
accuracy in real use can be measured without logging any personal data.

![The split view: the bill on the left, the pre-filled form on the right](docs/screenshots/4-split-view-light-1440.png)

*All screens, light and dark: [docs/screenshots](docs/screenshots/index.html). The bills shown are fictional
samples, watermarked "SAMPLE - NOT A REAL BILL".*

## Getting started

### 1. What you need

- **Java 21 or newer** (a JDK, tested with 21 and 26). Check with `java -version`.
- **Maven 3.9 or newer** (tested with 3.9.16). Check with `mvn -v`. The project has no Maven wrapper.
- **macOS, Linux or Windows.** It should run wherever Java 21 does, but has been run only on macOS so far. The commands below are for a terminal on
  macOS or Linux; the Windows PowerShell versions follow them where they differ.
- **Nothing else to install:** no Docker and no database server. Submissions go to an embedded H2
  database, a single file the app creates in `data/`.
- **Git**, to get the code.

### 2. Get the code

```bash
git clone https://github.com/MrYosemite/billform.git
cd billform
```

### 3. Get a Gemini API key

Google's own steps are on [Using Gemini API keys](https://ai.google.dev/gemini-api/docs/api-key). In short:

1. Open [Google AI Studio](https://aistudio.google.com), sign in with a Google account and accept the
   terms of service. A new user gets a default Google Cloud project and an API key automatically. (If
   your account already has Google Cloud projects, AI Studio creates none: import one of your projects
   first, under Dashboard > Projects > *Import projects*.)
2. Open the **API Keys** page. If a key is listed, copy it; otherwise click **Create API key** and copy the
   new key.
3. No billing account is needed to create a key: the free tier is enough for the sample bills. Billing is
   only for the paid tier.

Two things to know before you use real bills:

- On the free tier, Google may use what you send to improve its products, and human reviewers may read
  it. Do not upload real customers' bills on a free key.
- Real customers' bills need the paid tier, and an app offered to users in the EEA (Greece included)
  may use only paid services. See the [Gemini API Additional Terms](https://aistudio.google.com/docs/terms).

The app works without a key too: everything except the automatic reading (see
[step 7](#7-without-a-key)).

### 4. Put the key and the passwords in `.env`

```bash
cp .env.example .env
```

On Windows PowerShell: `Copy-Item .env.example .env`.

Open `.env` in any text editor and fill it in. This is what `.env.example` holds:

```bash
# Copy to .env and fill in. .env is git-ignored.
# Load it into your shell before running:  set -a; source .env; set +a
# Only the key of the provider chosen in app.model.provider is needed.
GEMINI_API_KEY=
ANTHROPIC_API_KEY=
# Login. A password left empty is generated at startup and printed once in the log (demo only).
BILLFORM_ADMIN_USER=admin
BILLFORM_ADMIN_PASSWORD=
BILLFORM_OPERATOR_USER=operator
BILLFORM_OPERATOR_PASSWORD=
```

| Variable | Required? | Default | What it does |
|---|---|---|---|
| `GEMINI_API_KEY` | For automatic reading | empty: bills are not read, the form is filled by hand | Your key from step 3. Both models the app uses are Gemini models. |
| `ANTHROPIC_API_KEY` | No | empty | Only if you switch the reading to Claude (see [Which model reads the bills](#which-model-reads-the-bills)). |
| `BILLFORM_ADMIN_USER` | No | `admin` | Login name of the admin, who can also open the Submissions tab. |
| `BILLFORM_ADMIN_PASSWORD` | No | generated at every start | The admin's password: at least 12 characters and at most 72 bytes (a Greek letter takes two). |
| `BILLFORM_OPERATOR_USER` | No | `operator` | Login name of the operator, who reads bills and submits forms. |
| `BILLFORM_OPERATOR_PASSWORD` | No | generated at every start | The operator's password, with the same rules. |

For example: `GEMINI_API_KEY=AIza...` with your own key after the `=`, and no spaces around it. If a
password has spaces or any of `$ " ' \` in it, put it in single quotes: `BILLFORM_ADMIN_PASSWORD='my pass$word'`.

A password left empty is generated when the app starts and printed once in its log (step 5). It changes
at every start. That is fine for a demo, not for anything else.

**Keep the key secret.** `.env` is listed in `.gitignore`, so git never commits it: never commit it
yourself, and never put the key in the code or in `application.yml`. The app reads the key only from
the environment.

The app does not read `.env` by itself: load it into the terminal you will start the app from. Do this
again in every new terminal.

macOS or Linux (bash or zsh):

```bash
set -a; source .env; set +a
```

Windows PowerShell:

```powershell
Get-Content .env | Where-Object { $_ -match '^\s*[A-Za-z_]+=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    Set-Item -Path "env:$($name.Trim())" -Value $value.Trim().Trim("'")
}
```

This loader was tested with PowerShell 7 (on macOS), not yet on Windows itself.

Alternatively, on any system, set the variables in your system's environment settings, or in your IDE's
run configuration.

### 5. Run it

```bash
mvn spring-boot:run
```

The first run downloads the dependencies, which takes a few minutes. The app is ready when the log
shows a line ending in:

```text
Started BillFormApplication in 2.1 seconds (process running for 2.3)
```

A few lines above it, the log says where the database is, and, for every password you left empty, the
generated one (replaced by `********` here):

```text
Submissions are saved in the database at /…/billform/data/billform-db.mv.db
BILLFORM_ADMIN_PASSWORD is not set: user 'admin' gets the generated password ******** (for the demo only; set it in .env)
BILLFORM_OPERATOR_PASSWORD is not set: user 'operator' gets the generated password ******** (for the demo only; set it in .env)
```

Then open <http://localhost:8080> in your browser. To stop the app, press Ctrl+C in its terminal.

In PowerShell, put quotes around any argument that starts with `-D` (as the commands below do): without
them, PowerShell splits it at the dot.

### 6. Use it

1. **Log in** as `admin` or `operator` (or the names you set in `.env`). The page is in Greek; the
   **EL / EN** switch at the top right changes the language, and the sun and moon buttons switch between
   light and dark.
2. **Add bills:** drag them onto the page, or click *Choose files*, then *Read the bills*. PDF, JPG or
   PNG; up to 10 files at once, 20 MB each. To try it, use the two fictional bills in `samples/`. Once
   there are cards on the page, *+ Add bills* opens the upload again.

   ![The empty page, ready for bills](docs/screenshots/2-empty-light-1440.png)

3. **Wait for the reading.** In our measurements a bill took 1.7 to 6.0 seconds; a second reading can
   add up to a minute; two are read at a time, and a bar shows the
   progress. Every bill gets a card. A bill that cannot be read still gets one, to fill in by hand. The
   same file chosen twice is read once.
4. **Compare the bill with the form.** In a window 1200 px wide or wider, the bill is on the left and the
   form on the right; *Hide bill* gives the form the whole width. In a narrower window, *Review bill*
   opens the bill in a window of its own.
5. **Fix the highlighted fields.** An **amber** field is one to check: the model was not sure of it, it
   does not look right (for example, a postal code that is not 5 digits), or the mailing address on the
   bill names another area. The note under the field says why. A **red** field is one the server refused
   when you submitted: correct it and submit again.

   ![A card with one field to check](docs/screenshots/3-card-highlighted-light-1440.png)

6. **Submit.** The card shows a short reference for the submission, with a button to copy it.
7. **Next bill:** use the arrows above the card, or the left and right arrow keys. After the last one,
   the page lists the references of everything submitted.
8. **Duplicate warning.** If the form repeats an earlier submission (the same details, the same supply
   for another holder or address, or a supply number one digit away from an earlier one for the same
   holder and street, which is probably a typing mistake), the card says so, both when the bill is read
   and when you submit. Check the supply number against the bill: if it was a mistake, correct it; if
   the repeat is right (for example, a new holder at the same supply), click *Submit anyway*. An admin
   also sees the earlier submission's reference, date and holder.

   ![The duplicate warning](docs/screenshots/6-duplicate-409-light-1440.png)

9. **Submissions tab (admin only):** every submission, newest first, with who entered it and which fields
   were corrected.

### 7. Without a key

If `GEMINI_API_KEY` is not set, the app starts anyway, and its log says:

```text
GEMINI_API_KEY is not set: bills will not be read automatically
```

Everything else works: log in, add bills, see each bill beside its form, fill the form in by hand,
validation and highlights, the duplicate check, submitting, and the Submissions tab. Each card says
*The bill could not be read automatically: Automatic reading is not set up on this server. Fill in the
form by hand.*

### 8. Troubleshooting

| What you see | What it means | What to do |
|---|---|---|
| The log says `GEMINI_API_KEY is not set`, and every card says *Automatic reading is not set up on this server* | The app started without the key | Check that `.env` has the key, load it again (step 4) in the same terminal, and restart the app |
| *The daily limit for automatic reading is used up* | The free tier's daily quota is spent (Gemini answered HTTP 429) | Fill in the forms by hand, or try again the next day; or use a paid key |
| *The reading service is not available right now* | Gemini is overloaded (HTTP 503). The app already tried again once | Wait a minute and choose the same file again: its card is replaced, unless you have started typing in it |
| The app stops at startup with `Port 8080 was already in use` | Another program uses port 8080 | Stop that program, or start this one on another port: `mvn spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"`, then open <http://localhost:8081> |
| *Create API key* is unavailable, with *You do not have permission to create a key in this project* | Your Google account lacks the rights on that Cloud project | Ask the project's administrator for a role that may create keys, such as Project Editor |
| You lost a generated password | Generated passwords are not stored | Restart the app to get new ones, or set your own in `.env` and load it again |
| The app stops at startup with `BILLFORM_..._PASSWORD is too short` (or `too long`) | A password in `.env` breaks the length rules | Use 12 characters or more, at most 72 bytes; or leave it empty |
| The login says *Wrong username or password* although the password is right | After 5 wrong passwords in a row, that user is locked for 5 minutes | Wait 5 minutes |
| You want to start again with no submissions | They are in `data/billform-db.mv.db` | Stop the app, delete the `data/` folder, and start it again: the database is created again, empty |

## Measured results

Every model call logs its model, latency, tokens and cost (never anything read from the bill), and the
measurement runner writes one result file per bill. On the two fictional sample bills, with the
settings the app uses (`gemini-3.5-flash-lite`, thinking minimal):

| Bill | Fields right | Model calls | Time | Cost |
|---|---|---|---|---|
| `sample_1.pdf`: text PDF, 2 pages | 5 / 5 | 1 | 3.2 s | €0.0014 |
| `sample_2.pdf`: scanned (image only), 2 pages | 5 / 5 | 1 | 1.8 s | €0.0013 |

Two bills are a small sample: they show that the pipeline works end to end and what a reading costs, not
how accurate it is on real bills from every supplier. The corrections recorded on each submission
can measure that in real use. Measured on 26 December 2026; the files are
[results/sample_1.json](results/sample_1.json) and [results/sample_2.json](results/sample_2.json). Times vary
from run to run: the same bills took [3.8 s](https://github.com/MrYosemite/billform/blob/69b0cfb/results/sample_1.json) and [5.6 s](https://github.com/MrYosemite/billform/blob/69b0cfb/results/sample_2.json) on
17 December, with the same fields right.

All the runs below used Gemini's free tier. What they say about a model being unavailable holds for these
runs on these dates only.

### Harder copies of the samples

A script makes 12 harder copies of each sample. **20 of the 24 were measured, on 24 December 2026**, one
stored reading each: 99 of 100 fields right. Two bills and their copies are a small sample. Each cell links to
its result file and shows the fields right and the time, retries included.

| Variant | `sample_1` | `sample_2` |
|---|---|---|
| Light blur | [5 / 5](results/test-set/sample_1_blur-light.json), 2.1 s | [5 / 5](results/test-set/sample_2_blur-light.json), 1.7 s |
| Heavy blur | [5 / 5](results/test-set/sample_1_blur-heavy.json), 5.0 s | [5 / 5](results/test-set/sample_2_blur-heavy.json), 2.9 s |
| Turned 90° | [5 / 5](results/test-set/sample_1_rotated-90.json), 2.6 s | [5 / 5](results/test-set/sample_2_rotated-90.json), 2.1 s |
| Upside down | [5 / 5](results/test-set/sample_1_rotated-180.json), 4.7 s | [5 / 5](results/test-set/sample_2_rotated-180.json), 4.3 s |
| Skewed 10° | [4 / 5](results/test-set/sample_1_skewed-10.json), 1.8 s | not measured |
| Dark | [5 / 5](results/test-set/sample_1_dark.json), 2.7 s | [5 / 5](results/test-set/sample_2_dark.json), 2.6 s |
| Low resolution (600 px) | [5 / 5](results/test-set/sample_1_low-resolution.json), 2.3 s | [5 / 5](results/test-set/sample_2_low-resolution.json), 1.8 s |
| JPEG quality 10 | [5 / 5](results/test-set/sample_1_jpeg-quality-10.json), 3.7 s | [5 / 5](results/test-set/sample_2_jpeg-quality-10.json), 2.4 s |
| Top-right corner cut off | not measured | [5 / 5](results/test-set/sample_2_corner-cut.json), 2.9 s |
| Glare | [5 / 5](results/test-set/sample_1_glare.json), 6.0 s | [5 / 5](results/test-set/sample_2_glare.json), 2.3 s |
| Page 2 only (no holder details on it) | not measured | not measured |
| Pages swapped | [5 / 5](results/test-set/sample_1_pages-swapped.json), 5.5 s | [5 / 5](results/test-set/sample_2_pages-swapped.json), 2.6 s |

- **The one wrong field was not highlighted.**
  - *Found:* on the skewed copy of `sample_1` the model gave a number, `300000111222`, as the holder's name, with
    HIGH confidence. No check caught it, so only the operator's own comparison with the bill would. That
    result is kept in [results/before-name-fix/](results/before-name-fix/sample_1_skewed-10.json).
  - *Fixed:* a name with no letters, or with more digits than letters, now fails validation, so it is highlighted
    and asks for a second reading (`FullNameValidator`).
  - *After the fix:* tests cover the new check with this same value, but the copy has not been read again by the
    model: the runs of 25 and 26 December stopped before reaching it. The table shows the result from before
    the fix.
- **The same file can be read differently twice.** On the first try at that copy the app asked for a second
  reading, which failed; on the next try the model was sure of its answer, and that is the stored result.
- **The four missing copies are probably harder ones, so 99 of 100 may be flattering.** All four needed the
  second reading, and on 24 December `gemini-3.8-flash` answered with errors until its free daily quota ran out.
  The runner stores nothing for such a file and writes each stop to
  [results/stopped-runs.txt](results/stopped-runs.txt).
- **No result here includes a second reading that worked,** so what it adds is not measured yet.

Of the 7 files that are not readable bills, the 5 that must be refused before any model call (corrupted,
empty, password-protected, and two wrong types) got the expected error, measured on 12 December 2026. The
other 2, a blank page and a shop invoice, go to the model, and are not measured yet for the same reason.
Counts per file: [results/test-set-report.md](results/test-set-report.md).

### Models compared

**Incomplete.** Each setting should read the two samples once, with no second reading. **3 of 6 readings were
measured, on 24 and 25 December 2026**:

| Setting | Bills read | Fields right | Response time | Average cost per bill |
|---|---|---|---|---|
| `gemini-3.8-flash`, thinking medium | 1 of 2 (`sample_1`) | 5 / 5 | 26.5 s | €0.0058 |
| `gemini-3.8-flash`, thinking low | 0 of 2 | not measured | not measured | not measured |
| `gemini-3.5-flash-lite`, thinking minimal | 2 of 2 | 10 / 10 | 2.3 s and 3.0 s | €0.0013 |

One reading of `gemini-3.8-flash` does not support any conclusion about which model is better. In these runs, from
24 to 26 December 2026, it answered once; the other tries ended in errors or a used-up quota
([results/stopped-runs.txt](results/stopped-runs.txt); it leaves out one run on 25 December that was ended by
hand because the computer went to sleep).

Summary: [results/model_comparison.md](results/model_comparison.md); one file per reading in
[results/comparison/](results/comparison/).

### Run and measure it yourself

**Run the tests** (no key needed: every model call is mocked):

```bash
mvn test
```

**Measure again** (needs the key; one model call per bill, unless a field needs a second reading):

```bash
mvn spring-boot:run "-Dspring-boot.run.profiles=measure"
```

It writes `results/sample_*.json` with each field, its accuracy against `samples/reference-values.json`,
latency, tokens and cost. It stops with a clear message, and keeps the earlier files, if the key is missing
or the daily quota is used up. Adding `"-Dspring-boot.run.arguments=--compare"` reads the samples with three
settings instead (at least six requests, so it is never the default) and writes `results/model_comparison.md`.

**Harder copies and files that are not bills:** build and measure them as [test-set/README.md](test-set/README.md)
says (`make_test_set.py`, then the measure profile with `--test-set`).

## Which model reads the bills

- **gemini-3.5-flash-lite** (thinking minimal) makes the first reading of each bill.
- **gemini-3.8-flash** (thinking low) reads a bill again only when a field has LOW confidence or fails
  validation, and replaces only those fields. A bill costs at most three calls: the first reading, one
  retry, one second reading.
- **Claude is a configuration switch.** `AnthropicBillExtractor` is implemented and tested with a mocked
  SDK client. Set `app.model` to `provider: anthropic`, `name: claude-haiku-5-5`, `effort: low` and set
  `ANTHROPIC_API_KEY`; no code changes. Running the comparison on it would show whether a model this
  cheap reads the bills well enough, or a larger one (such as `claude-sonnet-5-5`) is needed. The second reading stays on Gemini unless
  `app.model.second-reading` is changed or removed.

## Architecture

Ports and adapters: `domain` and `application` know nothing of Spring, vendors or files (a test enforces
the domain's imports). The model, the documents and the storage are behind interfaces.

```mermaid
flowchart LR
    Page["index.html + app.js<br/>(login: Spring Security)"] -->|"POST /api/readings"| RC[ReadingController]
    Page -->|"POST, GET /api/submissions"| SC[SubmissionController]
    Runner["MeasurementRunner<br/>(profile measure)"] --> EB
    RC --> EB[ExtractBillUseCase]
    EB --> DP["DocumentPreprocessor<br/>PdfConverter / ImageConverter"]
    EB --> BR[BillReader]
    BR --> RT[RetryingBillExtractor] --> MT["MeteredBillExtractor<br/>latency, tokens, cost"]
    MT --> GE[GeminiBillExtractor]
    MT -.->|"one setting"| AN[AnthropicBillExtractor]
    BR --> V["FormValidator<br/>+ address cross-check"]
    RC --> PS[PriorSubmissions]
    SC --> SF[SubmitFormUseCase] --> V
    SF --> REPO[("JdbcSubmissionRepository<br/>H2, data/billform-db")]
    SF --> PS --> REPO
```

| Package | Holds |
|---|---|
| `domain` | Immutable records: the form, a reading, a submission, costs. No framework imports |
| `application` | Use cases (`ExtractBillUseCase`, `SubmitFormUseCase`), `BillReader`, ports |
| `extraction` | Gemini and Anthropic adapters, retry and metering decorators, factory |
| `document` | PDF and image → page images sized for the model |
| `validation` | Field validators and the supply/mailing address cross-check |
| `pricing` | Price list and cost per call |
| `persistence` | Submissions in the database (Spring Data JDBC, schema by Flyway) |
| `web` | REST controllers, request/response records, error handling; the page in `static/` |
| `measurement` | The runner that rewrites `results/` |
| `config` | Spring wiring and `@ConfigurationProperties`, validated at startup |

## Design decisions and patterns

| Pattern | Problem it solves here | Rejected alternative |
|---|---|---|
| **Ports and adapters** | Swap the model vendor or storage without touching the use cases; test them with no network | Services calling the SDKs directly |
| **Strategy + Adapter** (`BillExtractor`) | Gemini and Anthropic SDKs differ completely; the app needs one `extract(pages)` | `if (provider == …)` inside the reader |
| **Factory** (`BillExtractorFactory`) | Builds client, adapter and meter from settings; the runner needs several models at once | One Spring bean per provider with `@Conditional` |
| **Decorator** (`RetryingBillExtractor`, `MeteredBillExtractor`) | One retry with backoff and per-call logging of latency, tokens and cost, the same for every vendor | Retry and logging copied into each adapter; Spring Retry/AOP (hidden, extra dependency) |
| **Strategy** (`DocumentConverter`) | PDF and images need different conversion; the type is detected from the content, not the name | A switch on the file extension |
| **Composite** (`FormValidator`) | One validator per field rule, run together, used for both readings and submissions | One large `validate` method |
| **Bulkhead** (`ReadingSlots`) | Each reading is a paid model call and a decoded image in memory; the page's limit of two at a time can be bypassed by posting to the API directly, so the server allows each user two at once and answers 429 beyond that | A rate-limiting library (Resilience4j, Bucket4j) for one semaphore per user; one limit for the whole app, which would let one operator hold up another |
| **Repository** (`SubmissionRepository`) | The use cases save and look up without knowing the database; H2 now, PostgreSQL later, same port | JPA (an ORM for one flat table); SQL in the use case |

Other choices:

- **Errors are RFC 9457 problem details** (`@RestControllerAdvice`), Spring's own errors included:
  415 type, 413 size, 422 unreadable file or invalid form (with issues per field), 429 too many readings at
  once, 503 model failure.
- **The server decides what to highlight:** LOW confidence or a validation issue. The page only shows it.
- **No personal data in logs:** each call logs model, latency, tokens, cost and success/failure; a
  submission logs only the names of the changed fields; a refused repeat logs the staff username and the
  earlier reference, never the values.
- **Stateless submit:** the page sends back what the model proposed with the final form, so the server
  holds nothing between reading and submit. A client could misreport it; that only skews the accuracy
  statistics.
- **Prices are configuration** with their source and date, and a warning once a price has expired.
- **Duplicates:** the supply number identifies a supply; the name never does. A form with the same five
  fields as a saved one (after the usual clean-up), the same supply number with another holder or address,
  or the same holder and street with a supply number one digit apart (a likely typo) is flagged on its card
  when the bill is read, and refused with 409 on submit until the user confirms; the submission then
  records which one it repeats. The same holder with another supply, or namesakes in one building, are not
  duplicates. Every check is a lookup by supply number (the typo check looks up the 99 numbers one digit
  apart in one indexed query), never by name. Only an admin sees the earlier reference, date and holder;
  an operator gets the warning alone, and each refusal is logged with the username, so the check cannot
  quietly be used to look up saved data. The check and the save run under one lock, so two submits of the
  same bill at the same moment cannot both pass (one server; several would need a database lock).
- **H2 is for the demo.** Production would use PostgreSQL behind the same `SubmissionRepository` port,
  with the same Flyway schema and the index on `supply_number_normalized`.

## Why there is a login

The app handles personal data: name, address and supply number. The Submissions view shows all of it, so
access is limited by role, and each submission records who entered it (GDPR: access control and
accountability).

- **OPERATOR** reads bills and submits; **ADMIN** can also open the Submissions view (`GET
  /api/submissions`, any method but POST). Users come from environment variables, kept in memory as BCrypt
  hashes; there is no sign-up or password reset. A configured password needs at least 12 characters; five
  wrong passwords in a row lock that user for five minutes (which also keeps the real user out meanwhile).
- Everything but the login page and static files needs a login. The API answers 401 (not logged in) and
  403 (wrong role, or a missing CSRF token) as problem details. CSRF protection is on: the page sends the
  token from a cookie in a header. Sessions end after 30 minutes.
- **CSRF trade-off:** the token is sent plain, not masked per response. Masking defends against BREACH,
  which needs compressed HTTPS responses that reflect attacker input; this app turns no compression on
  and serves its token only through a cookie, so plain keeps the page script simple. Production behind a
  compressing proxy would use Spring's masked (XOR) token handler.
- **Content-Security-Policy:** only the app's own scripts and styles run, with no inline script, and no
  other site may frame the app. The bill viewer shows the user's own file from a `blob:` URL.
- **A locked user gets the same answer as a wrong password,** so the answer does not tell a guesser which
  usernames exist; the message says that 5 failures lock the login for 5 minutes.
- **Production** would use the company's SSO (OIDC or SAML) with MFA instead of users in configuration.

## Limitations

- **Two areas on one bill.** When the supply address and the mailing address name different areas, the
  app does not choose between them: it fills in the supply address and flags the conflict for the user.
- **Free tier vs paid tier.** The demo runs on Gemini's free tier, where Google may use inputs to
  improve its products and human reviewers may read them. Real customers' bills need the paid tier, under
  which prompts and responses are not used to improve Google's products, and an app offered to users in
  the EEA (Greece included) may use only paid services
  ([Gemini API Additional Terms](https://aistudio.google.com/docs/terms), effective 23 March 2026).
- **Waiting time.** Worst case about 100 s: two Flash-Lite timeouts (20 s each), the 2 s backoff and a
  3.8 Flash timeout (60 s).
- **Supply-number check** is the shape only (11 digits, or 12). Another 11- or 12-digit number on the bill
  would pass.
- **Address cross-check** compares words and allows abbreviations and added endings (ΘΕΣΣΑΛΟΝΙΚΗ /
  ΘΕΣΣΑΛΟΝΙΚΗΣ); a changed stem (ΑΝΑΡΓΥΡΟΙ / ΑΝΑΡΓΥΡΩΝ) counts as different and is flagged.
- **Prices do not update themselves.** gemini-3.8-flash doubles in price on 1 January 2027; the log warns
  after its price's last day.
- **Failed calls have no cost** in the logs, though a provider may still bill them.
- **Submissions are kept forever** in `data/billform-db.mv.db`. Production needs a retention policy and
  deletion on request.
- **The Submissions view is a demo.** It lists every submission to any admin, with no search or paging;
  fine for the demo, not for real volumes.
- **Cookies are not marked Secure.** The demo runs on plain HTTP on localhost; production needs HTTPS, and
  then the session and CSRF cookies marked Secure.
- **HEIC photos are refused** (415, "unsupported file type"). Java cannot read HEIC without a native
  library, and sending it to Gemini as it is would skip the app's own image checks and break the Claude
  switch. An iPhone's Safari should send JPEG, because the page's file picker
  doesn't list HEIC; this has not been tested on a phone.
- **Cards live in the page.** A reload, or a session that ends after 30 idle minutes, clears the cards not
  yet submitted. Production would keep them on the server until they are submitted.
- **No floor or apartment field.** Two flats in one building differ only by supply number. Production would
  add the field.

## Why 10 files in the demo

One upload takes at most 10 bills, read two at a time (`app.upload.max-files` and `app.upload.max-parallel`;
the page asks the server for both). The demo runs on Gemini's free-tier daily quota, and every file is held
and sent from the browser (10 × 20 MB is already 200 MB in the tab).

In production, an interactive mode would take up to about 50 files, with more parallel calls on the paid
tier. For 1,000 or more there would be a batch mode: upload a folder or a zip, the files go to a queue,
background workers read them (through the Gemini Batch API where waiting is fine), and the cards wait in a
shared "to review" list that several operators work through, with the same highlights and bill viewer as
the demo. A card is claimed by the operator who opens it, so two people never review the same card; a claim
not finished within 10 minutes is released. That takes two columns on the card's row (`claimed_by`,
`claimed_at`). The demo doesn't need it: each operator's cards live only in their own browser, and the
duplicate check catches the same bill submitted twice. Batch mode is not built.

## Known gaps / not tested

- **A second reading that works.** Tests cover it with a scripted model; no stored result
  includes one that worked. `gemini-3.8-flash` answered once in our runs, in the model comparison and not as a
  second reading (see [Measured results](#measured-results)).
- **The name check on the skewed copy that led to it.** Tests cover it; the copy has not been read again since.
- **The lock on a card while it submits** was not observed in a browser: the answer comes back too fast.
- **A real network timeout.** Tests use the retryable error the adapters raise on a timeout, not a slow
  server.
- **Real phone photos and scans.** The results here cover only the fictional sample bills, copies of them generated
  by a script, and generated files that are not bills. They say nothing about photos taken with a phone.

## Next steps

1. Measure accuracy on many more bills, from different suppliers, as photos and scans; the recorded
   corrections can give this data from real use.
2. Measure an alternative model for the second reading: it depends on `gemini-3.8-flash`, which was mostly
   unavailable in our runs ([results/stopped-runs.txt](results/stopped-runs.txt)).
3. Move to a paid Gemini project before any real customer bill.
4. Retention and deletion for submissions; PostgreSQL and SSO for production.
5. Run the same bills on Claude to compare vendors, now a configuration change.

## License

Source-available for evaluation only, not open source: see [LICENSE](LICENSE).
