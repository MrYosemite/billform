// The upload page: several bills at once, one card per bill, a file viewer, and the submissions list.
// The server decides what is valid and what to highlight and sends codes; the page shows them in the
// chosen language. Every text from the server or a file name goes in through textContent or value.
"use strict";

const FIELDS = ["fullName", "streetAddress", "postalCode", "cityArea", "supplyNumber"];

const byId = id => document.getElementById(id);

// ---- Messages ---------------------------------------------------------------------------------------
// A message is { key, params, kind } and is turned into text only when shown, so a language change can
// show it again. A parameter may itself be a message ({ key }) or a date ({ iso }).

function text(message) {
  if (!I18N.has(message.key) && message.fallback) {
    return message.fallback;
  }
  const params = {};
  for (const [name, value] of Object.entries(message.params || {})) {
    params[name] = value && value.key ? text(value) : value && value.iso ? I18N.dateTime(value.iso) : value;
  }
  return I18N.t(message.key, params);
}

function show(element, messages, kind) {
  const list = (Array.isArray(messages) ? messages : [messages]).filter(Boolean);
  element.textContent = list.map(text).join(" ");
  element.className = element.className.replace(/\s*\b(ok|error|busy)\b/g, "") + (list.length && kind ? " " + kind : "");
}

/** What a failed call means: the server's code when the page knows it, else the HTTP status. */
function problemMessage({ status, body }) {
  if (status === 0) {
    return { key: "NETWORK" };
  }
  const code = body && body.code;
  if (code && I18N.has(code)) {
    return { key: code, params: body.params || {} };
  }
  if (status === 413 && knownLimits) {
    return { key: "FILE_TOO_LARGE", params: { limit: knownLimits.maxFileSize } };
  }
  if (status === 415) {
    return { key: "UNSUPPORTED_FILE_TYPE" };
  }
  return { key: "HTTP_ERROR", params: { status } };
}

/** A field issue from the server; an unknown code falls back on its English message. */
function issueMessage(issue) {
  return { key: issue.code, params: issue.params || {}, fallback: issue.message };
}

/** The page shows the first 8 characters of a reference; the database and the API keep the whole UUID. */
function shortReference(reference) {
  return reference.slice(0, 8);
}

/**
 * A button that copies the whole reference (the UUID the database finds), while the page shows its
 * first 8 characters. If the clipboard is refused, the whole reference appears next to the button,
 * selected, to copy by hand.
 */
function copyButton(fullReference, labelKey) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = "copy";
  button.dataset.reference = fullReference;
  button.dataset.label = labelKey;
  const idle = () => labelCopyButton(button);
  idle();
  button.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(fullReference);
      button.textContent = I18N.t("copied");
    } catch {
      let shown = button.nextElementSibling;
      if (!shown || !shown.classList.contains("full-reference")) {
        shown = document.createElement("code");
        shown.className = "full-reference";
        shown.textContent = fullReference;
        button.after(shown);
      }
      getSelection().selectAllChildren(shown);
      button.textContent = I18N.t("copyByHand");
    }
    button.removeAttribute("aria-label");
    setTimeout(idle, 2500);
  });
  return button;
}

/** A copy button's resting text, in the current language; also used after a language change. */
function labelCopyButton(button) {
  button.textContent = I18N.t(button.dataset.label);
  button.setAttribute("aria-label", I18N.t("copyReference", { reference: shortReference(button.dataset.reference) }));
}

/** The short reference with its copy button, for lists. */
function referenceElement(fullReference) {
  const box = document.createElement("span");
  box.className = "reference";
  const code = document.createElement("code");
  code.textContent = shortReference(fullReference);
  box.append(code, copyButton(fullReference, "copy"));
  return box;
}

/** An admin gets the earlier reference and date; an operator only the warning. */
function priorMessage(prior) {
  return prior.reference
      ? { key: prior.code, params: { date: { iso: prior.submittedAt }, reference: shortReference(prior.reference), holder: prior.earlierHolder } }
      : { key: prior.code + "_NO_DETAILS" };
}

// ---- Server calls -----------------------------------------------------------------------------------

/** Every call sends the CSRF header. A 401 means the session ended: back to the login page. */
async function call(url, options = {}) {
  let response;
  try {
    response = await fetch(url, { ...options, headers: { ...(options.headers || {}), ...I18N.csrfHeaders() } });
  } catch {
    return { status: 0, body: null };
  }
  if (response.status === 401) {
    location.assign("/login.html?expired");
    return new Promise(() => {});
  }
  let body = null;
  try {
    body = await response.json();
  } catch {
    // No JSON body (204, or a proxy's error page): the status says enough.
  }
  return { status: response.status, body };
}

// ---- Page status ------------------------------------------------------------------------------------

const statusLine = byId("status");
let statusMessages = null;
let statusKind = null;

function say(messages, kind) {
  statusMessages = messages;
  statusKind = kind;
  show(statusLine, messages || [], kind);
  // Beside the cards one ordinary message is cut to one row (the whole text on hover); an error, or
  // more than one message, wraps, so nothing that matters is hidden behind the ellipsis.
  const count = (Array.isArray(messages) ? messages : [messages]).filter(Boolean).length;
  statusLine.classList.toggle("one-line", count === 1 && kind !== "error");
  statusLine.title = statusLine.textContent;
}

// ---- Cards ------------------------------------------------------------------------------------------

const cards = [];
let current = 0;
let nextCardId = 1;
const references = [];
let reading = false;
// With cards on the page the upload form is folded into the "Add bills" bar until the user opens it.
let uploadOpen = false;

function isPdf(file) {
  return file.type === "application/pdf" || /\.pdf$/i.test(file.name);
}

function fileEntry(file) {
  return { name: file.name, pdf: isPdf(file), url: URL.createObjectURL(file) };
}

function createCard(file, hash) {
  const id = nextCardId++;
  const element = byId("card-template").content.firstElementChild.cloneNode(true);
  const card = {
    element, files: [fileEntry(file)], hashes: [hash], inputs: {}, notes: {}, fieldNotes: {}, refused: new Set(),
    extracted: null, mergeKey: null, merged: 1, status: null, prior: null, confirming: false
  };
  const fieldsBox = element.querySelector(".fields");
  for (const name of FIELDS) {
    const row = byId("field-template").content.firstElementChild.cloneNode(true);
    const input = row.querySelector("input");
    const label = row.querySelector("label");
    const note = row.querySelector(".note");
    input.id = "card" + id + "-" + name;
    input.name = name;
    if (name === "postalCode") {
      input.inputMode = "numeric";
    }
    label.htmlFor = input.id;
    label.dataset.i18n = "field_" + name;
    note.id = input.id + "-note";
    input.setAttribute("aria-describedby", note.id);
    // A field the user has edited has been looked at: its highlight goes until the next check.
    input.addEventListener("input", () => {
      card.fieldNotes[name] = [];
      card.refused.delete(name);
      showField(card, name);
    });
    fieldsBox.append(row);
    card.inputs[name] = input;
    card.notes[name] = note;
    card.fieldNotes[name] = [];
  }
  element.querySelector(".review").addEventListener("click", () => {
    if (wide.matches) {
      setBillShown(!billShown);
    } else {
      openViewer(card);
    }
  });
  element.querySelector(".contract").addEventListener("submit", event => {
    event.preventDefault();
    submitCard(card, false);
  });
  element.querySelector(".submit-anyway").addEventListener("click", () => submitCard(card, true));
  element.querySelector(".cancel").addEventListener("click", () => {
    card.confirming = false;
    showCard(card);
  });
  I18N.apply(element);
  return card;
}

/** The five values with case, spaces, dashes and dots ignored: two bills with the same key are one card. */
function mergeKey(reading) {
  const values = FIELDS.map(name => reading.fields[name].value.toUpperCase().replace(/[\s.\-]/g, ""));
  return values.every(value => value === "") ? null : values.join("|");
}

function fillFromReading(card, reading) {
  card.extracted = {};
  card.mergeKey = mergeKey(reading);
  let toCheck = 0;
  for (const name of FIELDS) {
    const field = reading.fields[name];
    card.inputs[name].value = field.value;
    card.extracted[name] = field.value;
    card.fieldNotes[name] = field.issues.length > 0 ? field.issues.map(issueMessage) : field.toCheck ? [{ key: "NOT_SURE" }] : [];
    if (field.toCheck) {
      toCheck++;
    }
  }
  card.status = toCheck > 0 ? { key: "readOkToCheck", params: { count: toCheck }, kind: "ok" } : { key: "readOk", kind: "ok" };
  card.prior = reading.priorSubmission ? priorMessage(reading.priorSubmission) : null;
  card.priorReference = reading.priorSubmission ? reading.priorSubmission.reference : null;
}

/** A field to look at is amber; one the server refused on submit is red. Each note starts with a sign. */
function showField(card, name) {
  const notes = card.fieldNotes[name];
  const refused = notes.length > 0 && card.refused.has(name);
  card.inputs[name].classList.toggle("check", notes.length > 0 && !refused);
  card.inputs[name].classList.toggle("refused", refused);
  card.inputs[name].setAttribute("aria-invalid", String(refused));
  card.notes[name].classList.toggle("refused", refused);
  card.notes[name].textContent = notes.map(text).join(" ");
}

function showCard(card) {
  const element = card.element;
  element.querySelector(".file-name").textContent = card.files.map(file => file.name).join(", ");
  const merged = card.merged > 1 ? { key: "merged", params: { count: card.merged } } : null;
  show(element.querySelector(".card-status"), [card.status, merged], card.status ? card.status.kind : "ok");
  const prior = element.querySelector(".prior");
  prior.hidden = !card.prior;
  element.querySelector(".prior-text").textContent = card.prior ? text(card.prior) : "";
  // Only an admin's warning carries the earlier reference; the text shows it, the button copies it.
  // The button is made once per reference, so a focused button is never replaced under the user.
  const copyBox = element.querySelector(".prior-copy");
  if (copyBox.dataset.reference !== (card.priorReference || "")) {
    copyBox.dataset.reference = card.priorReference || "";
    copyBox.replaceChildren(...(card.priorReference ? [copyButton(card.priorReference, "copyReferenceButton")] : []));
  }
  element.querySelector(".prior .actions").hidden = !card.confirming;
  showReviewButton(card);
  FIELDS.forEach(name => showField(card, name));
}

/** Wide screen: the button shows or hides the bill beside the form. Narrow: it opens the bill on top. */
function showReviewButton(card) {
  const review = card.element.querySelector(".review");
  review.textContent = I18N.t(!wide.matches ? "reviewBill" : billShown ? "hideBill" : "showBill");
  if (wide.matches) {
    review.setAttribute("aria-controls", "bill-pane");
    review.setAttribute("aria-expanded", String(billShown));
  } else {
    review.removeAttribute("aria-controls");
    review.removeAttribute("aria-expanded");
  }
}

function addCard(card) {
  cards.push(card);
  byId("cards").append(card.element);
  showCard(card);
  showCurrent();
}

/** The card on screen stays on screen, unless it is the one removed; only then does focus move. */
function removeCard(card) {
  const index = cards.indexOf(card);
  const wasShown = index === current;
  card.files.forEach(file => URL.revokeObjectURL(file.url));
  card.element.remove();
  cards.splice(index, 1);
  if (index < current) {
    current--;
  }
  current = Math.max(0, Math.min(current, cards.length - 1));
  showCurrent();
  if (wasShown && cards.length > 0) {
    cards[current].inputs.fullName.focus();
  }
}

/** One card at a time, with "Bill i of n" and the arrows; the list of references once all are done. */
function showCurrent() {
  cards.forEach((card, index) => card.element.hidden = index !== current);
  byId("pager").hidden = cards.length === 0;
  byId("position").textContent = cards.length ? I18N.t("billOf", { index: current + 1, total: cards.length }) : "";
  // aria-disabled, not disabled: the arrow keeps its place in the Tab order and is read as unavailable.
  byId("previous").setAttribute("aria-disabled", String(current === 0));
  byId("next").setAttribute("aria-disabled", String(current >= cards.length - 1));
  byId("empty").hidden = reading || cards.length > 0 || references.length > 0;
  if (cards.length === 0) {
    uploadOpen = false;
  }
  const folded = cards.length > 0 && !uploadOpen;
  byId("upload").hidden = folded;
  byId("add-bills").hidden = cards.length === 0;
  byId("add-bills").setAttribute("aria-expanded", String(!folded));
  document.querySelector("#panel-upload .work").classList.toggle("compact", cards.length > 0);
  const done = byId("done");
  done.hidden = cards.length > 0 || references.length === 0;
  // Rebuilt only when the list changes, so a focused Copy button stays where it is.
  const list = byId("references");
  if (list.dataset.shown !== references.join(" ")) {
    list.dataset.shown = references.join(" ");
    list.replaceChildren(...references.map(reference => {
      const item = document.createElement("li");
      item.append(referenceElement(reference));
      return item;
    }));
  }
  showBillPane();
}

function move(step) {
  const target = current + step;
  if (target >= 0 && target < cards.length) {
    current = target;
    showCurrent();
  }
}

// ---- Reading ----------------------------------------------------------------------------------------

/** SHA-256 of the file's bytes: the same file chosen twice is read once. */
async function fingerprint(file) {
  if (!crypto.subtle) {
    return file.name + ":" + file.size + ":" + file.lastModified;
  }
  const digest = await crypto.subtle.digest("SHA-256", await file.arrayBuffer());
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
}

async function readOne(file, hash, limits) {
  const result = file.size > limits.maxFileBytes
      ? { status: 413, body: { code: "FILE_TOO_LARGE", params: { limit: limits.maxFileSize } } }
      : await upload(file);
  // Trying a failed file again: the new answer replaces its old card, unless the user has started to
  // fill that card in by hand. Then it stays, and only a successful reading adds a card beside it.
  const earlierFailure = cards.find(card => !card.extracted && card.hashes.includes(hash));
  const typedIn = earlierFailure && FIELDS.some(name => earlierFailure.inputs[name].value.trim() !== "");
  if (earlierFailure && !typedIn) {
    removeCard(earlierFailure);
  }
  if (result.status === 200) {
    const key = mergeKey(result.body);
    const twin = key && cards.find(card => card.mergeKey === key);
    if (twin) {
      twin.files.push(fileEntry(file));
      twin.hashes.push(hash);
      twin.merged++;
      showCard(twin);
      return;
    }
    const card = createCard(file, hash);
    fillFromReading(card, result.body);
    addCard(card);
  } else if (!typedIn) {
    // A bill that cannot be read still gets a card, to fill in by hand.
    const card = createCard(file, hash);
    const reason = problemMessage(result);
    card.status = { key: "readFailed", params: { reason }, kind: "error" };
    card.files[0].unshowable = UNSHOWABLE.has(reason.key);
    addCard(card);
  }
}

function upload(file) {
  const body = new FormData();
  body.append("file", file);
  return call("/api/readings", { method: "POST", body });
}

byId("upload").addEventListener("submit", async event => {
  event.preventDefault();
  const chosen = Array.from(byId("files").files);
  if (chosen.length === 0) {
    say({ key: "noFile" }, "error");
    return;
  }
  const limits = await uploadLimits;
  if (!limits) {
    say({ key: "UNEXPECTED" }, "error");
    return;
  }
  if (chosen.length > limits.maxFiles) {
    say({ key: "tooManyFiles", params: { max: limits.maxFiles } }, "error");
    return;
  }
  const uploadSection = event.target.querySelector("fieldset");
  uploadSection.disabled = true;
  reading = true;
  uploadOpen = false;
  references.length = 0;
  showCurrent();
  say({ key: "preparing" }, "busy");

  // A file already read is skipped; one whose reading failed may be tried again.
  const known = new Set(cards.filter(card => card.extracted).flatMap(card => card.hashes));
  const queue = [];
  let identical = 0;
  for (const file of chosen) {
    const hash = await fingerprint(file);
    if (known.has(hash)) {
      identical++;
    } else {
      known.add(hash);
      queue.push({ file, hash });
    }
  }
  const total = queue.length;
  let started = 0;
  let finished = 0;
  const progress = byId("progress");
  progress.max = Math.max(total, 1);
  progress.value = 0;
  progress.hidden = total === 0;
  // A few readings at a time (the server's maxParallel): each one is a model call that can take a while.
  const worker = async () => {
    while (queue.length > 0) {
      const { file, hash } = queue.shift();
      started++;
      say({ key: "reading", params: { current: started, total } }, "busy");
      await readOne(file, hash, limits);
      progress.value = ++finished;
    }
  };
  await Promise.all(Array.from({ length: Math.min(limits.maxParallel, total) }, worker));

  const sameFiles = identical > 0 ? { key: "identicalFiles", params: { count: identical } } : null;
  say([total > 0 ? { key: "readDone" } : null, sameFiles], "ok");
  event.target.reset();
  showChosen();
  uploadSection.disabled = false;
  progress.hidden = true;
  reading = false;
  showCurrent();
  // The Read button lost focus when the form was disabled and folded: start again at the first card.
  if (cards.length > 0 && (document.activeElement === null || document.activeElement === document.body)) {
    cards[current].inputs.fullName.focus();
  }
});

/** Next to the button: the one file's name, how many files, or that none is chosen yet. */
function showChosen() {
  const chosen = byId("files").files;
  byId("files-chosen").textContent = chosen.length === 0 ? I18N.t("noFileChosen")
      : chosen.length === 1 ? chosen[0].name : I18N.t("filesChosen", { count: chosen.length });
}

byId("files").addEventListener("change", showChosen);

byId("add-bills").addEventListener("click", () => {
  uploadOpen = !uploadOpen;
  showCurrent();
  if (uploadOpen) {
    byId("files").focus();
  }
});

// ---- Dropping files ---------------------------------------------------------------------------------
// Files dropped on the area go into the file input, as if chosen with it; reading starts with the button.
// A file dropped anywhere else is ignored, so the browser never leaves the page and loses the cards.

const dropArea = byId("drop");
// Only dragged files are stopped: dragged text still drops into a field as usual.
const draggingFiles = event => event.dataTransfer !== null && Array.from(event.dataTransfer.types).includes("Files");
document.addEventListener("dragover", event => {
  if (draggingFiles(event)) {
    event.preventDefault();
  }
});
document.addEventListener("drop", event => {
  if (draggingFiles(event)) {
    event.preventDefault();
  }
});
// Files dragged over a page whose upload is folded open it, so the drop area is there to take them.
document.addEventListener("dragenter", event => {
  if (draggingFiles(event) && cards.length > 0 && !uploadOpen && !reading) {
    uploadOpen = true;
    showCurrent();
  }
});
dropArea.addEventListener("dragenter", event => {
  if (draggingFiles(event)) {
    dropArea.classList.add("over");
  }
});
dropArea.addEventListener("dragleave", event => {
  if (!dropArea.contains(event.relatedTarget)) {
    dropArea.classList.remove("over");
  }
});
dropArea.addEventListener("drop", event => {
  dropArea.classList.remove("over");
  if (event.dataTransfer.files.length > 0 && !byId("upload").querySelector("fieldset").disabled) {
    byId("files").files = event.dataTransfer.files;
    showChosen();
    say(null);
  }
});

// ---- Submitting -------------------------------------------------------------------------------------

async function submitCard(card, confirmDuplicate) {
  const form = Object.fromEntries(FIELDS.map(name => [name, card.inputs[name].value]));
  const section = card.element.querySelector("fieldset");
  section.disabled = true;
  card.confirming = false;
  card.status = { key: "submitting", kind: "busy" };
  showCard(card);
  const result = await call("/api/submissions", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ form, extracted: card.extracted, confirmDuplicate })
  });
  section.disabled = false;

  if (result.status === 201) {
    references.push(result.body.id);
    say(cards.length > 1 ? { key: "submitted", params: { reference: shortReference(result.body.id) } } : null, "ok");
    removeCard(card);
    return;
  }
  if (result.status === 409 && result.body && result.body.priorSubmission) {
    // Submitted before: nothing was saved. The user decides whether it goes in anyway.
    card.prior = priorMessage(result.body.priorSubmission);
    card.priorReference = result.body.priorSubmission.reference;
    card.confirming = true;
    card.status = null;
    showCard(card);
    card.element.querySelector(".submit-anyway").focus();
    return;
  }
  if (result.body && result.body.issues) {
    FIELDS.forEach(name => card.fieldNotes[name] = (result.body.issues[name] || []).map(issueMessage));
    card.refused = new Set(FIELDS.filter(name => card.fieldNotes[name].length > 0));
    const first = FIELDS.find(name => card.fieldNotes[name].length > 0);
    if (first) {
      card.inputs[first].focus();
    }
  }
  card.status = { ...problemMessage(result), kind: "error" };
  showCard(card);
}

// ---- File viewer ------------------------------------------------------------------------------------
// The file the user chose, from their own computer (an object URL); it is never sent again.
// From 1200 px wide the current card's bill sits left of the form (split view), so the fields are
// never covered; the card's button hides or shows it, and the choice is remembered. Narrower, the
// button opens the bill in a modal dialog that keeps focus inside it; Esc, the close button and a
// click outside the file close it.

const viewer = byId("viewer");
const wide = matchMedia("(min-width: 1200px)");
const BILL_PANE_KEY = "billform.billPane";
let billShown = true;
try {
  billShown = localStorage.getItem(BILL_PANE_KEY) !== "hidden";
} catch {
  // Storage blocked: shown, and a choice lasts until the page is left.
}

// Where the browser's PDF viewer reads them: fitted to the width, no thumbnail pane, and no toolbar,
// whose title would be the object URL's random id; the file's own name is shown above the bill.
const PDF_VIEW = "#toolbar=0&view=FitH&navpanes=0";

/** Readings that failed because the file itself is unusable: the browser could not show it either. */
const UNSHOWABLE = new Set(["UNSUPPORTED_FILE_TYPE", "EMPTY_FILE", "PDF_UNREADABLE", "PDF_NO_PAGES", "IMAGE_UNREADABLE"]);

function billContent(file) {
  let content;
  if (file.unshowable) {
    content = document.createElement("p");
    content.className = "hint cannot-show";
    content.dataset.i18n = "cannotShow";
    content.textContent = I18N.t("cannotShow");
  } else if (file.pdf) {
    content = document.createElement("iframe");
    content.title = file.name;
    content.src = file.url + PDF_VIEW;
  } else {
    content = document.createElement("img");
    content.alt = file.name;
    content.src = file.url;
  }
  return content;
}

function openViewer(card) {
  const file = card.files[0];
  byId("viewer-name").textContent = file.name;
  byId("viewer-body").replaceChildren(billContent(file));
  viewer.showModal();
}

function setBillShown(shown) {
  billShown = shown;
  try {
    localStorage.setItem(BILL_PANE_KEY, shown ? "shown" : "hidden");
  } catch {
    // Not remembered; it still applies to this page.
  }
  showBillPane();
}

/** The split view: on when the screen is wide, a card is open on the upload tab and the bill is not hidden. */
function showBillPane() {
  const card = cards[current];
  const split = wide.matches && billShown && card !== undefined && !byId("panel-upload").hidden;
  document.body.classList.toggle("split", split);
  // On <html> too: the page scrolls a focused field clear of the header that stays on top.
  document.documentElement.classList.toggle("split", split);
  const pane = byId("bill-pane");
  pane.hidden = !split;
  const file = split ? card.files[0] : null;
  if (!file) {
    byId("pane-body").replaceChildren();
    delete pane.dataset.url;
  } else if (pane.dataset.url !== file.url) {
    // Only a different file is loaded again, so moving the form does not reload the bill.
    pane.dataset.url = file.url;
    byId("pane-name").textContent = file.name;
    byId("pane-body").replaceChildren(billContent(file));
  }
  cards.forEach(showReviewButton);
  fitBillPane();
}

/**
 * The pane reaches the bottom of the window from wherever it starts: below the tabs at the top of the
 * page, and right under the header once it sticks there.
 */
function fitBillPane() {
  const pane = byId("bill-pane");
  if (!pane.hidden) {
    pane.style.height = Math.max(200, innerHeight - pane.getBoundingClientRect().top - 16) + "px";
  }
}

let fitPending = false;
addEventListener("scroll", () => {
  if (!fitPending) {
    fitPending = true;
    requestAnimationFrame(() => {
      fitPending = false;
      fitBillPane();
    });
  }
}, { passive: true });
addEventListener("resize", fitBillPane);

wide.addEventListener("change", showBillPane);

// The bill pane fills the window below the header, which stays on top in the split view.
const header = document.querySelector("header.top");
new ResizeObserver(() => document.documentElement.style.setProperty("--header-height", header.offsetHeight + "px"))
    .observe(header);

viewer.addEventListener("click", event => {
  if (event.target === viewer) {
    viewer.close();
  }
});
viewer.addEventListener("close", () => byId("viewer-body").replaceChildren());
byId("viewer-close").addEventListener("click", () => viewer.close());

byId("previous").addEventListener("click", () => move(-1));
byId("next").addEventListener("click", () => move(1));
document.addEventListener("keydown", event => {
  if (viewer.open || byId("panel-upload").hidden || event.target.closest("input, textarea, select")) {
    return;
  }
  if (event.key === "ArrowLeft") {
    move(-1);
  } else if (event.key === "ArrowRight") {
    move(1);
  }
});

// ---- Submissions view (admin) -----------------------------------------------------------------------

let submissions = null;
let submissionsMessage = null;

function saySubmissions(message, kind) {
  submissionsMessage = message ? { ...message, kind } : null;
  show(byId("subs-status"), message || [], kind);
}

async function loadSubmissions() {
  saySubmissions({ key: "subsLoading" }, "busy");
  const result = await call("/api/submissions");
  if (result.status !== 200) {
    submissions = null;
    saySubmissions(problemMessage(result), "error");
  } else {
    submissions = result.body;
    saySubmissions(submissions.length === 0 ? { key: "subsEmpty" } : null, "ok");
  }
  showSubmissions();
}

function element(tag, text, className) {
  const node = document.createElement(tag);
  node.textContent = text;
  if (className) {
    node.className = className;
  }
  return node;
}

/** One expandable row per submission: date, name, supply number and user; the rest when opened. */
function showSubmissions() {
  const list = byId("subs-list");
  const open = new Set([...list.querySelectorAll("details[open]")].map(row => row.dataset.reference));
  list.replaceChildren();
  for (const submission of submissions || []) {
    const row = document.createElement("details");
    row.className = "submission";
    row.dataset.reference = submission.reference;
    row.open = open.has(submission.reference);
    const summary = document.createElement("summary");
    summary.append(
        element("span", I18N.dateTime(submission.submittedAt), "when"),
        element("span", submission.fields.fullName, "who"),
        element("span", submission.fields.supplyNumber, "supply"),
        element("span", submission.submittedBy, "by"));
    const details = document.createElement("dl");
    const notes = [];
    if (submission.filledByHand) {
      notes.push(I18N.t("filledByHand"));
    }
    if (submission.confirmedDuplicateOf) {
      // The short form in the text, and a button that copies the whole reference of the earlier one.
      const duplicate = element("span", I18N.t("confirmedDuplicateOf", { reference: shortReference(submission.confirmedDuplicateOf) }) + " ", "reference");
      duplicate.append(copyButton(submission.confirmedDuplicateOf, "copy"));
      notes.push(duplicate);
    }
    const pairs = [
      ["colReference", referenceElement(submission.reference)],
      ["field_streetAddress", submission.fields.streetAddress],
      ["field_postalCode", submission.fields.postalCode],
      ["field_cityArea", submission.fields.cityArea],
      ["colCorrected", submission.correctedFields.map(name => I18N.t("field_" + name)).join(", ") || "—"]
    ];
    if (notes.length > 0) {
      const notesBox = document.createElement("span");
      notes.forEach((note, index) => notesBox.append(...(index > 0 ? [" ", note] : [note])));
      pairs.push(["colNotes", notesBox]);
    }
    for (const [label, value] of pairs) {
      const description = document.createElement("dd");
      description.append(value);
      details.append(element("dt", I18N.t(label)), description);
    }
    row.append(summary, details);
    list.append(row);
  }
}

// ---- Tabs, user, language ---------------------------------------------------------------------------

function selectTab(tab) {
  document.querySelectorAll("[role=tab]").forEach(other => {
    const selected = other === tab;
    other.setAttribute("aria-selected", String(selected));
    byId(other.getAttribute("aria-controls")).hidden = !selected;
  });
  if (tab.id === "tab-submissions") {
    loadSubmissions();
  }
  showBillPane();
}

document.querySelectorAll("[role=tab]").forEach(tab => tab.addEventListener("click", () => selectTab(tab)));
byId("refresh").addEventListener("click", loadSubmissions);

let username = "";

byId("logout").addEventListener("click", async () => {
  const result = await call("/logout", { method: "POST" });
  if (result.status === 204) {
    location.assign("/login.html?logout");
  } else {
    say(problemMessage(result), "error");
  }
});

I18N.onChange(() => {
  showChosen();
  document.querySelectorAll("button.copy").forEach(labelCopyButton);
  say(statusMessages, statusKind);
  cards.forEach(showCard);
  showCurrent();
  showSubmissions();
  if (submissionsMessage) {
    saySubmissions(submissionsMessage, submissionsMessage.kind);
  }
  byId("user").textContent = username ? I18N.t("signedInAs", { username }) : "";
});

showChosen();

// The server sets how many files one upload may hold and how many are read at once; null if unavailable.
const uploadLimits = call("/api/upload-limits").then(result => result.status === 200 ? result.body : null);
/** The limits once they have arrived, for messages shown outside an upload; null until then. */
let knownLimits = null;
uploadLimits.then(limits => knownLimits = limits);

(async () => {
  const me = await call("/api/me");
  if (me.status === 200) {
    username = me.body.username;
    byId("user").textContent = I18N.t("signedInAs", { username });
    // Only an admin sees the submissions list; the server enforces it too.
    byId("tab-submissions").hidden = !me.body.roles.includes("ADMIN");
  }
})();
