let csrf = "";
let resetStaffId = null;
const alertBox = document.querySelector("#admin-alert");
const resetDialog = document.querySelector("#reset-dialog");
const safe = value => String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;", "'":"&#39;"}[c]));
function message(text) { alertBox.textContent = text; alertBox.hidden = !text; }

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.body) {
    headers["Content-Type"] = "application/json";
    headers["X-CSRF-TOKEN"] = csrf;
  }
  const response = await fetch(path, { ...options, headers, credentials: "same-origin" });
  if (!response.ok) {
    if (response.status === 401) location.href = "/login.html";
    let detail = `Request failed (${response.status}).`;
    try { const data = await response.json(); detail = data.detail || data.message || detail; } catch {}
    throw new Error(detail);
  }
  return response.status === 204 ? null : response.json();
}

async function loadStaff() {
  const staff = await api("/api/admin/staff");
  document.querySelector("#staff-list").innerHTML = staff.map(person => {
    const passwordState = person.mustChangePassword
      ? '<small class="staff-status required">Temporary password — change required</small>'
      : '<small class="staff-status">Password set</small>';
    return `<form class="staff-item" data-id="${person.id}">
      <div><strong>${safe(person.displayName)}</strong><small>${safe(person.username)} · ${person.enabled ? "Enabled" : "Disabled"}</small>${passwordState}</div>
      <select name="role" aria-label="Role for ${safe(person.displayName)}"><option value="VIEWER" ${person.role === "VIEWER" ? "selected" : ""}>Viewer</option><option value="REGISTRAR" ${person.role === "REGISTRAR" ? "selected" : ""}>Registrar</option><option value="TEACHER" ${person.role === "TEACHER" ? "selected" : ""}>Teacher</option><option value="CLASS_MANAGER" ${person.role === "CLASS_MANAGER" ? "selected" : ""}>Class manager</option><option value="ACCOUNTANT" ${person.role === "ACCOUNTANT" ? "selected" : ""}>Accountant</option><option value="ADMIN" ${person.role === "ADMIN" ? "selected" : ""}>Administrator</option></select>
      <label><input type="checkbox" name="enabled" ${person.enabled ? "checked" : ""}> Enabled</label>
      <div class="staff-profile-edit"><label>Display name<input name="displayName" maxlength="120" required value="${safe(person.displayName)}"></label><label>Employee code<input name="employeeCode" maxlength="40" value="${safe(person.employeeCode)}"></label><label>Phone<input name="telephone" maxlength="30" value="${safe(person.telephone)}"></label><label>Job title<input name="jobTitle" maxlength="100" value="${safe(person.jobTitle)}"></label></div>
      <div class="staff-actions"><button class="button secondary" type="submit">Save</button><button class="button secondary" type="button" data-reset="${person.id}" data-username="${safe(person.username)}">Reset password</button></div>
    </form>`;
  }).join("") || "No staff accounts found.";
}

async function loadAudit() {
  const events = await api("/api/audit?limit=100");
  document.querySelector("#audit-list").innerHTML = events.map(item => `<div class="audit-row"><span><strong>${safe(item.action)}</strong> ${safe(item.resourceType)}${item.resourceId ? ` · ${safe(item.resourceId)}` : ""}</span><span>${safe(item.actor)}</span><small>${safe(new Date(item.occurredAt).toLocaleString())}</small></div>`).join("") || "No activity recorded yet.";
}

document.querySelector("#staff-list").addEventListener("submit", async event => {
  const form = event.target.closest("form[data-id]");
  if (!form) return;
  event.preventDefault();
  try {
    const updated = await api(`/api/admin/staff/${form.dataset.id}`, { method: "PATCH", body: JSON.stringify({ displayName: form.elements.displayName.value, employeeCode: form.elements.employeeCode.value, telephone: form.elements.telephone.value, jobTitle: form.elements.jobTitle.value, role: form.elements.role.value, enabled: form.elements.enabled.checked }) });
    message(updated.sessionsSignedOut ? "Staff account updated. Their active sessions have been signed out." : "Staff account updated.");
    await loadStaff();
    await loadAudit();
  } catch (error) { message(error.message); }
});

document.querySelector("#staff-list").addEventListener("click", event => {
  const button = event.target.closest("button[data-reset]");
  if (!button) return;
  resetStaffId = button.dataset.reset;
  document.querySelector("#reset-description").textContent = `Set a temporary password for ${button.dataset.username}. They must change it at their next sign-in, and active sessions will be ended.`;
  resetDialog.showModal();
  resetDialog.querySelector("input[name=password]").focus();
});

document.querySelector("#cancel-reset").addEventListener("click", () => resetDialog.close());
resetDialog.addEventListener("click", event => { if (event.target === resetDialog) resetDialog.close(); });
document.querySelector("#reset-form").addEventListener("submit", async event => {
  event.preventDefault();
  const form = event.currentTarget;
  const password = form.elements.password.value;
  try {
    const result = await api(`/api/admin/staff/${resetStaffId}/reset-password`, { method: "POST", body: JSON.stringify({ password }) });
    resetDialog.close();
    form.reset();
    message(result.message);
    await loadStaff();
    await loadAudit();
  } catch (error) { message(error.message); }
});

document.querySelector("#new-staff").addEventListener("submit", async event => {
  event.preventDefault();
  const form = event.currentTarget;
  const data = Object.fromEntries(new FormData(form));
  try {
    await api("/api/admin/staff", { method: "POST", body: JSON.stringify(data) });
    form.reset();
    message("Staff account created. They must change the temporary password at first sign-in.");
    await loadStaff();
    await loadAudit();
  } catch (error) { message(error.message); }
});

(async () => {
  try {
    const token = await fetch("/api/csrf").then(response => response.json());
    csrf = token.token;
    document.querySelector("#logout-csrf").value = csrf;
    await loadStaff();
    await loadAudit();
  } catch (error) {
    message(error.message);
    document.querySelector("#staff-list").textContent = "Administrator access is required to manage staff accounts.";
    document.querySelector("#audit-list").textContent = "Administrator access is required to view activity.";
  }
})();
