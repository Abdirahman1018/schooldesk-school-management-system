const starterStudents = [
  { id: "DEMO-1001", name: "Avery Collins", grade: "Grade 10", className: "10-A", status: "Enrolled" },
  { id: "DEMO-1002", name: "Jordan Reyes", grade: "Grade 8", className: "8-B", status: "Enrolled" },
  { id: "DEMO-1003", name: "Morgan Patel", grade: "Grade 5", className: "5-A", status: "Enrolled" },
  { id: "DEMO-1004", name: "Riley Nguyen", grade: "Grade 12", className: "12-C", status: "Needs review" },
  { id: "DEMO-1005", name: "Casey Kim", grade: "Grade 7", className: "7-A", status: "Enrolled" },
  { id: "DEMO-1006", name: "Taylor Parker", grade: "Grade 4", className: "4-B", status: "Enrolled" }
];

const storageKey = "schooldesk-demo-students-v1";
let students = readStudents();
let toastTimer;
const rows = document.querySelector("#student-rows");
const search = document.querySelector("#search");
const gradeFilter = document.querySelector("#grade-filter");
const statusFilter = document.querySelector("#status-filter");
const dialog = document.querySelector("#student-dialog");
const form = document.querySelector("#student-form");
const now = new Date();
const currentGreeting = now.getHours() < 12 ? "Good morning, Admin" : now.getHours() < 18 ? "Good afternoon, Admin" : "Good evening, Admin";
document.querySelector("#current-date").textContent = new Intl.DateTimeFormat("en-US", {
  weekday: "long", month: "long", day: "numeric", year: "numeric"
}).format(now).toUpperCase();
document.querySelector("#page-title").textContent = currentGreeting;

function readStudents() {
  try {
    const saved = localStorage.getItem(storageKey);
    return saved ? JSON.parse(saved) : starterStudents.slice();
  } catch {
    return starterStudents.slice();
  }
}

function safeText(value) {
  return String(value ?? "").replace(/[&<>"']/g, character => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
  })[character]);
}

function renderStudents() {
  const query = search.value.trim().toLowerCase();
  const selectedGrade = gradeFilter.value;
  const selectedStatus = statusFilter.value;
  const filtered = students.filter(student => {
    const matchesQuery = !query || student.id.toLowerCase().includes(query) || student.name.toLowerCase().includes(query);
    return matchesQuery && (!selectedGrade || student.grade === selectedGrade) && (!selectedStatus || student.status === selectedStatus);
  });

  rows.innerHTML = filtered.map(student => `
    <tr>
      <td class="id-text">${safeText(student.id)}</td>
      <td><strong>${safeText(student.name)}</strong></td>
      <td>${safeText(student.grade)}</td>
      <td>${safeText(student.className || "—")}</td>
      <td><span class="status ${student.status === "Enrolled" ? "enrolled" : "review"}">${safeText(student.status)}</span></td>
      <td class="action-column"><button class="row-action" data-delete="${safeText(student.id)}" aria-label="Remove demo student ${safeText(student.name)}">Remove</button></td>
    </tr>`).join("");

  document.querySelector("#empty-state").hidden = filtered.length !== 0;
  document.querySelector("#results-label").textContent = `${filtered.length} ${filtered.length === 1 ? "record" : "records"}`;
  document.querySelector("#student-count").textContent = students.length.toLocaleString();
  const grades = Array.from(new Set(students.map(student => student.grade))).sort((a, b) => Number(a.slice(6)) - Number(b.slice(6)));
  const oldGrade = gradeFilter.value;
  gradeFilter.innerHTML = '<option value="">All grades</option>' + grades.map(grade => `<option>${safeText(grade)}</option>`).join("");
  gradeFilter.value = grades.includes(oldGrade) ? oldGrade : "";
}

function persist() {
  localStorage.setItem(storageKey, JSON.stringify(students));
  renderStudents();
}

function showToast(message) {
  const toast = document.querySelector("#toast");
  toast.textContent = message;
  toast.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toast.classList.remove("show"), 2600);
}

document.querySelector("#add-student").addEventListener("click", () => {
  form.reset();
  dialog.showModal();
  form.elements.id.focus();
});
document.querySelector("#close-dialog").addEventListener("click", () => dialog.close());
document.querySelector("#cancel-dialog").addEventListener("click", () => dialog.close());
form.addEventListener("submit", event => {
  event.preventDefault();
  const entry = Object.fromEntries(new FormData(form).entries());
  entry.id = entry.id.trim();
  entry.name = entry.name.trim();
  if (students.some(student => student.id.toLowerCase() === entry.id.toLowerCase())) {
    showToast("That demo ID is already in use.");
    form.elements.id.focus();
    return;
  }
  students.unshift(entry);
  persist();
  dialog.close();
  search.value = "";
  gradeFilter.value = "";
  statusFilter.value = "";
  renderStudents();
  showToast("Demo student added to this browser.");
});

rows.addEventListener("click", event => {
  const button = event.target.closest("[data-delete]");
  if (!button) return;
  students = students.filter(student => student.id !== button.dataset.delete);
  persist();
  showToast("Demo record removed from this browser.");
});
search.addEventListener("input", renderStudents);
gradeFilter.addEventListener("change", renderStudents);
statusFilter.addEventListener("change", renderStudents);
document.querySelector("#dismiss-notice").addEventListener("click", () => document.querySelector(".notice").classList.add("dismissed"));

document.querySelectorAll(".nav-item").forEach(button => button.addEventListener("click", () => {
  document.querySelectorAll(".nav-item").forEach(item => item.classList.remove("active"));
  button.classList.add("active");
  const section = button.dataset.section;
  document.querySelector("#crumb-title").textContent = section;
  document.querySelector("#page-title").textContent = section === "Overview" ? currentGreeting : section;
  if (section !== "Overview" && section !== "Students") showToast(`${section} is available in the connected SchoolDesk app.`);
}));

document.querySelector("#export-csv").addEventListener("click", () => {
  const header = ["Student ID", "Student name", "Grade", "Class", "Status"];
  const values = students.map(student => [student.id, student.name, student.grade, student.className, student.status]);
  const csv = [header, ...values].map(row => row.map(value => `"${String(value ?? "").replace(/"/g, '""')}"`).join(",")).join("\r\n");
  const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" }));
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = "schooldesk-demo-students.csv";
  anchor.click();
  URL.revokeObjectURL(url);
  showToast("Demo CSV downloaded.");
});

document.addEventListener("keydown", event => {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
    event.preventDefault();
    search.focus();
  }
});

renderStudents();
