(() => {
  const routes = {
    "Overview": "/", "Students": "/#students",
    "Academics": "/academics.html", "Finance": "/finance.html", "Staff": "/admin.html#staff",
    "Users & roles": "/admin.html#staff", "Activity log": "/admin.html#audit",
    "Admissions": "/admissions.html", "Classes": "/classes.html", "Attendance": "/attendance-england.html",
    "Reports": "/reports.html", "Settings": "/account.html"
  };

  function showSection(section) {
    const overview = document.querySelector('[data-dashboard-view="overview"]');
    const students = document.querySelector('[data-dashboard-view="students"]');
    if ((section === "Overview" || section === "Students") && overview && students) {
      const showStudents = section === "Students";
      document.querySelectorAll("[data-dashboard-view]").forEach(panel => {
        panel.hidden = panel.dataset.dashboardView !== section.toLowerCase();
      });
      const pageTitle = document.querySelector("#page-title");
      const pageDescription = document.querySelector("#page-description");
      const crumb = document.querySelector("#crumb-title");
      if (pageTitle) pageTitle.textContent = showStudents ? "Students" : "School overview";
      if (pageDescription) pageDescription.textContent = showStudents
        ? "Add, find, and update student records."
        : "A quick summary of your school workspace.";
      if (crumb) crumb.textContent = showStudents ? "Students" : "Overview";
      document.querySelectorAll('.nav-item[data-section="Overview"], .nav-item[data-section="Students"]').forEach(item => {
        const active = item.dataset.section === section;
        item.classList.toggle("active", active);
        if (active) item.setAttribute("aria-current", "page"); else item.removeAttribute("aria-current");
      });
      const openStudents = document.querySelector("#open-students");
      if (openStudents) openStudents.hidden = showStudents;
      history.replaceState(null, "", showStudents ? "/#students" : "/");
      window.scrollTo({ top: 0, behavior: "smooth" });
      return;
    }
    if (routes[section]) location.href = routes[section];
  }

  // Bind navigation immediately so it remains usable while account details load.
  for (const section of Object.keys(routes)) {
    document.querySelectorAll(`[data-section="${section}"]`).forEach(button => {
      button.addEventListener("click", event => {
        event.preventDefault();
        showSection(section);
      });
    });
  }
  const openStudents = document.querySelector("#open-students");
  if (openStudents) openStudents.addEventListener("click", () => showSection("Students"));

  if (document.querySelector('[data-dashboard-view="overview"]') && document.querySelector('[data-dashboard-view="students"]')) {
    showSection(location.hash === "#students" ? "Students" : "Overview");
  }

  fetch("/api/me", { credentials: "same-origin" }).then(response => {
    if (!response.ok) throw new Error("Sign in required");
    return response.json();
  }).then(me => {
    const roles = me.roles || [];
    const hasAny = list => list.some(role => roles.includes(role));
    const allowed = {
      "Academics": ["ADMIN", "REGISTRAR", "TEACHER", "CLASS_MANAGER"], "Finance": ["ADMIN", "ACCOUNTANT"],
      "Staff": ["ADMIN"], "Admissions": ["ADMIN", "REGISTRAR"], "Users & roles": ["ADMIN"], "Activity log": ["ADMIN"],
      "Classes": ["ADMIN", "REGISTRAR", "VIEWER"], "Attendance": ["ADMIN", "REGISTRAR", "VIEWER"],
      "Calendar": ["ADMIN"], "Reports": ["ADMIN", "REGISTRAR", "VIEWER"], "Students": ["ADMIN", "REGISTRAR", "VIEWER"]
    };
    for (const [section, sectionRoles] of Object.entries(allowed)) {
      if (!hasAny(sectionRoles)) document.querySelectorAll(`[data-section="${section}"]`).forEach(button => { button.hidden = true; });
    }
  }).catch(() => {});
})();
