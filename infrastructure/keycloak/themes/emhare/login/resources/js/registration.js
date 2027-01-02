// Author: Tinashe K
// Email is the initial username only. Keycloak must allow the provisioner to rename it later.
document.addEventListener("DOMContentLoaded", () => {
  const form = document.querySelector("#kc-register-form");
  const username = form?.querySelector('input[name="username"]');
  const email = form?.querySelector('input[name="email"]');
  if (!username || !email) return;

  const copyEmail = () => {
    username.value = email.value.trim();
  };
  copyEmail();
  email.addEventListener("input", copyEmail);
  email.addEventListener("change", copyEmail);
  form.addEventListener("submit", copyEmail, true);
  form.addEventListener("formdata", (event) => {
    event.formData.set("username", email.value.trim());
  });

  // Keep Keycloak validation messages visible alongside the email address.
  const group = username.closest(".pf-v5-c-form__group, .pf-v6-c-form__group");
  const errors = form.querySelector("#input-error-container-username");
  if (errors) form.querySelector("#input-error-container-email")?.after(errors);
  username.type = "hidden";
  if (group) group.style.display = "none";
  else form.querySelector('label[for="username"]')?.setAttribute("hidden", "");
  if (document.activeElement === username) email.focus();
});
