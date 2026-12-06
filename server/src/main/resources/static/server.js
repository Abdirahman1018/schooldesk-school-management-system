let students = [];
let csrfToken = "";
let isAdmin = false;
let totalStudents = 0;
let pageOffset = 0;
let schoolClasses = [];
const pageSize = 100;
const rows = document.querySelector("#student-rows");
const search = document.querySelector("#search");
const gradeFilter = document.querySelector("#grade-filter");
const statusFilter = document.querySelector("#status-filter");
const form = document.querySelector("#student-form");
const deleteStudentButton = document.querySelector("#delete-student");
const statusReasonField = document.querySelector("#status-change-reason-field");
const statusHistory = document.querySelector("#status-history");
const statusHistoryList = document.querySelector("#status-history-list");

function safeText(value) { return String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;", "'":"&#39;"}[c])); }
function showToast(message) {
  const toast = document.querySelector("#toast"); toast.textContent = message; toast.classList.add("show");
  clearTimeout(window.toastTimer); window.toastTimer = setTimeout(() => toast.classList.remove("show"), 2800);
}
async function request(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.body) { headers["Content-Type"] = "application/json"; headers["X-CSRF-TOKEN"] = csrfToken; }
  const response = await fetch(path, { ...options, headers, credentials: "same-origin" });
  if (response.status === 401) { location.href = "/login.html"; throw new Error("Please sign in again."); }
  if (!response.ok) { let message = `Request failed (${response.status}).`; try { const data = await response.json(); message = data.detail || data.message || message; } catch {} throw new Error(message); }
  return response.status === 204 ? null : response.json();
}
function renderStudents() {
  const query = search.value.trim().toLowerCase();
  const filtered = students.filter(s => (!query || s.studentId.toLowerCase().includes(query) || s.studentName.toLowerCase().includes(query)) && (!gradeFilter.value || s.grade === gradeFilter.value) && (!statusFilter.value || s.status === statusFilter.value));
  rows.innerHTML = filtered.map(s => `<tr><td class="id-text">${safeText(s.studentId)}</td><td><strong>${safeText(s.studentName)}</strong></td><td>${safeText(s.gender || "—")}</td><td>${safeText(s.address || "—")}</td><td>${safeText(s.telephone || "—")}</td><td>${safeText(s.email || "—")}</td><td>${safeText(s.grade)}</td><td>${safeText(s.className || "—")}</td><td><span class="status ${s.status === "Enrolled" ? "enrolled" : s.status === "Withdrawn" ? "withdrawn" : "review"}">${safeText(s.status)}</span></td><td class="action-column">${isAdmin ? `<button class="row-action" data-edit="${safeText(s.studentId)}">Edit</button> ${s.status !== "Withdrawn" ? `<button class="row-action" data-archive="${safeText(s.studentId)}">Withdraw</button>` : "Withdrawn"}` : "Read only"}</td></tr>`).join("");
  document.querySelector("#empty-state").hidden = filtered.length > 0;
  const first = totalStudents === 0 ? 0 : pageOffset + 1;
  const last = Math.min(pageOffset + filtered.length, totalStudents);
  document.querySelector("#results-label").textContent = `${first}–${last} of ${totalStudents} records`;
  document.querySelector("#student-count").textContent = totalStudents.toLocaleString();
  document.querySelector("#previous-page").disabled = pageOffset === 0;
  document.querySelector("#next-page").disabled = pageOffset + pageSize >= totalStudents;
  const grades = [...new Set(students.map(s => s.grade))].sort(); const previous = gradeFilter.value;
  gradeFilter.innerHTML = '<option value="">All grades</option>' + grades.map(g => `<option>${safeText(g)}</option>`).join("");
  gradeFilter.value = grades.includes(previous) ? previous : "";
}
async function loadStudents() {
  const params = new URLSearchParams({ q: search.value, grade: gradeFilter.value, status: statusFilter.value, offset: pageOffset, limit: pageSize });
  try { const page = await request(`/api/students?${params}`); students = page.items; totalStudents = page.total; pageOffset = page.offset; renderStudents(); }
  catch (error) { showToast(error.message); }
}
async function loadTodayAttendance() {
  const now=new Date();const date=`${now.getFullYear()}-${String(now.getMonth()+1).padStart(2,"0")}-${String(now.getDate()).padStart(2,"0")}`;
  try{
    const summary=await request(`/api/england-attendance/summary?date=${date}`);
    const totalFor=codes=>summary.filter(item=>codes.includes(item.code)).reduce((total,item)=>total+Number(item.total||0),0);
    const present=totalFor(["/","\\"]);
    const marked=summary.reduce((total,item)=>total+Number(item.total||0),0);
    document.querySelector("#present-count").textContent=present.toLocaleString();
    document.querySelector("#attendance-count-note").textContent=`${marked.toLocaleString()} AM/PM session marks recorded`;
  }
  catch{document.querySelector("#present-count").textContent="—";}
}
async function loadStaffCount(isAdministrator) {
  const card=document.querySelector("#staff-stat");
  if (!isAdministrator) { card.hidden=true; return; }
  try {
    const staff=await request("/api/admin/staff");
    const active=staff.filter(account=>account.enabled).length;
    document.querySelector("#staff-count").textContent=active.toLocaleString();
    document.querySelector("#staff-count-note").textContent=`${staff.length.toLocaleString()} total accounts`;
  } catch { document.querySelector("#staff-count").textContent="—"; }
}
async function loadClassCount() {
  try {
    schoolClasses = await request("/api/classes");
    document.querySelector("#class-count").textContent = schoolClasses.filter(item => item.active).length.toLocaleString();
    populateStudentGrades(form.elements.grade.value);
    populateStudentClasses(form.dataset.editId ? form.elements.className.value : "");
  } catch { document.querySelector("#class-count").textContent = "—"; }
}
function populateStudentGrades(selected = "") {
  const select = form.elements.grade;
  const grades = new Set(Array.from({length:12}, (_,index) => `Grade ${index+1}`));
  schoolClasses.forEach(item => grades.add(item.grade));
  const ordered = [...grades].sort((left,right) => left.localeCompare(right, undefined, {numeric:true}));
  select.innerHTML = '<option value="">Choose grade</option>' + ordered.map(grade => `<option value="${safeText(grade)}">${safeText(grade)}</option>`).join("");
  select.value = selected;
}
function populateStudentClasses(selected = "") {
  const select = form.elements.className;
  const grade = form.elements.grade.value;
  const options = schoolClasses.filter(item => item.active && item.grade === grade)
    .map(item => `<option value="${safeText(item.className)}">${safeText(item.className)}</option>`).join("");
  const retain = selected && !schoolClasses.some(item => item.active && item.grade === grade && item.className === selected)
    ? `<option value="${safeText(selected)}">${safeText(selected)} (closed)</option>` : "";
  select.innerHTML = '<option value="">Unassigned</option>' + options + retain;
  select.value = selected;
}
function clearStudentForm() {
  form.reset();
  form.dataset.editId = "";
  form.dataset.initialStatus = "";
  form.elements.id.readOnly = false;
  deleteStudentButton.disabled = true;
  statusReasonField.hidden = true;
  form.elements.statusChangeReason.required = false;
  form.elements.statusChangeReason.value = "";
  statusHistory.hidden = true;
  statusHistory.open = false;
  statusHistoryList.replaceChildren();
  form.elements.status.querySelector('option[value="Withdrawn"]').disabled = true;
  document.querySelector("#student-form-title").textContent = "Student details";
  populateStudentGrades();
  populateStudentClasses();
}
function syncStatusReason() {
  const required = Boolean(form.dataset.editId) && form.elements.status.value !== form.dataset.initialStatus;
  statusReasonField.hidden = !required;
  form.elements.statusChangeReason.required = required;
  deleteStudentButton.disabled = !form.dataset.editId || form.dataset.initialStatus === "Withdrawn" || form.elements.status.value === "Withdrawn";
  if (!required) form.elements.statusChangeReason.value = "";
}
async function loadStatusHistory(id) {
  statusHistory.hidden = false;
  statusHistoryList.innerHTML = '<li>Loading history…</li>';
  try {
    const entries = await request(`/api/students/${encodeURIComponent(id)}/status-history`);
    statusHistoryList.innerHTML = entries.length ? entries.map(entry => {
      const from = entry.previousStatus ? `${safeText(entry.previousStatus)} → ` : "";
      const when = entry.changedAt ? new Date(entry.changedAt).toLocaleString() : "Time unavailable";
      return `<li><strong>${from}${safeText(entry.newStatus)}</strong><span>${safeText(entry.reason)}</span><small>${safeText(entry.changedBy)} · ${safeText(when)}</small></li>`;
    }).join("") : "<li>No status changes recorded.</li>";
  } catch (error) { statusHistoryList.innerHTML = `<li>${safeText(error.message)}</li>`; }
}
document.querySelector("#add-student").addEventListener("click", () => { clearStudentForm(); form.elements.id.focus(); });
document.querySelector("#clear-student").addEventListener("click", clearStudentForm);
deleteStudentButton.addEventListener("click", async () => {
  const id = form.dataset.editId;
  if (!id) { showToast("Select a student with Edit before deleting."); return; }
  if (!confirm(`Mark student ${id} as withdrawn? Their school and attendance history will be kept.`)) return;
  const reason = prompt("Enter the reason for withdrawing this student. This will be recorded in the status history:");
  if (reason === null || !reason.trim()) { showToast("A reason is required; no change was made."); return; }
  if (reason.trim().length > 500) { showToast("Please keep the reason to 500 characters or fewer."); return; }
  try {
    await request(`/api/students/${encodeURIComponent(id)}/archive`, { method: "POST", body: JSON.stringify({ reason: reason.trim() }) });
    clearStudentForm(); await loadStudents(); showToast("Student marked withdrawn; reason and history saved.");
  } catch (error) { showToast(error.message); }
});
form.elements.grade.addEventListener("change", () => populateStudentClasses());
form.elements.status.addEventListener("change", syncStatusReason);
form.addEventListener("submit", async event => {
  event.preventDefault();
  const values = Object.fromEntries(new FormData(form).entries());
  try {
    const student = { studentId: values.id, studentName: values.name, gender: values.gender, address: values.address, telephone: values.telephone, email: values.email, grade: values.grade, className: values.className, status: values.status, statusChangeReason: values.statusChangeReason };
    const editingId = form.dataset.editId;
    await request(editingId ? `/api/students/${encodeURIComponent(editingId)}` : "/api/students", { method: editingId ? "PUT" : "POST", body: JSON.stringify(student) });
    clearStudentForm(); search.value = ""; await loadStudents(); showToast("Student record saved.");
  } catch (error) { showToast(error.message); }
});
rows.addEventListener("click", async event => {
  const edit = event.target.closest("[data-edit]");
  if (edit) {
    const student = students.find(item => item.studentId === edit.dataset.edit); if (!student) return;
    form.reset(); form.dataset.editId = student.studentId; form.elements.id.value = student.studentId; form.elements.id.readOnly = true;
    form.dataset.initialStatus = student.status;
    form.elements.name.value = student.studentName; form.elements.gender.value = student.gender || ""; form.elements.address.value = student.address || ""; form.elements.telephone.value = student.telephone || ""; form.elements.email.value = student.email || ""; populateStudentGrades(student.grade); populateStudentClasses(student.className || ""); form.elements.status.querySelector('option[value="Withdrawn"]').disabled = false; form.elements.status.value = student.status; syncStatusReason();
    deleteStudentButton.disabled = student.status === "Withdrawn";
    document.querySelector("#student-form-title").textContent = `Edit student — ${student.studentId}`;
    await loadStatusHistory(student.studentId);
    form.scrollIntoView({ behavior: "smooth", block: "start" });
    return;
  }
  const button = event.target.closest("[data-archive]"); if (!button) return;
  if (!confirm(`Mark student ${button.dataset.archive} as withdrawn? The record will remain in school history.`)) return;
  const reason = prompt("Enter the reason for withdrawing this student. This will be recorded in the status history:");
  if (reason === null || !reason.trim()) { showToast("A reason is required; no change was made."); return; }
  if (reason.trim().length > 500) { showToast("Please keep the reason to 500 characters or fewer."); return; }
  try { await request(`/api/students/${encodeURIComponent(button.dataset.archive)}/archive`, { method: "POST", body: JSON.stringify({ reason: reason.trim() }) }); await loadStudents(); showToast("Student record marked withdrawn; the reason was recorded."); }
  catch (error) { showToast(error.message); }
});
let searchTimer; search.addEventListener("input", () => { clearTimeout(searchTimer); pageOffset = 0; searchTimer = setTimeout(loadStudents, 250); });
gradeFilter.addEventListener("change", () => { pageOffset = 0; loadStudents(); }); statusFilter.addEventListener("change", () => { pageOffset = 0; loadStudents(); });
document.querySelector("#previous-page").addEventListener("click", () => { pageOffset = Math.max(0, pageOffset - pageSize); loadStudents(); });
document.querySelector("#next-page").addEventListener("click", () => { if (pageOffset + pageSize < totalStudents) { pageOffset += pageSize; loadStudents(); } });
document.querySelector("#dismiss-notice").addEventListener("click", () => document.querySelector(".notice").classList.add("dismissed"));
document.querySelector("#export-csv").addEventListener("click", () => {
  const csv = [["Student ID","Student name","Gender","Address","Telephone","Email","Grade","Class","Status"], ...students.map(s=>[s.studentId,s.studentName,s.gender,s.address,s.telephone,s.email,s.grade,s.className,s.status])].map(row=>row.map(v=>{const value=String(v??"");const safe=/^[=+\-@\t\r]/.test(value)?`'${value}`:value;return `"${safe.replace(/"/g,'""')}"`;}).join(",")).join("\r\n");
  const url=URL.createObjectURL(new Blob([csv],{type:"text/csv;charset=utf-8"}));const a=document.createElement("a");a.href=url;a.download="schooldesk-students-page.csv";a.click();URL.revokeObjectURL(url);
});
document.querySelector("#page-title").textContent = "School overview";
(async () => {
  try {
    const token = await fetch("/api/csrf").then(response => response.json());
    csrfToken = token.token;
    document.querySelector("#logout-csrf").value = csrfToken;
    const me = await request("/api/me");
    isAdmin = me.roles.includes("ADMIN") || me.roles.includes("REGISTRAR");
    document.querySelector(".profile b").textContent = me.username;
    document.querySelector(".profile small").textContent = me.roles.join(", ");
    document.querySelector(".school-switcher b").textContent = me.schoolName;
    document.querySelector(".breadcrumb span").textContent = me.schoolName;
    form.querySelectorAll("input,select,textarea").forEach(control => control.disabled = !isAdmin);
    document.querySelector("#save-student").disabled = !isAdmin;
    document.querySelector("#delete-student").hidden = !isAdmin;
    document.querySelector("#clear-student").hidden = !isAdmin;
    document.querySelector("#add-student").hidden = !isAdmin;
    await loadStudents();
    await loadTodayAttendance();
    await loadClassCount();
    await loadStaffCount(me.roles.includes("ADMIN"));
  }
  catch (error) { showToast(error.message); }
})();
