setupNavigation();
setupScorePreview();
setupEventLink();
protectRosterHistory();
document.querySelector(".nav.selected")?.scrollIntoView({block: "nearest"});

function protectRosterHistory() {
  const roster = document.querySelector("[data-private-roster]");
  if (!roster) return;
  // A cached history entry must recheck the session before showing the roster again.
  window.addEventListener("pagehide", event => {
    if (event.persisted) roster.hidden = true;
  });
  window.addEventListener("pageshow", event => {
    if (event.persisted) location.reload();
  });
}

function setupNavigation() {
  const toggle = document.querySelector("#menutoggle");
  const sidebar = document.querySelector("#sidebar");
  const close = sidebar.querySelector(".drawer-close");
  const mobile = matchMedia("(max-width: 760px)");

  function setOpen(open, moveFocus = true) {
    toggle.checked = open;
    toggle.setAttribute("aria-expanded", String(open));
    if (moveFocus) (open ? close : toggle).focus();
  }

  setOpen(false, false);
  close.addEventListener("click", () => setOpen(false));
  toggle.addEventListener("change", () => setOpen(toggle.checked));
  mobile.addEventListener("change", () => setOpen(false, false));

  document.addEventListener("keydown", event => {
    if (!mobile.matches || !toggle.checked) return;
    if (event.key === "Escape") {
      setOpen(false);
      return;
    }
    if (event.key !== "Tab") return;

    const controls = sidebar.querySelectorAll("a[href], button");
    const first = controls[0];
    const last = controls[controls.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  });
}

function setupScorePreview() {
  const form = document.querySelector(".scorecard");
  if (!form) return;

  const scores = ["impact", "execution", "originality"].map(name => form.elements[name]);
  const weights = [
    Number(form.dataset.weightImpact || 40),
    Number(form.dataset.weightExecution || 40),
    Number(form.dataset.weightOriginality || 20),
  ];
  const output = form.querySelector("output");
  const progress = document.querySelector("#score-progress");

  function update() {
    const complete = scores.every(input => input.value !== "" && input.validity.valid);
    const [impact, execution, originality] = scores.map(input => input.valueAsNumber);
    const total = complete
      ? (weights[0] * impact + weights[1] * execution + weights[2] * originality) / 10
      : 0;
    const rounded = Number.isInteger(total) ? String(total) : total.toFixed(1);
    output.textContent = complete ? "Weighted score · " + rounded + " / 100" : "";
    if (progress) progress.value = total;
  }

  form.addEventListener("input", update);
  update();
}

function setupEventLink() {
  const button = document.querySelector("[data-copy-event]");
  if (!button || !navigator.clipboard) return;
  const link = document.querySelector("#public-event-link");
  const status = document.querySelector("#event-copy-status");
  button.hidden = false;
  button.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(link?.href || location.origin + location.pathname);
      status.textContent = "Event link copied.";
    } catch {
      status.textContent = "Copy the address from the public event link.";
    }
  });
}
