// The login page. The form posts with fetch so the CSRF token can go in a header; the server answers 204 or 401.
"use strict";
const status = document.getElementById("status");
let message = null;

function say(key, kind) {
  message = key ? { key, kind } : null;
  status.textContent = key ? I18N.t(key) : "";
  status.className = "status" + (kind ? " " + kind : "");
}

const query = new URLSearchParams(location.search);
if (query.has("logout")) {
  say("loggedOut", "ok");
} else if (query.has("expired")) {
  say("sessionExpired", "busy");
}
I18N.onChange(() => message && say(message.key, message.kind));

document.getElementById("login").addEventListener("submit", async event => {
  event.preventDefault();
  const form = event.target;
  // Read before locking: a disabled field is left out of the form data.
  const body = new URLSearchParams(new FormData(form));
  form.querySelector("fieldset").disabled = true;
  say("loggingIn", "busy");
  try {
    const response = await fetch("/login", { method: "POST", headers: I18N.csrfHeaders(), body });
    if (response.status === 204) {
      location.assign("/");
      return;
    }
    let code = null;
    try {
      code = (await response.json()).code;
    } catch {
      // Not a problem detail: fall back on the status below.
    }
    if (code && I18N.has(code)) {
      say(code, "error");
    } else {
      message = null;
      status.textContent = I18N.t("HTTP_ERROR", { status: response.status });
      status.className = "status error";
    }
  } catch {
    say("NETWORK", "error");
  } finally {
    form.querySelector("fieldset").disabled = false;
  }
});
