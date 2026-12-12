(() => {
  const key = "invictus-theme";
  const modes = ["system", "light", "dark"];
  const root = document.documentElement;
  const systemTheme = matchMedia("(prefers-color-scheme: dark)");
  const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
  let saved;
  try { saved = localStorage.getItem(key); } catch {}
  let choice = modes.includes(saved) ? saved : "system";
  let activeTransition;

  function resolvedTheme() {
    if (choice !== "system") return choice;
    return systemTheme.matches ? "dark" : "light";
  }

  function applyTheme(animate = false) {
    activeTransition?.skipTransition();
    if (root.dataset.theme === resolvedTheme()) return;

    // The snapshot may finish after another click, so use the latest choice.
    const update = () => { root.dataset.theme = resolvedTheme(); };
    if (!animate || reducedMotion.matches || document.hidden || !document.startViewTransition) {
      update();
      return;
    }

    root.classList.add("changing-theme");
    const transition = document.startViewTransition(update);
    // A faster follow-up click can cancel the snapshot before it is ready.
    transition.ready.catch(() => {});
    activeTransition = transition;
    const cleanup = () => {
      if (activeTransition !== transition) return;
      activeTransition = undefined;
      root.classList.remove("changing-theme");
    };
    transition.finished.then(cleanup, cleanup);
  }

  applyTheme();
  systemTheme.addEventListener("change", () => applyTheme(true));
  reducedMotion.addEventListener("change", () => {
    if (reducedMotion.matches) activeTransition?.skipTransition();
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
