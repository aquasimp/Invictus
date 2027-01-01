(() => {
  const key = "invictus-theme";
  const modes = ["system", "light", "dark"];
  const root = document.documentElement;
  const systemTheme = matchMedia("(prefers-color-scheme: dark)");
  const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
  let saved;
  // Prevent a flash of the fallback dashboard before React replaces it.
  root.dataset.mounting = '';
  const reveal = () => delete root.dataset.mounting;
  const fallback = setTimeout(reveal, 6500);
  document.addEventListener('invictus:ready', () => {
    clearTimeout(fallback);
    reveal();
  }, {once: true});
  root.dataset.palette = "mono";
  try {
    const palette = localStorage.getItem("invictus-palette");
    if (["pastel", "ocean", "sage"].includes(palette)) root.dataset.palette = palette;
    saved = localStorage.getItem(key);
    if (localStorage.getItem("invictus-rail") === "compact") root.dataset.rail = "compact";
  } catch {}
  let choice = modes.includes(saved) ? saved : "system";
  let transitionTimer;

  function resolvedTheme() {
    if (choice !== "system") return choice;
    return systemTheme.matches ? "dark" : "light";
  }

  function applyTheme(animate = false) {
    if (root.dataset.theme === resolvedTheme()) return;
    clearTimeout(transitionTimer);

    if (!animate || reducedMotion.matches || document.hidden) {
      root.classList.remove("changing-theme");
      root.dataset.theme = resolvedTheme();
      return;
    }

    // Use CSS color transitions instead of View Transitions to avoid WebKit
    // snapshot crashes on mobile viewports while keeping reduced-motion instant.
    root.classList.add("changing-theme");
    root.dataset.theme = resolvedTheme();
    transitionTimer = window.setTimeout(() => {
      root.classList.remove("changing-theme");
    }, 260);
  }

  applyTheme();
  systemTheme.addEventListener("change", () => applyTheme(true));
  reducedMotion.addEventListener("change", () => {
    if (reducedMotion.matches) {
      clearTimeout(transitionTimer);
      root.classList.remove("changing-theme");
    }
  });

  document.addEventListener("DOMContentLoaded", () => {
    const control = document.querySelector(".theme-switch");
    if (!control) return;

    const radios = Array.from(control.querySelectorAll("input[type=radio]"));
    function select(mode) {
      choice = mode;
      radios.find(radio => radio.value === mode).checked = true;
      applyTheme(true);
    }

    select(choice);
    control.hidden = false;
    control.addEventListener("change", event => {
      select(event.target.value);
      try { localStorage.setItem(key, choice); } catch {}
    });
    window.addEventListener("storage", event => {
      if (event.key === key || event.key === null) select(modes.includes(event.newValue) ? event.newValue : "system");
    });
  });
})();
