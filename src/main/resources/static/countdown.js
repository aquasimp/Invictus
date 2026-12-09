const timer = document.querySelector("#countdown");
if (timer) startCountdown(timer);

function startCountdown(timer) {
  const deadline = Number(timer.dataset.deadline);
  if (!Number.isFinite(deadline)) return;

  const fallback = timer.querySelector(".countdown-fallback");
  const grid = timer.querySelector(".countdown-grid");
  const cells = Array.from(grid.querySelectorAll(".countdown-cell"));
  const digits = cells.map(cell => cell.querySelector("strong"));

  function renderTime() {
    const secondsLeft = Math.ceil((deadline - Date.now()) / 1000);
    if (secondsLeft <= 0) {
      grid.hidden = true;
      fallback.textContent = "Submissions closed";
      fallback.hidden = false;
      return false;
    }

    const days = Math.floor(secondsLeft / 86400);
    const hours = Math.floor(secondsLeft / 3600) % 24;
    const minutes = Math.floor(secondsLeft / 60) % 60;
    const seconds = secondsLeft % 60;
    cells[0].hidden = days === 0;
    [days, hours, minutes, seconds].forEach((value, index) => {
      digits[index].textContent = index === 0 ? String(value) : String(value).padStart(2, "0");
    });
    fallback.hidden = true;
    grid.hidden = false;
    return true;
  }

  if (renderTime()) {
    const interval = setInterval(() => {
      if (!renderTime()) clearInterval(interval);
    }, 1000);
  }
}
