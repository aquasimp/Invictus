setupNavigation();
protectRosterHistory();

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
