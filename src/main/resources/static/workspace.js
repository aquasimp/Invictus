setupNavigation();
setupScorePreview();
document.querySelectorAll("form.form[method=post]").forEach(enhanceForm);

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
  const output = form.querySelector("output");
  const progress = document.querySelector("#score-progress");

  function update() {
    const complete = scores.every(input => input.value !== "" && input.validity.valid);
    const [impact, execution, originality] = scores.map(input => input.valueAsNumber);
    const total = complete ? 4 * impact + 4 * execution + 2 * originality : 0;
    output.textContent = complete ? "Weighted score · " + total + " / 100" : "";
    if (progress) progress.value = total;
  }

  form.addEventListener("input", update);
  update();
}

function enhanceForm(form) {
  const submit = form.querySelector("button");
  const message = document.createElement("p");
  message.className = "error";
  message.setAttribute("role", "alert");
  message.hidden = true;

  function showError(text, field) {
    message.textContent = text;
    message.hidden = false;
    const label = field?.closest("label");
    if (label) {
      field.setAttribute("aria-invalid", "true");
      label.after(message);
      field.focus();
    } else {
      submit.before(message);
    }
  }

  form.addEventListener("invalid", event => {
    if (form.querySelector(":invalid") === event.target) {
      showError(event.target.validationMessage, event.target);
    }
  }, true);
  form.addEventListener("input", event => {
    event.target.removeAttribute("aria-invalid");
    message.hidden = true;
  });

  form.addEventListener("submit", async event => {
    event.preventDefault();
    if (submit.disabled) return;
    submit.disabled = true;
    message.hidden = true;
    try {
      // The preview request leaves the flash message for the visible navigation.
      const response = await fetch(form.action, {
        method: "POST",
        body: new URLSearchParams(new FormData(form)),
        headers: { "X-Invictus-Form": "preview" }
      });
      if (response.ok && response.redirected) {
        location.assign(response.url);
        return;
      }
      const page = new DOMParser().parseFromString(await response.text(), "text/html");
      const reason = page.querySelector(".pageheading p")?.textContent
        || "Reload the page and check your session before trying again.";
      const fieldErrors = {
        email: /email address/i,
        password: /password/i,
        link: /HTTPS project URL/i,
        code: /pass reference/i
      };
      const name = Object.keys(fieldErrors).find(field => form.elements[field] && fieldErrors[field].test(reason));
      showError(reason, name && form.elements[name]);
    } catch {
      showError("Connection interrupted. Check the workspace for your changes before submitting again.");
    } finally {
      submit.disabled = false;
    }
  });
}
