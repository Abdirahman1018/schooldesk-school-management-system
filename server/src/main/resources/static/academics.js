let csrfToken = "";
let me = null;
let schoolClasses = [];
let activeTerms = [];
let staffOptions = [];
let assignments = [];
let roster = [];
let currentReport = null;

const $ = selector => document.querySelector(selector);
const escapeHtml = value => String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
function message(selector, text, kind = "") { const box = $(selector); box.textContent = text; box.className = `academic-message ${kind}`.trim(); }

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  const method = (options.method || "GET").toUpperCase();
  if (options.body) headers["Content-Type"] = "application/json";
  if (method !== "GET") headers["X-CSRF-TOKEN"] = csrfToken;
  const response = await fetch(path, { ...options, headers, credentials: "same-origin" });
  if (response.status === 401) { location.href = "/login.html"; throw new Error("Please sign in again."); }
  if (!response.ok) {
    let detail = `Request failed (${response.status}).`;
    try { const body = await response.json(); detail = body.detail || body.message || detail; } catch {}
    throw new Error(detail);
  }
  return response.status === 204 ? null : response.json();
}

function optionList(items, valueKey, textFn, placeholder) {
  return `<option value="">${escapeHtml(placeholder)}</option>` + items.map(item => `<option value="${escapeHtml(item[valueKey])}">${escapeHtml(textFn(item))}</option>`).join("");
}

async function loadSetup() {
  const [classes, terms] = await Promise.all([api("/api/academics/classes"), api("/api/academics/terms")]);
  schoolClasses = classes;
  activeTerms = terms.filter(term => term.active);
  const classOptions = optionList(classes, "classId", item => `${item.grade} — ${item.className}`, "Choose class");
  ["#assignment-form select[name=classId]", "#manager-form select[name=classId]", "#mark-select-form select[name=classId]", "#class-report-form select[name=classId]"]
    .forEach(selector => { const element = $(selector); if (element) element.innerHTML = classOptions; });
  const termOptions = optionList(activeTerms, "id", item => item.termName, "Choose term");
  ["#mark-select-form select[name=termId]", "#class-report-form select[name=termId]"]
    .forEach(selector => { const element = $(selector); if (element) element.innerHTML = termOptions; });
  if (me.roles.some(role => ["ADMIN", "REGISTRAR"].includes(role))) {
    staffOptions = await api("/api/academics/staff-options");
    $("#assignment-form select[name=teacherUsername]").innerHTML = optionList(staffOptions, "username", item => `${item.displayName} (${item.username})`, "Choose teacher");
    $("#manager-form select[name=username]").innerHTML = '<option value="">No class manager</option>' + staffOptions.filter(item => item.role === "CLASS_MANAGER").map(item => `<option value="${escapeHtml(item.username)}">${escapeHtml(item.displayName)} (${escapeHtml(item.username)})</option>`).join("");
  }
  if (classes.length) {
    const classSelect = $("#assignment-form select[name=classId]");
    if (classSelect) await updateSubjectOptions(classSelect.value);
    await loadAssignments();
  }
}

async function updateSubjectOptions(classId) {
  const subjectSelect = $("#assignment-form select[name=subjectId]");
  const markSubjectSelect = $("#mark-select-form select[name=subjectId]");
  if (!classId) {
    if (subjectSelect) subjectSelect.innerHTML = '<option value="">Choose class first</option>';
    if (markSubjectSelect) markSubjectSelect.innerHTML = '<option value="">Choose class first</option>';
    return;
  }
  const selectedClass = schoolClasses.find(item => Number(item.classId) === Number(classId));
  const subjects = await api(`/api/academics/subjects?grade=${encodeURIComponent(selectedClass?.grade || "")}`);
  const options = optionList(subjects, "id", item => item.subjectName, "Choose subject");
  if (subjectSelect) subjectSelect.innerHTML = options;
  if (markSubjectSelect) {
    const classAssignments = await api(`/api/academics/assignments?classId=${encodeURIComponent(classId)}`);
    const allowed = me.roles.includes("TEACHER")
      ? classAssignments.filter(item => item.teacherUsername === me.username)
      : classAssignments;
    markSubjectSelect.innerHTML = optionList(allowed, "subjectId", item => item.subjectName, "Choose assigned subject");
  }
}

async function loadAssignments() {
  assignments = await api("/api/academics/assignments");
  $("#assignment-rows").innerHTML = assignments.map(item => `<tr><td>${escapeHtml(item.grade)}</td><td>${escapeHtml(item.className)}</td><td>${escapeHtml(item.subjectName)}</td><td>${escapeHtml(item.teacherName)}</td><td>${escapeHtml(item.teacherUsername)}</td></tr>`).join("") || '<tr><td colspan="5">No subject assignments yet.</td></tr>';
}

async function loadRoster() {
  const form = $("#mark-select-form");
  const classId = form.elements.classId.value, subjectId = form.elements.subjectId.value, termId = form.elements.termId.value;
  if (!classId || !subjectId || !termId) { message("#marks-message", "Choose a class, assigned subject, and active term.", "error"); return; }
  message("#marks-message", "Loading students…");
  try {
    roster = await api(`/api/academics/roster?classId=${encodeURIComponent(classId)}&subjectId=${encodeURIComponent(subjectId)}&termId=${encodeURIComponent(termId)}`);
    if (roster.length > 5000) throw new Error("This class has more than 5,000 students; ask the administrator to split the class.");
    renderRoster();
    message("#marks-message", `${roster.length} enrolled students loaded. Save drafts, then submit all marks for this subject.`, "success");
    $("#save-drafts").disabled = !roster.length;
    $("#submit-marks").disabled = !roster.length || roster.some(item => item.submitted);
  } catch (error) { roster = []; $("#marks-rows").replaceChildren(); message("#marks-message", error.message, "error"); }
}

function renderRoster() {
  const max = Number($("#mark-select-form").elements.maximumScore.value || 100);
  $("#marks-rows").innerHTML = roster.map(item => `<tr><td>${escapeHtml(item.studentId)}</td><td>${escapeHtml(item.studentName)}</td><td><input type="number" min="0" max="${max}" step="0.01" value="${item.score ?? ""}" data-student="${escapeHtml(item.studentId)}" ${item.submitted ? "disabled" : ""} aria-label="Mark for ${escapeHtml(item.studentName)}"></td><td>${max}</td><td><span class="academic-status ${item.submitted ? "ready" : ""}">${item.submitted ? "Submitted" : "Draft"}</span></td></tr>`).join("") || '<tr><td colspan="5">No enrolled students in this class.</td></tr>';
}

function markPayload() {
  const form = $("#mark-select-form");
  const maximumScore = Number(form.elements.maximumScore.value);
  const marks = [...$("#marks-rows").querySelectorAll("input[data-student]")]
    .filter(input => input.value !== "")
    .map(input => ({ studentId: input.dataset.student, score: Number(input.value) }));
  if (!marks.length) throw new Error("Enter at least one mark before saving.");
  if (marks.some(mark => mark.score > maximumScore)) throw new Error("A mark cannot be greater than the maximum score.");
  return { classId: Number(form.elements.classId.value), subjectId: Number(form.elements.subjectId.value), termId: Number(form.elements.termId.value), maximumScore, marks };
}

async function saveDrafts() {
  try {
    const payload = markPayload();
    const result = await api("/api/academics/marks", { method: "POST", body: JSON.stringify(payload) });
    message("#marks-message", `Saved ${result.saved} marks as drafts.`, "success");
    await loadRoster();
    return true;
  } catch (error) { message("#marks-message", error.message, "error"); return false; }
}

async function submitMarks() {
  if (!await saveDrafts()) return;
  if (!roster.length || roster.every(item => item.submitted)) return;
  const form = $("#mark-select-form");
  const query = new URLSearchParams({ classId: form.elements.classId.value, subjectId: form.elements.subjectId.value, termId: form.elements.termId.value });
  try {
    const result = await api(`/api/academics/marks/submit?${query}`, { method: "POST" });
    message("#marks-message", result.message, "success");
    await loadRoster();
  } catch (error) { message("#marks-message", error.message, "error"); }
}

async function loadClassReport() {
  const form = $("#class-report-form");
  const classId = form.elements.classId.value, termId = form.elements.termId.value;
  if (!classId || !termId) { message("#class-report-message", "Choose a class and active term.", "error"); return; }
  try {
    currentReport = await api(`/api/academics/class-report?classId=${encodeURIComponent(classId)}&termId=${encodeURIComponent(termId)}`);
    $("#class-report-rows").innerHTML = currentReport.students.map(student => `<tr><td><strong>${escapeHtml(student.studentName)}</strong><br>${escapeHtml(student.studentId)}</td><td>${student.submittedCount}/${student.subjectCount}</td><td>${student.averagePercent == null ? "—" : `${Number(student.averagePercent).toFixed(2)}%`}</td><td>${student.published ? `<a href="/report-card.html?studentId=${encodeURIComponent(student.studentId)}&termId=${encodeURIComponent(termId)}">Open / print</a>` : '<span class="academic-status">Not prepared</span>'}</td></tr>`).join("") || '<tr><td colspan="4">No enrolled students found.</td></tr>';
    const ready = currentReport.ready && currentReport.studentCount > 0;
    $("#publish-cards").disabled = !ready;
    message("#class-report-message", ready ? `${currentReport.submittedCount} of ${currentReport.subjectCount * currentReport.studentCount} subject marks are submitted. You can prepare the report cards.` : `Not ready yet: ${currentReport.submittedCount} of ${currentReport.subjectCount * currentReport.studentCount} required subject marks are submitted.`, ready ? "success" : "");
  } catch (error) { currentReport = null; $("#publish-cards").disabled = true; message("#class-report-message", error.message, "error"); }
}

$("#term-form").addEventListener("submit", async event => {
  event.preventDefault(); const form = event.currentTarget;
  const data = Object.fromEntries(new FormData(form)); data.active = form.elements.active.checked;
  try { await api("/api/academics/terms", { method: "POST", body: JSON.stringify(data) }); form.reset(); form.elements.active.checked = true; message("#setup-message", "Academic term saved.", "success"); await loadSetup(); }
  catch (error) { message("#setup-message", error.message, "error"); }
});

$("#subject-form").addEventListener("submit", async event => {
  event.preventDefault(); const form = event.currentTarget;
  try { await api("/api/academics/subjects", { method: "POST", body: JSON.stringify(Object.fromEntries(new FormData(form))) }); form.reset(); message("#setup-message", "Subject saved for that grade.", "success"); await loadSetup(); }
  catch (error) { message("#setup-message", error.message, "error"); }
});

$("#assignment-form select[name=classId]").addEventListener("change", event => updateSubjectOptions(event.target.value).catch(error => message("#setup-message", error.message, "error")));
$("#assignment-form").addEventListener("submit", async event => {
  event.preventDefault(); const form = event.currentTarget; const data = Object.fromEntries(new FormData(form)); data.classId = Number(data.classId); data.subjectId = Number(data.subjectId);
  try { await api("/api/academics/assignments", { method: "POST", body: JSON.stringify(data) }); message("#setup-message", "Subject teacher assigned.", "success"); await loadAssignments(); }
  catch (error) { message("#setup-message", error.message, "error"); }
});

$("#manager-form").addEventListener("submit", async event => {
  event.preventDefault(); const data = Object.fromEntries(new FormData(event.currentTarget)); data.classId = Number(data.classId);
  try { await api("/api/academics/class-manager", { method: "POST", body: JSON.stringify(data) }); message("#setup-message", "Class manager assignment saved.", "success"); await loadSetup(); }
  catch (error) { message("#setup-message", error.message, "error"); }
});

$("#mark-select-form select[name=classId]").addEventListener("change", event => updateSubjectOptions(event.target.value).catch(error => message("#marks-message", error.message, "error")));
$("#load-roster").addEventListener("click", loadRoster);
$("#save-drafts").addEventListener("click", saveDrafts);
$("#submit-marks").addEventListener("click", submitMarks);
$("#load-class-report").addEventListener("click", loadClassReport);
$("#publish-cards").addEventListener("click", async () => {
  if (!currentReport || !currentReport.ready) return;
  const form = $("#class-report-form");
  try { const result = await api("/api/academics/class-report/publish", { method: "POST", body: JSON.stringify({ classId: Number(form.elements.classId.value), termId: Number(form.elements.termId.value) }) }); message("#class-report-message", `Prepared ${result.published} report cards for ${result.grade} — ${result.className}.`, "success"); await loadClassReport(); }
  catch (error) { message("#class-report-message", error.message, "error"); }
});

(async () => {
  try {
    const csrf = await fetch("/api/csrf").then(response => response.json()); csrfToken = csrf.token; $("#logout-csrf").value = csrfToken;
    me = await api("/api/me"); $("#school-title").textContent = `${me.schoolName} — marks and report cards`;
    const isSetup = me.roles.some(role => ["ADMIN", "REGISTRAR"].includes(role));
    const isTeacher = me.roles.some(role => ["ADMIN", "REGISTRAR", "TEACHER"].includes(role));
    const isManager = me.roles.some(role => ["ADMIN", "REGISTRAR", "CLASS_MANAGER"].includes(role));
    const canOpenRegistry = me.roles.some(role => ["ADMIN", "REGISTRAR", "VIEWER"].includes(role));
    if (!canOpenRegistry) { $("#registry-link").classList.add("academic-hidden"); $("#classes-link").classList.add("academic-hidden"); }
    if (!isSetup) $("#setup-card").classList.add("academic-hidden");
    if (!isTeacher) $("#marks-card").classList.add("academic-hidden");
    if (!isManager) $("#class-report-card").classList.add("academic-hidden");
    await loadSetup();
    if (!activeTerms.length) message("#page-message", "Ask the administrator to add an active academic term before teachers enter marks.");
  } catch (error) { message("#page-message", error.message, "error"); }
})();
