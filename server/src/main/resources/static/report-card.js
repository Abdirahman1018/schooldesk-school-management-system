const params = new URLSearchParams(location.search);
const message = document.querySelector("#report-message");
const escapeHtml = value => String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
document.querySelector("#print-card").addEventListener("click", () => window.print());

(async () => {
  const studentId = params.get("studentId"), termId = params.get("termId");
  if (!studentId || !termId) { message.textContent = "Choose a prepared report card from the class report page."; return; }
  try {
    const response = await fetch(`/api/academics/report-card?studentId=${encodeURIComponent(studentId)}&termId=${encodeURIComponent(termId)}`, { credentials: "same-origin" });
    if (response.status === 401) { location.href = "/login.html"; return; }
    const data = await response.json();
    if (!response.ok) throw new Error(data.detail || `Could not load the report card (${response.status}).`);
    document.title = `${data.studentName} report card — ${data.termName}`;
    document.querySelector("#school-name").textContent = data.schoolName;
    document.querySelector("#term-period").textContent = `${data.termName} · ${data.startDate} to ${data.endDate}`;
    document.querySelector("#student-name").textContent = data.studentName;
    document.querySelector("#student-id").textContent = data.studentId;
    document.querySelector("#student-grade").textContent = data.grade;
    document.querySelector("#student-class").textContent = data.className || "—";
    document.querySelector("#subject-marks").innerHTML = data.subjects.map(item => `<tr><td>${escapeHtml(item.subjectName)}</td><td>${Number(item.score).toFixed(2)}</td><td>${Number(item.maximumScore).toFixed(2)}</td><td>${Number(item.percent).toFixed(2)}%</td></tr>`).join("") || '<tr><td colspan="4">No submitted subjects.</td></tr>';
    document.querySelector("#total-score").textContent = Number(data.totalScore || 0).toFixed(2);
    document.querySelector("#total-maximum").textContent = Number(data.totalMaximum || 0).toFixed(2);
    document.querySelector("#average-percent").textContent = `${Number(data.averagePercent || 0).toFixed(2)}%`;
    document.querySelector("#report-sheet").hidden = false;
    document.querySelector("#print-card").disabled = false;
    message.hidden = true;
  } catch (error) { message.textContent = error.message; }
})();
