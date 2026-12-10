const motion = matchMedia("(prefers-reduced-motion: reduce)");
const logos = document.querySelectorAll("[data-glass-reveal]");
const visible = "IntersectionObserver" in window ? new IntersectionObserver(entries => {
  for (const entry of entries) {
    if (!entry.isIntersecting) continue;
    visible.unobserve(entry.target);
    reveal(entry.target);
  }
}) : null;

function reveal(logo) {
  if (!motion.matches) logo.classList.add("is-revealing");
}

for (const logo of logos) {
  const mark = logo.querySelector(".glass-reveal__mark");
  mark.addEventListener("animationend", () => logo.classList.remove("is-revealing"));
  logo.addEventListener("pointerenter", event => {
    if (event.pointerType !== "touch") reveal(logo);
  });
  if (visible) visible.observe(logo);
  else reveal(logo);
}

motion.addEventListener("change", () => {
  for (const logo of logos) logo.classList.remove("is-revealing");
});
