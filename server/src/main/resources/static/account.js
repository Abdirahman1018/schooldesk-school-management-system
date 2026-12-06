const passwordForm = document.querySelector("#password-form");
const messageBox = document.querySelector("#form-message");
let csrfToken = "";

function showMessage(text, success = false) {
  messageBox.textContent = text;
  messageBox.className = `account-message${success ? " success" : " error"}`;
  messageBox.hidden = false;
}

async function readResponse(response) {
  if (response.status === 401) {
    location.href = "/login.html";
    throw new Error("Your sign-in has expired. Please sign in again.");
  }
  const body = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(body.detail || body.message || `Request failed (${response.status}).`);
  return body;
}

async function initializeAccount() {
  const csrf = await readResponse(await fetch("/api/csrf", { credentials: "same-origin" }));
  csrfToken = csrf.token;
  document.querySelector("#logout-csrf").value = csrfToken;
  const me = await readResponse(await fetch("/api/me", { credentials: "same-origin" }));
  document.querySelector("#username").textContent = me.username;
  document.querySelector("#user-role").textContent = me.roles.join(", ");
  document.querySelector("#school-name").textContent = me.schoolName;
  if (me.mustChangePassword) {
    document.querySelector("#required-notice").hidden = false;
    document.querySelectorAll(".sidebar nav .nav-item:not([aria-current='page'])").forEach(link => link.hidden = true);
  }
}

passwordForm.addEventListener("submit", async event => {
  event.preventDefault();
  messageBox.hidden = true;
  const currentPassword = passwordForm.elements.currentPassword.value;
  const newPassword = passwordForm.elements.newPassword.value;
  const confirmPassword = passwordForm.elements.confirmPassword.value;
  if (newPassword !== confirmPassword) {
    showMessage("The new passwords do not match.");
    passwordForm.elements.confirmPassword.focus();
    return;
  }
  if (newPassword.length < 14) {
    showMessage("Choose a new password with at least 14 characters.");
    passwordForm.elements.newPassword.focus();
    return;
  }
  const submit = document.querySelector("#change-password");
  submit.disabled = true;
  try {
    const result = await readResponse(await fetch("/api/me/password", {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json", "X-CSRF-TOKEN": csrfToken },
      body: JSON.stringify({ currentPassword, newPassword })
    }));
    passwordForm.reset();
    showMessage(result.message, true);
    if (new URLSearchParams(location.search).has("required")) {
      document.querySelector("#required-notice").hidden = true;
      document.querySelectorAll(".sidebar nav .nav-item").forEach(link => link.hidden = false);
      history.replaceState(null, "", "/account.html");
    }
  } catch (error) {
    showMessage(error.message);
  } finally {
    submit.disabled = false;
  }
});

initializeAccount().catch(error => showMessage(error.message));
