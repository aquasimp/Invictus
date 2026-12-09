const passwordToggle = document.querySelector(".password-toggle");
if (passwordToggle) {
  const password = document.getElementById(passwordToggle.getAttribute("aria-controls"));
  passwordToggle.hidden = false;
  passwordToggle.addEventListener("click", () => {
    const show = password.type === "password";
    password.type = show ? "text" : "password";
    passwordToggle.setAttribute("aria-label", show ? "Hide password" : "Show password");
  });
}
