document.querySelectorAll("[data-dynamic-form]").forEach(setupDynamicForm);
document.addEventListener("invictus:preview", event => {
  setupDynamicForm(event.target);
  event.target.querySelectorAll("[data-file-dropzone]").forEach(setupFileDropzone);
});
document.querySelectorAll("[data-file-dropzone]").forEach(setupFileDropzone);
document.querySelectorAll("[data-select-all]").forEach(setupSelectAll);
setupConditionalTeamFields();

document.querySelectorAll("form.form[method=post]").forEach(enhanceForm);

function setupSelectAll(master) {
  // Roster rows belong to the bulk form via the HTML form attribute.
  const boxes = Array.from(master.form.elements).filter(input =>
    input.type === "checkbox" && input.name === master.dataset.selectAll && !input.disabled);
  function sync() {
    const count = boxes.filter(box => box.checked).length;
    master.checked = count > 0 && count === boxes.length;
    master.indeterminate = count > 0 && count < boxes.length;
    master.setCustomValidity(count ? "" : "Select at least one entry.");
  }
  master.addEventListener("change", () => {
    boxes.forEach(box => { box.checked = master.checked; });
    sync();
  });
  boxes.forEach(box => box.addEventListener("change", sync));
  sync();
}

function setupConditionalTeamFields() {
  document.querySelectorAll("[data-team-registration]").forEach(section => {
    const team = section.querySelector("[name=team]");
    const teammates = section.querySelector("[name=teammates]");
    const newTeam = section.querySelector("[data-new-team]");
    const details = section.querySelector("[data-team-details]");
    for (const option of [...teammates.options]) {
      if (Number(option.value) > 0 && Number(option.value) < Number(section.dataset.minPlaces)) option.remove();
    }
    const invite = section.querySelector("[data-invite-field]");
    const sync = () => {
      if (invite) {
        const needed = team?.selectedOptions[0]?.dataset.inviteOnly === "true";
        invite.hidden = !needed;
        const code = invite.querySelector("input");
        code.disabled = !needed;
        code.required = needed;
      }
      newTeam.hidden = Boolean(team?.value);
      teammates.disabled = newTeam.hidden;
      const active = !newTeam.hidden && Number(teammates.value) > 0;
      details.hidden = !active;
      for (const input of details.querySelectorAll("[name=teamName], [name=track], [name=inviteOnly]")) {
        input.disabled = !active;
        if (input.type !== "checkbox") input.required = active;
      }
      const intake = details.querySelector("[data-dynamic-form]");
      if (intake) {
        intake.dataset.containerActive = String(active);
        evaluateDynamicContainer(intake);
      }
    };
    section.addEventListener("input", sync);
    section.addEventListener("change", sync);
    sync();
  });
}

function setupDynamicForm(container) {
  container.querySelectorAll("input, select, textarea").forEach(el => {
    if (el.required || (el.type === "file" && el.closest("[data-required=true]"))) el.dataset.wasRequired = "true";
  });
  container.addEventListener("input", () => evaluateDynamicContainer(container));
  container.addEventListener("change", () => evaluateDynamicContainer(container));
  evaluateDynamicContainer(container);
}

function evaluateDynamicContainer(container) {
  const containerActive = container.dataset.containerActive !== "false";
  const nodes = Array.from(container.querySelectorAll("[data-field-id]"));
  const byId = new Map(nodes.map(el => [el.dataset.fieldId, el]));
  const visibility = new Map();

  function getValues(fieldId) {
    const el = byId.get(fieldId);
    if (!el) return [];
    const input = el.querySelector("input:not([type=hidden]), select, textarea");
    if (!input) return [];
    if (el.dataset.fieldType === "AGREEMENT") return input.checked ? ["Agreed"] : [];
    if (input.type === "file") {
      const kept = el.querySelector("[data-keep-token]");
      const name = input.files[0]?.name.trim().replace(/[^a-zA-Z0-9._-]/gu, "_").slice(-160) || (kept?.value && kept.dataset.fileName);
      return name ? [name] : [];
    }
    if (input.type === "radio" || input.type === "checkbox") {
      return Array.from(el.querySelectorAll("input:checked"), choice =>
        choice.value === "__other__" ? el.querySelector("[data-other-wrap] input")?.value.trim() : choice.value
      ).filter(Boolean);
    }
    return input.value.trim() ? [input.value.trim()] : [];
  }

  function isVisible(fieldId, visiting = new Set()) {
    if (!containerActive) return false;
    if (visibility.has(fieldId)) return visibility.get(fieldId);
    if (visiting.has(fieldId)) return false;
    visiting.add(fieldId);
    const el = byId.get(fieldId);
    if (!el) return false;
    const parentId = el.dataset.conditionField;
    let show = true;
    if (parentId) {
      if (!isVisible(parentId, visiting)) {
        show = false;
      } else {
        const op = el.dataset.conditionOp || "EQUALS";
        const expected = (el.dataset.conditionValue || "").trim().toLowerCase();
        const vals = getValues(parentId);
        if (op === "NOT_EMPTY") show = vals.length > 0;
        else if (vals.length === 0) show = op === "NOT_EQUALS";
        else if (op === "EQUALS") show = vals.some(v => v.toLowerCase() === expected);
        else if (op === "NOT_EQUALS") show = vals.every(v => v.toLowerCase() !== expected);
        else if (op === "CONTAINS") show = vals.some(v => v.toLowerCase().includes(expected));
      }
    }
    visibility.set(fieldId, show);
    return show;
  }

  for (const el of nodes) {
    const show = isVisible(el.dataset.fieldId);
    el.hidden = !show;
    if (el.dataset.fieldType === "CHECKBOXES") {
      const count = el.querySelectorAll("input:checked").length;
      const min = Math.max(Number(el.dataset.minChoices || 0), 1);
      const max = Number(el.dataset.maxChoices || Infinity);
      const missing = count < min && (count > 0 || el.dataset.required === "true");
      el.querySelector("input").setCustomValidity(missing
        ? "Choose at least " + min + (min === 1 ? " option." : " options.")
        : count > max ? "Choose at most " + max + " options." : "");
    }
    const phone = el.querySelector("input[type=tel]");
    if (phone) {
      const number = phone.value.trim();
      const valid = /^[+0-9()\s-]{7,20}$/.test(number) && number.replace(/\D/g, "").length >= 7;
      phone.setCustomValidity(number && !valid ? "Enter a phone number with at least 7 digits." : "");
    }
    const other = el.querySelector("[data-other-wrap]");
    if (other) {
      other.hidden = !show || !el.querySelector('input[value="__other__"]:checked');
    }
    el.querySelectorAll("input, select, textarea").forEach(ctrl => {
      if (other?.contains(ctrl)) {
        ctrl.disabled = other.hidden;
        ctrl.required = !other.hidden;
        return;
      }
      ctrl.disabled = !show;
      if (ctrl.dataset.wasRequired === "true") {
        const keep = el.querySelector("[data-keep-token]")?.value;
        ctrl.required = show && !(ctrl.type === "file" && keep);
      }
    });
  }
}

function setupFileDropzone(zone) {
  const input = zone.querySelector("input[type=file]");
  const status = zone.querySelector("[data-file-status]");
  const keepInput = zone.querySelector("[data-keep-token]");
  const keptBadge = zone.querySelector("[data-kept-file]");
  const clearBtn = zone.querySelector("[data-clear-kept-file]");
  const maxMb = Number(zone.dataset.maxMb || 15);
  const allowed = (zone.dataset.allowedExt || "").split(",").map(s => s.trim().toLowerCase()).filter(Boolean);
  if (!input || !status) return;

  function formatBytes(n) {
    if (n < 1024) return n + " B";
    if (n < 1024 * 1024) return (n / 1024).toFixed(1) + " KB";
    return (n / (1024 * 1024)).toFixed(1) + " MB";
  }

  function updateFile() {
    input.setCustomValidity("");
    const file = input.files?.[0];
    if (!file) {
      status.textContent = "";
      status.classList.remove("error");
      return;
    }
    const ext = file.name.includes(".") ? file.name.split(".").pop().toLowerCase() : "";
    if (file.size === 0) {
      status.textContent = "This file is empty. Choose a file with content.";
    } else if (allowed.length && !allowed.includes(ext)) {
      status.textContent = `Unsupported .${ext || "file"} — allowed: ${allowed.map(e => "." + e.toUpperCase()).join(", ")}`;
    } else if (file.size > maxMb * 1024 * 1024) {
      status.textContent = `${file.name} (${formatBytes(file.size)}) exceeds the ${maxMb} MB limit.`;
    } else {
      status.classList.remove("error");
      status.textContent = `Selected: ${file.name} · ${formatBytes(file.size)}`;
      return;
    }
    status.classList.add("error");
    input.setCustomValidity(status.textContent);
  }

  input.addEventListener("change", updateFile);
  zone.addEventListener("dragover", e => {
    e.preventDefault();
    zone.classList.add("is-dragover");
  });
  zone.addEventListener("dragleave", () => zone.classList.remove("is-dragover"));
  zone.addEventListener("drop", e => {
    e.preventDefault();
    zone.classList.remove("is-dragover");
    if (e.dataTransfer?.files?.length > 1) {
      status.textContent = "Drop one file at a time. Your selection hasn’t changed.";
      status.classList.add("error");
    } else if (e.dataTransfer?.files?.length) {
      input.files = e.dataTransfer.files;
      input.dispatchEvent(new Event("change", { bubbles: true }));
    }
  });

  if (clearBtn && keepInput && keptBadge) {
    clearBtn.addEventListener("click", () => {
      keepInput.value = "";
      keptBadge.hidden = true;
      input.required = zone.dataset.required === "true";
      input.dispatchEvent(new Event("change", { bubbles: true }));
    });
  }
}

document.querySelectorAll("[data-event-path]").forEach(node => {
  node.textContent = location.origin + node.textContent;
});

document.querySelectorAll("[data-members][data-min][data-max]").forEach(group => {
  const min = Number(group.dataset.min);
  const max = Number(group.dataset.max);
  const slots = [...group.querySelectorAll(".member-slot")];
  const add = group.querySelector("[data-add-member]");
  const remove = group.querySelector("[data-remove-member]");
  let count = Math.max(min, Number(group.dataset.count));

  function validate() {
    const genders = [...group.querySelectorAll("select:enabled")];
    genders[0]?.setCustomValidity(genders.some(field => field.value === "Woman")
      ? "" : "Include at least one female member, counting the leader.");
    const seen = new Set();
    for (const email of group.querySelectorAll("[type=email]:enabled")) {
      const value = email.value.trim().toLowerCase();
      email.setCustomValidity(value && seen.has(value) ? "Each member needs a different email address." : "");
      if (value) seen.add(value);
    }
  }
  function render() {
    slots.forEach((slot, index) => {
      slot.disabled = slot.hidden = index + 1 >= count;
    });
    group.querySelector("[data-member-total]").textContent = count + " of " + max + " members";
    if (add) add.disabled = count >= max;
    if (remove) remove.disabled = count <= min;
    validate();
  }
  add?.addEventListener("click", () => {
    count++;
    render();
    slots[count - 2].querySelector("input").focus();
  });
  remove?.addEventListener("click", () => {
    count--;
    render();
    if (remove.disabled) add.focus();
  });
  group.addEventListener("input", validate);
  group.addEventListener("change", validate);
  render();
});

function setupFormRules(form) {
  const { startsAt, endsAt, opensAt, closesAt, minTeamSize, maxTeamSize, participationMode,
    teamMembers, deckPolicy, impactWeight, executionWeight, originalityWeight } = form.elements;
  const formats = [...form.querySelectorAll("[name=allowedDeckTypes]")];
  const weights = [impactWeight, executionWeight, originalityWeight];
  const total = document.createElement("output");
  if (impactWeight) impactWeight.closest("details").append(total);

  // Compare the entered IST wall times on the same timeline, independent of browser timezone.
  // WebKit can return NaN for datetime-local.valueAsNumber even when the input is valid.
  const timestamp = input => input.value ? Date.parse(input.value + "Z") : NaN;
  function sync() {
    const end = closesAt?.value ? closesAt : startsAt;
    endsAt?.setCustomValidity(timestamp(endsAt) <= timestamp(startsAt)
      ? "Choose an end time after the start." : "");
    closesAt?.setCustomValidity(timestamp(closesAt) > timestamp(startsAt)
      ? "Close registration by the activity start." : "");
    opensAt?.setCustomValidity(timestamp(opensAt) >= timestamp(end)
      ? "Open registration before it closes." : "");

    if (minTeamSize && maxTeamSize) {
      const active = !participationMode || participationMode.value === "TEAM";
      for (const input of [minTeamSize, maxTeamSize]) {
        input.disabled = !active;
        input.required = active;
        if (participationMode) input.closest(".form-row").hidden = !active;
      }
      maxTeamSize.setCustomValidity(Number(maxTeamSize.value) < Number(minTeamSize.value)
        ? "Maximum team size must be at least the minimum." : "");
    }
    if (participationMode && form.elements.memberDetails) {
      const active = participationMode.value === "TEAM";
      form.querySelector("[data-team-options]").hidden = !active;
      const { memberDetails, requireWoman } = form.elements;
      requireWoman.disabled = !active;
      if (requireWoman.checked) memberDetails.checked = true;
      memberDetails.disabled = !active || requireWoman.checked;
    }
    if (form.elements.submissions) {
      const { submissions, submitBy, submitFrom } = form.elements;
      const group = form.querySelector("[data-submissions]");
      group.hidden = !submissions.checked;
      submitBy.required = submissions.checked;
      submitBy.setCustomValidity(submissions.checked && timestamp(submitFrom) >= timestamp(submitBy)
        ? "Choose a deadline after submissions open." : "");
      const accepted = [...group.querySelectorAll("[name=formats]")];
      accepted[0].setCustomValidity(submissions.checked && !accepted.some(el => el.checked)
        ? "Select at least one format." : "");
    }
    if (teamMembers) {
      const members = teamMembers.value.split(/[,\r\n]+/).map(s => s.trim()).filter(Boolean);
      const size = members.length + 1;
      const { minMembers, maxMembers } = teamMembers.dataset;
      teamMembers.setCustomValidity(members.some(name => name.length > 80)
        ? "Use at most 80 characters per name."
        : size < Number(minMembers) || size > Number(maxMembers)
          ? "Include " + minMembers + "–" + maxMembers + " people counting yourself. Current total is " + size + "."
          : "");
    }
    if (deckPolicy && formats.length) {
      const active = deckPolicy.value !== "DISABLED";
      formats[0].closest(".form-row").hidden = !active;
      formats[0].setCustomValidity(active && !formats.some(input => input.checked)
        ? "Choose at least one file format." : "");
    }
    if (impactWeight) {
      const sum = weights.reduce((n, input) => n + Number(input.value), 0);
      total.textContent = "Total weight · " + sum + " / 100%";
      total.classList.toggle("error", sum !== 100);
      originalityWeight.setCustomValidity(sum === 100 ? "" : "The three weights must add up to 100%.");
    }
  }
  form.addEventListener("input", sync);
  form.addEventListener("change", sync);
  sync();
}

function enhanceForm(form) {
  setupFormRules(form);
  let busy = false;
  let invalid;
  const message = document.createElement("p");
  message.className = "form-error alert-box";
  message.setAttribute("role", "alert");
  message.tabIndex = -1;
  message.hidden = true;

  function clearError() {
    invalid?.removeAttribute("aria-invalid");
    invalid = undefined;
    message.hidden = true;
  }
  function showError(text, field) {
    clearError();
    message.textContent = text;
    const target = field?.closest(".field") || field?.closest(".check, label");
    if (target) {
      invalid = field;
      field.setAttribute("aria-invalid", "true");
      target.after(message);
    } else {
      form.append(message);
    }
    message.hidden = false;
    (invalid || message).focus();
    message.scrollIntoView({ block: "nearest" });
  }

  form.addEventListener("invalid", event => {
    const field = event.target;
    if (field !== Array.from(form.elements).find(input => input.willValidate && !input.validity.valid)) return;
    const details = field.closest("details");
    if (details) details.open = true;
    showError(field.validity.patternMismatch && field.title ? field.title : field.validationMessage, field);
  }, true);
  form.addEventListener("input", clearError);
  form.addEventListener("change", clearError);
  form.addEventListener("submit", async event => {
    if (event.defaultPrevented) return;
    event.preventDefault();
    if (busy) return;
    clearError();
    const submit = event.submitter || form.querySelector("button:not([type=button])");
    const formData = new FormData(form, event.submitter);
    const multipart = form.enctype === "multipart/form-data";
    if (multipart) {
      const size = Array.from(formData.values()).reduce((n, value) => n + (value.size || 0), 0);
      if (size >= 60 * 1024 * 1024) {
        showError("Choose smaller files to keep the entire form under 60 MB.");
        return;
      }
    }
    let navigating = false;
    busy = true;
    submit.disabled = true;
    submit.setAttribute("aria-busy", "true");
    try {
      const response = await fetch(form.action, {
        method: "POST",
        body: multipart ? formData : new URLSearchParams(formData),
        headers: { "X-Invictus-Form": "preview", "X-CSRF-Token": form.elements._csrf.value }
      });
      if (response.ok && response.redirected) {
        const destination = new URL(response.url);
        // Fetch omits the redirect fragment. Stay at the activity that was just changed.
        const activity = form.closest("article[id^=activity-]");
        const next = form.elements.next?.value;
        if (next?.startsWith(destination.pathname + "#")) destination.hash = next.split("#")[1];
        form.dispatchEvent(new Event("invictus:saved"));
        if (activity && destination.pathname.startsWith("/events/")) destination.hash = activity.id;
        if (activity && destination.pathname === location.pathname) {
          history.replaceState(history.state, "", destination);
          location.reload();
        } else {
          location.assign(destination.href);
        }
        navigating = true;
        return;
      }
      const page = new DOMParser().parseFromString(await response.text(), "text/html");
      showError(page.querySelector(".auth-error span, .pageheading p")?.textContent
        || "Reload the page and check your session before trying again.");
    } catch {
      showError("Connection interrupted. Check your workspace before submitting again.");
    } finally {
      const reset = () => {
        busy = false;
        submit.disabled = false;
        submit.removeAttribute("aria-busy");
      };
      if (navigating) {
        window.addEventListener("pageshow", reset, { once: true });
        setTimeout(reset, 12000);
      } else reset();
    }
  });
}
