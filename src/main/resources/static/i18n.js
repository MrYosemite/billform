// One language at a time (Greek by default), the EL / EN switch, and the CSRF header every POST needs.
// Shared by the login page and the app. The server sends codes with parameters; the texts live here.
"use strict";

const I18N = (() => {
  const STORAGE_KEY = "billform.language";
  const LANGUAGES = ["el", "en"];

  const TEXTS = {
    el: {
      appTitle: "Σύμβαση ρεύματος: στοιχεία από τον λογαριασμό",
      language: "Γλώσσα",
      theme: "Εμφάνιση",
      themeLight: "Φωτεινή εμφάνιση",
      themeDark: "Σκοτεινή εμφάνιση",
      chooseFiles: "Επιλογή αρχείων",
      noFileChosen: "Δεν επιλέχθηκε αρχείο",
      filesChosen: "Επιλέχθηκαν {count} αρχεία",
      dropHint: "Σύρετε τους λογαριασμούς εδώ ή επιλέξτε τους από τον υπολογιστή.",
      emptyState: "Ανεβάστε λογαριασμούς για να ξεκινήσετε.",
      progressLabel: "Πρόοδος ανάγνωσης",
      loginTitle: "Σύνδεση",
      username: "Όνομα χρήστη",
      password: "Κωδικός",
      loginButton: "Σύνδεση",
      loggingIn: "Σύνδεση…",
      loggedOut: "Αποσυνδεθήκατε.",
      sessionExpired: "Η σύνδεση έληξε. Συνδεθείτε ξανά.",
      logout: "Αποσύνδεση",
      signedInAs: "Χρήστης: {username}",
      tabUpload: "Ανέβασμα",
      tabSubmissions: "Υποβολές",
      uploadLegend: "Ανεβάστε τους λογαριασμούς",
      fileLabel: "Λογαριασμοί σε PDF, JPG ή PNG: έως 10 αρχεία, έως 20 MB το καθένα",
      readButton: "Ανάγνωση",
      addBills: "Προσθήκη λογαριασμών",
      noFile: "Επιλέξτε πρώτα τουλάχιστον έναν λογαριασμό.",
      tooManyFiles: "Επιλέξτε έως {max} αρχεία τη φορά.",
      preparing: "Προετοιμασία αρχείων…",
      reading: "Ανάγνωση {current} από {total}… Συνήθως διαρκεί λίγα δευτερόλεπτα ανά λογαριασμό.",
      readDone: "Η ανάγνωση τελείωσε. Ελέγξτε κάθε λογαριασμό και υποβάλετέ τον.",
      identicalFiles: "Ίδια αρχεία με άλλο που επιλέξατε, που δεν διαβάστηκαν ξανά: {count}.",
      billOf: "Λογαριασμός {index} από {total}",
      previous: "Προηγούμενος λογαριασμός",
      next: "Επόμενος λογαριασμός",
      reviewBill: "Προβολή λογαριασμού",
      showBill: "Εμφάνιση λογαριασμού",
      hideBill: "Απόκρυψη λογαριασμού",
      cannotShow: "Αυτό το αρχείο δεν μπορεί να εμφανιστεί. Συμπληρώστε τη φόρμα από τον λογαριασμό που έχετε.",
      close: "Κλείσιμο",
      checkLegend: "Ελέγξτε, διορθώστε και υποβάλετε",
      hint: "Η διεύθυνση είναι η διεύθυνση παροχής του μετρητή, που μπορεί να διαφέρει από τη διεύθυνση " +
          "αλληλογραφίας στον λογαριασμό. Τα επισημασμένα πεδία θέλουν έλεγχο πριν την υποβολή.",
      field_fullName: "Ονοματεπώνυμο δικαιούχου",
      field_streetAddress: "Οδός και αριθμός",
      field_postalCode: "Ταχυδρομικός κώδικας",
      field_cityArea: "Πόλη / περιοχή",
      field_supplyNumber: "Αριθμός παροχής",
      submit: "Υποβολή",
      submitting: "Υποβολή…",
      readOk: "Διαβάστηκε. Ελέγξτε τη φόρμα με τον λογαριασμό και υποβάλετε.",
      readOkToCheck: "Διαβάστηκε. Ελέγξτε τα επισημασμένα πεδία ({count}) με τον λογαριασμό, διορθώστε τα αν χρειάζεται και υποβάλετε.",
      readFailed: "Ο λογαριασμός δεν διαβάστηκε αυτόματα: {reason} Συμπληρώστε τη φόρμα με το χέρι.",
      merged: "{count} λογαριασμοί είχαν τα ίδια στοιχεία και εμφανίζονται μία φορά.",
      NOT_SURE: "Δεν είναι βέβαιο ότι διαβάστηκε σωστά: ελέγξτε το με τον λογαριασμό.",
      DUPLICATE_SUBMISSION: "Τα ίδια στοιχεία έχουν ήδη υποβληθεί στις {date} (αριθμός αναφοράς {reference}).",
      SUPPLY_SUBMITTED_BEFORE: "Αυτή η παροχή έχει ήδη υποβληθεί για άλλον δικαιούχο ή διεύθυνση ({holder}), στις {date} (αριθμός αναφοράς {reference}).",
      SIMILAR_SUPPLY_NUMBER: "Υπάρχει παρόμοιος αριθμός παροχής για αυτόν τον δικαιούχο σε αυτή τη διεύθυνση, από τις {date} (αριθμός αναφοράς {reference}). Ελέγξτε τα ψηφία.",
      DUPLICATE_SUBMISSION_NO_DETAILS: "Τα ίδια στοιχεία έχουν ήδη υποβληθεί.",
      SUPPLY_SUBMITTED_BEFORE_NO_DETAILS: "Αυτή η παροχή έχει ήδη υποβληθεί για άλλον δικαιούχο ή διεύθυνση.",
      SIMILAR_SUPPLY_NUMBER_NO_DETAILS: "Υπάρχει παρόμοιος αριθμός παροχής για αυτόν τον δικαιούχο σε αυτή τη διεύθυνση. Ελέγξτε τα ψηφία.",
      copy: "Αντιγραφή",
      copyReferenceButton: "Αντιγραφή αριθμού αναφοράς",
      copyReference: "Αντιγραφή του αριθμού αναφοράς {reference}",
      copied: "Αντιγράφηκε",
      copyByHand: "Επιλέχθηκε: πατήστε Ctrl+C",
      confirmQuestion: "Να υποβληθεί παρ' όλα αυτά;",
      submitAnyway: "Υποβολή παρ' όλα αυτά",
      cancel: "Ακύρωση",
      submitted: "Υποβλήθηκε. Αριθμός αναφοράς: {reference}",
      allDone: "Υποβλήθηκαν όλοι οι λογαριασμοί. Αριθμοί αναφοράς:",
      FIELD_REQUIRED: "Το πεδίο είναι υποχρεωτικό.",
      FULL_NAME_NOT_A_NAME: "Ένα όνομα έχει περισσότερα γράμματα από ψηφία. Ελέγξτε μήπως είναι άλλος αριθμός του λογαριασμού.",
      POSTAL_CODE_NOT_5_DIGITS: "Ο ταχυδρομικός κώδικας έχει 5 ψηφία, για παράδειγμα 113 62.",
      SUPPLY_NUMBER_NOT_11_DIGITS: "Ο αριθμός παροχής έχει 11 ψηφία, για παράδειγμα 1 23456789-01· κάποιοι λογαριασμοί τυπώνουν ένα ακόμα ψηφίο μετά.",
      AREA_DIFFERS_FROM_MAILING_ADDRESS: "Η διεύθυνση αλληλογραφίας στον λογαριασμό έχει την ίδια οδό και Τ.Κ. αλλά γράφει περιοχή {otherArea}. Ελέγξτε ποια χρειάζεται η σύμβαση.",
      UNSUPPORTED_FILE_TYPE: "Μη υποστηριζόμενος τύπος αρχείου. Ανεβάστε PDF, JPG ή PNG.",
      EMPTY_FILE: "Το αρχείο είναι κενό.",
      FILE_TOO_LARGE: "Το αρχείο είναι μεγαλύτερο από {limit}. Ανεβάστε μικρότερο αντίγραφο του λογαριασμού.",
      BROKEN_UPLOAD: "Το αρχείο δεν παραλήφθηκε σωστά. Δοκιμάστε ξανά.",
      TOO_MANY_READINGS: "Διαβάζονται ήδη {max} λογαριασμοί σας. Δοκιμάστε ξανά όταν τελειώσει κάποιος.",
      UNEXPECTED: "Κάτι πήγε στραβά στον διακομιστή. Δοκιμάστε ξανά.",
      PDF_PASSWORD_PROTECTED: "Το PDF έχει κωδικό. Ανεβάστε αντίγραφο χωρίς κωδικό.",
      PDF_UNREADABLE: "Το PDF δεν μπόρεσε να διαβαστεί.",
      PDF_NO_PAGES: "Το PDF δεν έχει σελίδες.",
      PDF_EMPTY_PAGE: "Το PDF έχει κενή σελίδα.",
      IMAGE_UNREADABLE: "Η εικόνα δεν μπόρεσε να διαβαστεί.",
      IMAGE_TOO_LARGE: "Η εικόνα είναι πολύ μεγάλη για επεξεργασία (πάνω από {megapixels} megapixel).",
      PAGE_NOT_ENCODED: "Η σελίδα δεν μπόρεσε να μετατραπεί σε εικόνα.",
      MODEL_NOT_SET_UP: "Η αυτόματη ανάγνωση δεν έχει ρυθμιστεί σε αυτόν τον διακομιστή.",
      MODEL_QUOTA_USED_UP: "Το ημερήσιο όριο της αυτόματης ανάγνωσης εξαντλήθηκε.",
      MODEL_UNAVAILABLE: "Η υπηρεσία αυτόματης ανάγνωσης δεν είναι διαθέσιμη αυτή τη στιγμή.",
      MODEL_ANSWER_UNUSABLE: "Η απάντηση της υπηρεσίας ανάγνωσης δεν ήταν αξιοποιήσιμη.",
      MODEL_DECLINED: "Η υπηρεσία ανάγνωσης αρνήθηκε να διαβάσει το αρχείο.",
      INVALID_FORM: "Διορθώστε τα επισημασμένα πεδία και υποβάλετε ξανά.",
      LOGIN_REQUIRED: "Η σύνδεση έληξε. Συνδεθείτε ξανά.",
      LOGIN_FAILED: "Λάθος όνομα χρήστη ή κωδικός. Μετά από 5 αποτυχημένες προσπάθειες η σύνδεση κλειδώνει για 5 λεπτά.",
      FORBIDDEN: "Ο ρόλος σας δεν επιτρέπει αυτή την ενέργεια.",
      CSRF_TOKEN_INVALID: "Η σελίδα δεν είναι ενημερωμένη. Ανανεώστε τη σελίδα.",
      NETWORK: "Ο διακομιστής δεν είναι προσβάσιμος. Δοκιμάστε ξανά.",
      HTTP_ERROR: "Κάτι πήγε στραβά (σφάλμα {status}). Δοκιμάστε ξανά.",
      subsTitle: "Αποθηκευμένες υποβολές",
      subsNote: "Μόνο για διαχειριστές: δείχνει προσωπικά δεδομένα.",
      subsRefresh: "Ανανέωση",
      subsEmpty: "Δεν υπάρχουν υποβολές ακόμα.",
      subsLoading: "Φόρτωση…",
      colReference: "Αριθμός αναφοράς",
      colCorrected: "Διορθωμένα πεδία",
      colNotes: "Σημειώσεις",
      filledByHand: "Συμπληρώθηκε με το χέρι",
      confirmedDuplicateOf: "Υποβλήθηκε ως διπλότυπο του {reference}"
    },
    en: {
      appTitle: "Electricity contract: details from the bill",
      language: "Language",
      theme: "Appearance",
      themeLight: "Light appearance",
      themeDark: "Dark appearance",
      chooseFiles: "Choose files",
      noFileChosen: "No file chosen",
      filesChosen: "{count} files chosen",
      dropHint: "Drag the bills here, or choose them from your computer.",
      emptyState: "Upload bills to get started.",
      progressLabel: "Reading progress",
      loginTitle: "Log in",
      username: "Username",
      password: "Password",
      loginButton: "Log in",
      loggingIn: "Logging in…",
      loggedOut: "You have logged out.",
      sessionExpired: "Your session has ended. Log in again.",
      logout: "Log out",
      signedInAs: "Logged in as {username}",
      tabUpload: "Upload",
      tabSubmissions: "Submissions",
      uploadLegend: "Upload the bills",
      fileLabel: "Bills as PDF, JPG or PNG: up to 10 files, up to 20 MB each",
      readButton: "Read the bills",
      addBills: "Add bills",
      noFile: "Choose at least one bill first.",
      tooManyFiles: "Choose up to {max} files at a time.",
      preparing: "Preparing the files…",
      reading: "Reading {current} of {total}… This usually takes a few seconds per bill.",
      readDone: "Reading finished. Check each bill and submit it.",
      identicalFiles: "Files identical to another one you chose, not read again: {count}.",
      billOf: "Bill {index} of {total}",
      previous: "Previous bill",
      next: "Next bill",
      reviewBill: "Review bill",
      showBill: "Show bill",
      hideBill: "Hide bill",
      cannotShow: "This file cannot be shown. Fill in the form from the bill you have.",
      close: "Close",
      checkLegend: "Check, correct and submit",
      hint: "The address is the supply address of the meter, which can differ from the mailing address on " +
          "the bill. Highlighted fields need a look before you submit.",
      field_fullName: "Full name",
      field_streetAddress: "Street and number",
      field_postalCode: "Postal code",
      field_cityArea: "City / area",
      field_supplyNumber: "Supply number",
      submit: "Submit",
      submitting: "Submitting…",
      readOk: "Read. Check the form against the bill, then submit.",
      readOkToCheck: "Read. Check the highlighted fields ({count}) against the bill, correct them if needed, then submit.",
      readFailed: "The bill could not be read automatically: {reason} Fill in the form by hand.",
      merged: "{count} bills had the same details, shown once.",
      NOT_SURE: "Not sure this was read right: check it against the bill.",
      DUPLICATE_SUBMISSION: "These details were already submitted on {date} (reference {reference}).",
      SUPPLY_SUBMITTED_BEFORE: "This supply was submitted before for another holder or address ({holder}), on {date} (reference {reference}).",
      SIMILAR_SUPPLY_NUMBER: "A similar supply number exists for this holder at this address, from {date} (reference {reference}). Check the digits.",
      DUPLICATE_SUBMISSION_NO_DETAILS: "These details were already submitted.",
      SUPPLY_SUBMITTED_BEFORE_NO_DETAILS: "This supply was submitted before for another holder or address.",
      SIMILAR_SUPPLY_NUMBER_NO_DETAILS: "A similar supply number exists for this holder at this address. Check the digits.",
      copy: "Copy",
      copyReferenceButton: "Copy reference",
      copyReference: "Copy reference {reference}",
      copied: "Copied",
      copyByHand: "Selected: press Ctrl+C",
      confirmQuestion: "Submit it anyway?",
      submitAnyway: "Submit anyway",
      cancel: "Cancel",
      submitted: "Submitted. Reference: {reference}",
      allDone: "All bills are submitted. References:",
      FIELD_REQUIRED: "This field is required.",
      FULL_NAME_NOT_A_NAME: "A name has more letters than digits. Check that this is not another number on the bill.",
      POSTAL_CODE_NOT_5_DIGITS: "A postal code has 5 digits, for example 113 62.",
      SUPPLY_NUMBER_NOT_11_DIGITS: "A supply number has 11 digits, for example 1 23456789-01; some bills print one more digit after them.",
      AREA_DIFFERS_FROM_MAILING_ADDRESS: "The mailing address on the bill has the same street and postal code but gives the area as {otherArea}. Check which one the contract needs.",
      UNSUPPORTED_FILE_TYPE: "Unsupported file type. Upload a PDF, JPG or PNG file.",
      EMPTY_FILE: "The file is empty.",
      FILE_TOO_LARGE: "The file is larger than {limit}. Upload a smaller copy of the bill.",
      BROKEN_UPLOAD: "The upload could not be received. Try again.",
      TOO_MANY_READINGS: "{max} of your bills are already being read. Try again when one has finished.",
      UNEXPECTED: "Something went wrong on the server. Try again.",
      PDF_PASSWORD_PROTECTED: "The PDF is password-protected. Upload an unprotected copy.",
      PDF_UNREADABLE: "The PDF could not be read.",
      PDF_NO_PAGES: "The PDF has no pages.",
      PDF_EMPTY_PAGE: "The PDF has an empty page.",
      IMAGE_UNREADABLE: "The image could not be read.",
      IMAGE_TOO_LARGE: "The image is too large to process (over {megapixels} megapixels).",
      PAGE_NOT_ENCODED: "The page could not be encoded as an image.",
      MODEL_NOT_SET_UP: "Automatic reading is not set up on this server.",
      MODEL_QUOTA_USED_UP: "The daily limit for automatic reading is used up.",
      MODEL_UNAVAILABLE: "The reading service is not available right now.",
      MODEL_ANSWER_UNUSABLE: "The reading service gave an answer that could not be used.",
      MODEL_DECLINED: "The reading service declined to read the file.",
      INVALID_FORM: "Correct the highlighted fields and submit again.",
      LOGIN_REQUIRED: "Your session has ended. Log in again.",
      LOGIN_FAILED: "Wrong username or password. After 5 failed attempts, logging in is locked for 5 minutes.",
      FORBIDDEN: "Your role does not allow this.",
      CSRF_TOKEN_INVALID: "The page is out of date. Reload it.",
      NETWORK: "The server could not be reached. Try again.",
      HTTP_ERROR: "Something went wrong (error {status}). Try again.",
      subsTitle: "Saved submissions",
      subsNote: "Admins only: shows personal data.",
      subsRefresh: "Refresh",
      subsEmpty: "No submissions yet.",
      subsLoading: "Loading…",
      colReference: "Reference",
      colCorrected: "Corrected fields",
      colNotes: "Notes",
      filledByHand: "Filled in by hand",
      confirmedDuplicateOf: "Submitted as a duplicate of {reference}"
    }
  };

  let language = "el";
  try {
    const saved = localStorage.getItem(STORAGE_KEY);
    if (LANGUAGES.includes(saved)) {
      language = saved;
    }
  } catch {
    // Storage blocked (private mode, settings): Greek, and the choice lasts until the page is left.
  }
  const listeners = [];

  /** The text for a key in the current language, with {name} replaced by params.name. */
  function t(key, params = {}) {
    let text = TEXTS[language][key] ?? TEXTS.en[key] ?? key;
    for (const [name, value] of Object.entries(params)) {
      text = text.replaceAll("{" + name + "}", String(value));
    }
    return text;
  }

  function has(key) {
    return key in TEXTS.en;
  }

  /** A date and time from the server (ISO-8601), written the local way for the current language. */
  function dateTime(iso) {
    return new Intl.DateTimeFormat(language === "el" ? "el-GR" : "en-GB",
        { dateStyle: "medium", timeStyle: "short" }).format(new Date(iso));
  }

  /** Fills every element marked data-i18n (text) or data-i18n-label (aria-label). */
  function apply(root = document) {
    document.documentElement.lang = language;
    root.querySelectorAll("[data-i18n]").forEach(element => element.textContent = t(element.dataset.i18n));
    root.querySelectorAll("[data-i18n-label]").forEach(element => element.setAttribute("aria-label", t(element.dataset.i18nLabel)));
    document.querySelectorAll("[data-language]").forEach(button =>
        button.setAttribute("aria-pressed", String(button.dataset.language === language)));
  }

  function setLanguage(chosen) {
    if (!LANGUAGES.includes(chosen)) {
      return;
    }
    language = chosen;
    try {
      localStorage.setItem(STORAGE_KEY, chosen);
    } catch {
      // Not remembered; it still applies to this page.
    }
    apply();
    listeners.forEach(listener => listener());
  }

  /** Runs after every language change, for texts the page builds itself (cards, lists). */
  function onChange(listener) {
    listeners.push(listener);
  }

  /** The server puts the CSRF token in a cookie; every POST sends it back in this header. */
  function csrfHeaders() {
    const cookie = document.cookie.split("; ").find(part => part.startsWith("XSRF-TOKEN="));
    return cookie ? { "X-XSRF-TOKEN": decodeURIComponent(cookie.substring("XSRF-TOKEN=".length)) } : {};
  }

  document.addEventListener("DOMContentLoaded", () => {
    document.querySelectorAll("[data-language]").forEach(button =>
        button.addEventListener("click", () => setLanguage(button.dataset.language)));
    apply();
  });

  return { t, has, dateTime, apply, onChange, csrfHeaders, language: () => language };
})();
