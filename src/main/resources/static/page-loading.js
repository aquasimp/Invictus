(() => {
  const content = document.querySelector("[data-loading-content]");
  const skeleton = document.querySelector("[data-page-skeleton]");
  const status = document.querySelector("[data-loading-status]");
  const drawer = document.querySelector("#menutoggle");
  if (!content || !skeleton || !status) return;
  let cancelLoading;

  // Keep the real header and navigation available during the first React render.
  if (!document.documentElement.dataset.reactShell && !content.contains(document.activeElement)) {
    const showTimer = setTimeout(() => {
      if (content.contains(document.activeElement)) return;
      skeleton.dataset.layout = layoutFor(location.pathname);
      skeleton.hidden = false;
      content.setAttribute("aria-busy", "true");
      status.textContent = "Loading page.";
    }, 160);
    const fallback = setTimeout(finish, 6500);
    function finish() {
      clearTimeout(showTimer);
      clearTimeout(fallback);
      document.removeEventListener("invictus:ready", finish);
      cancelLoading = undefined;
      skeleton.hidden = true;
      content.removeAttribute("aria-busy");
      status.textContent = "";
    }
    cancelLoading = finish;
    document.addEventListener("invictus:ready", finish);
  }

  function layoutFor(pathname) {
    if (["/", "/hackathon", "/logout"].includes(pathname)) return "feature";
    if (["/events", "/teams", "/projects", "/judge", "/participant/events", "/organiser/events"].includes(pathname)) {
      return "cards";
    }
    if (["/leaderboard", "/admin"].includes(pathname) || pathname.endsWith("/roster")) return "table";
    if (["/login", "/register", "/submission", "/account/password", "/verify"].includes(pathname)
        || pathname.startsWith("/judge/project/") || /\/(?:edit|new)$/.test(pathname)) {
      return "form";
    }
    if (/^\/(?:events\/[^/]+(?:\/activities\/\d+)?|[a-z0-9-]+)$/.test(pathname)) return "form";
    return "panels";
  }

  function clearLoading() {
    cancelLoading?.();
  }

  function queueLoading(url, signal, fromForm = false) {
    if (url.origin !== location.origin || url.pathname.startsWith("/files/") || /\.(?:csv|eml|pdf|png|zip)$/i.test(url.pathname) || signal?.aborted) return;
    clearLoading();
    let previousFocus;
    const showTimer = setTimeout(() => {
      if (drawer?.checked) {
        drawer.checked = false;
        drawer.dispatchEvent(new Event("change"));
      }
      document.dispatchEvent(new Event("invictus:close-drawer"));
      if (content.contains(document.activeElement)) previousFocus = document.activeElement;
      const path = fromForm && url.pathname !== "/logout" ? location.pathname : url.pathname;
      skeleton.dataset.layout = layoutFor(path);
      content.setAttribute("aria-busy", "true");
      content.inert = true;
      skeleton.hidden = false;
      status.textContent = "Loading page…";
    }, 180);

    // Leave the current page usable if the browser never reports an interrupted navigation.
    const resetTimer = setTimeout(stop, 12000);
    function stop() {
      clearTimeout(showTimer);
      clearTimeout(resetTimer);
      signal?.removeEventListener("abort", stop);
      cancelLoading = undefined;
      if (skeleton.hidden) return;
      skeleton.hidden = true;
      content.inert = false;
      content.removeAttribute("aria-busy");
      status.textContent = "";
      if (previousFocus && document.activeElement === document.body) {
        previousFocus.focus({preventScroll: true});
      }
    }

    cancelLoading = stop;
    signal?.addEventListener("abort", stop, {once: true});
  }

  window.addEventListener("pagehide", clearLoading);
  window.addEventListener("pageshow", event => {
    if (event.persisted) clearLoading();
  });
  document.addEventListener("keydown", event => {
    if (event.key === "Escape") clearLoading();
  });

  if (window.navigation) {
    navigation.addEventListener("navigate", event => {
      if (event.destination.sameDocument || event.downloadRequest != null) return;
      queueMicrotask(() => {
        if (!event.defaultPrevented) queueLoading(new URL(event.destination.url), event.signal, event.formData != null);
      });
    });
    return;
  }

  document.addEventListener("click", event => {
    if (event.button !== 0 || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return;
    const link = event.composedPath().find(node => node instanceof HTMLAnchorElement && node.hasAttribute("href"));
    if (!link || link.hasAttribute("download") || (link.target && link.target.toLowerCase() !== "_self")) return;
    const url = new URL(link.href);
    if (url.href.includes("#") && url.href.split("#")[0] === location.href.split("#")[0]) return;
    queueMicrotask(() => {
      if (!event.defaultPrevented) queueLoading(url);
    });
  });

  document.addEventListener("submit", event => {
    const form = event.target;
    const button = event.submitter;
    const target = button?.getAttribute("formtarget") ?? form.target;
    const method = (button?.getAttribute("formmethod") ?? form.method).toLowerCase();
    if ((target && target.toLowerCase() !== "_self") || method === "dialog") return;
    const url = new URL(button?.hasAttribute("formaction") ? button.formAction : form.action);
    queueMicrotask(() => {
      if (!event.defaultPrevented) queueLoading(url, undefined, method === "post");
    });
  });
})();
