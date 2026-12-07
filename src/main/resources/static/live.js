// Refresh public standings only while they are visible.
window.setInterval(() => {
  if (document.visibilityState === "visible") window.location.reload();
}, 30000);
