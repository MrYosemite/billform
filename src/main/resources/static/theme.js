// Light or dark: the system's setting until the user picks one with the switch, which is remembered like
// the language. Loaded in <head> so the saved theme applies before the page is drawn.
"use strict";

(() => {
  const STORAGE_KEY = "billform.theme";
  const THEMES = ["light", "dark"];
  const root = document.documentElement;
  const systemDark = matchMedia("(prefers-color-scheme: dark)");

  try {
    const saved = localStorage.getItem(STORAGE_KEY);
    if (THEMES.includes(saved)) {
      root.dataset.theme = saved;
    }
  } catch {
    // Storage blocked: the system's setting, and a choice lasts until the page is left.
  }

  const current = () => root.dataset.theme || (systemDark.matches ? "dark" : "light");

  function mark() {
    document.querySelectorAll("[data-theme-choice]").forEach(button =>
        button.setAttribute("aria-pressed", String(button.dataset.themeChoice === current())));
  }

  document.addEventListener("DOMContentLoaded", () => {
    document.querySelectorAll("[data-theme-choice]").forEach(button => button.addEventListener("click", () => {
      root.dataset.theme = button.dataset.themeChoice;
      try {
        localStorage.setItem(STORAGE_KEY, button.dataset.themeChoice);
      } catch {
        // Not remembered; it still applies to this page.
      }
      mark();
    }));
    systemDark.addEventListener("change", mark);
    mark();
  });
})();
