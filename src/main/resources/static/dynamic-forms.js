document.querySelectorAll("[data-dynamic-form]").forEach(setupDynamicForm);
document.querySelectorAll("[data-file-dropzone]").forEach(setupFileDropzone);
document.querySelectorAll("[data-select-all]").forEach(setupSelectAll);
setupConditionalTeamFields();

function setupSelectAll(master) {
  const scope = master.closest("form") || document;
  const targetName = master.dataset.selectAll;
  if (!targetName) return;
  master.addEventListener("change", () => {
    scope.querySelectorAll(`input[type=checkbox][name="${CSS.escape(targetName)}"]`).forEach(cb => {
      cb.checked = master.checked;
    });
  });
}

function setupConditionalTeamFields() {
  document.querySelectorAll("[data-team-registration]").forEach(section => {
    const team = section.querySelector("[name=team]");
    const teammates = section.querySelector("[name=teammates]");
    const details = section.querySelector("[data-team-details]");
    if (!teammates || !details) return;
    const sync = () => {
      const active = !(team && team.value) && Number(teammates.value) > 0;
      const intake = details.querySelector("[data-dynamic-form]");
      if (intake) {
        intake.dataset.containerActive = active ? "true" : "false";
        evaluateDynamicContainer(intake);
      }
    };
    section.addEventListener("input", sync);
    section.addEventListener("change", sync);
    section.addEventListener("invictus:team-toggle", sync);
    sync();
  });
}

function setupDynamicForm(container) {
  const form = container.closest("form");
  if (!form) return;
  container.querySelectorAll("input, select, textarea").forEach(el => {
    if (el.required) el.dataset.wasRequired = "true";
  });
  container.querySelectorAll("[data-other-wrap]").forEach(wrap => {
    const fieldId = wrap.dataset.otherWrap;
    const otherInput = wrap.querySelector("input");
    const syncOther = () => {
      const checked = form.querySelectorAll(`[name="cf_${CSS.escape(fieldId)}"]:checked`);
      const show = Array.from(checked).some(el => el.value === "__other__");
      wrap.hidden = !show;
      if (otherInput) {
        otherInput.disabled = !show;
        otherInput.required = show && wrap.closest("[data-field-id]")?.hidden === false;
      }
    };
    form.addEventListener("change", syncOther);
    syncOther();
  });

  form.addEventListener("input", () => evaluateDynamicContainer(container));
  form.addEventListener("change", () => evaluateDynamicContainer(container));
  evaluateDynamicContainer(container);
}

function evaluateDynamicContainer(container) {
  const form = container.closest("form");
  if (!form) return;
  const containerActive = container.dataset.containerActive !== "false";
  const nodes = Array.from(container.querySelectorAll("[data-field-id]"));
  const byId = new Map(nodes.map(el => [el.dataset.fieldId, el]));
  const visibility = new Map();

  function getValues(fieldId) {
    const el = byId.get(fieldId);
    if (!el) return [];
    if (el.dataset.fieldType === "CHECKBOXES" || el.dataset.fieldType === "SINGLE_CHOICE" || el.dataset.fieldType === "LINEAR_SCALE") {
      return Array.from(container.querySelectorAll(`[name="cf_${CSS.escape(fieldId)}"]:checked`))
        .map(input => input.value === "__other__"
          ? (container.querySelector(`[name="cf_other_${CSS.escape(fieldId)}"]`)?.value || "").trim()
          : input.value.trim())
        .filter(Boolean);
    }
    if (el.dataset.fieldType === "AGREEMENT") {
      const box = container.querySelector(`input[type=checkbox][name="cf_${CSS.escape(fieldId)}"]`);
      return box && box.checked ? ["Agreed"] : [];
    }
    if (el.dataset.fieldType === "FILE_UPLOAD") {
      const fileInput = container.querySelector(`input[type=file][name="cf_${CSS.escape(fieldId)}"]`);
      if (fileInput?.files?.length) return [fileInput.files[0].name];
      const keep = container.querySelector(`input[name="cf_keep_${CSS.escape(fieldId)}"]`)?.value;
      return keep ? [keep] : [];
    }
    const input = container.querySelector(`[name="cf_${CSS.escape(fieldId)}"]`);
    return input && input.value.trim() ? [input.value.trim()] : [];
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
    el.querySelectorAll("input, select, textarea").forEach(ctrl => {
      if (ctrl.closest("[data-other-wrap]")) return;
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
    const file = input.files?.[0];
    if (!file) {
      status.textContent = "";
      status.classList.remove("error");
      return;
    }
    const ext = file.name.includes(".") ? file.name.split(".").pop().toLowerCase() : "";
    if (allowed.length && !allowed.includes(ext)) {
      status.textContent = `Unsupported .${ext || "file"} — allowed: ${allowed.map(e => "." + e.toUpperCase()).join(", ")}`;
      status.classList.add("error");
      return;
    }
    if (file.size > maxMb * 1024 * 1024) {
      status.textContent = `${file.name} (${formatBytes(file.size)}) exceeds the ${maxMb} MB limit.`;
      status.classList.add("error");
      return;
    }
    status.classList.remove("error");
    status.textContent = `Selected: ${file.name} · ${formatBytes(file.size)}`;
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
    if (e.dataTransfer?.files?.length) {
      input.files = e.dataTransfer.files;
      input.dispatchEvent(new Event("change", { bubbles: true }));
    }
  });

  if (clearBtn && keepInput && keptBadge) {
    clearBtn.addEventListener("click", () => {
      keepInput.value = "";
      keptBadge.hidden = true;
      if (input.dataset.wasRequired === "true") input.required = true;
    });
  }
}
