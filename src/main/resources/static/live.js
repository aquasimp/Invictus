const standings = document.querySelector("#standings");
let refreshing = false;
async function refreshStandings() {
  if (document.hidden || refreshing || standings.dataset.final === "true") return;
  refreshing = true;
  try {
    const response = await fetch("/leaderboard", {cache: "no-store"});
    if (!response.ok) return;
    const page = new DOMParser().parseFromString(await response.text(), "text/html");
    const next = page.querySelector("#standings");
    if (!next) return;
    const currentList = standings.querySelector(".tablewrap, .empty");
    const nextList = next.querySelector(".tablewrap, .empty");
    if (!currentList.isEqualNode(nextList)) {
      const scores = new Map(Array.from(currentList.querySelectorAll("[data-team]"), row => [row.dataset.team, row.cells[2].textContent.trim()]));
      nextList.querySelectorAll("[data-team]").forEach(row => {
        if (scores.get(row.dataset.team) !== row.cells[2].textContent.trim()) {
          row.classList.add("changed");
          row.addEventListener("animationend", () => row.classList.remove("changed"), {once: true});
        }
      });
      if (currentList.matches(".tablewrap") && nextList.matches(".tablewrap")) {
        currentList.querySelector("tbody").replaceChildren(...nextList.querySelector("tbody").children);
      } else {
        currentList.replaceWith(nextList);
      }
    }
    if (next.dataset.final === "true") {
      clearInterval(timer);
      standings.dataset.final = "true";
      standings.querySelector(".pill").replaceWith(next.querySelector(".pill"));
      document.querySelector(".pageheading").replaceWith(page.querySelector(".pageheading"));
      document.title = page.title;
    }
  } catch { /* Keep the last received standings if the connection is interrupted. */ }
  finally { refreshing = false; }
}
const timer = setInterval(refreshStandings, 30000);
document.addEventListener("visibilitychange", refreshStandings);
