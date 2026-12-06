(() => {
  const page = location.pathname.split("/").filter(Boolean).pop() || "index.html";
  const flows = {
    "index.html": { selector: ".student-editor-heading", title: "Student record workflow", steps: [["Add details", "Enter the pupil’s school record"], ["Assign a class", "Choose the correct grade and class"], ["Save and maintain", "Find, update, or withdraw with a reason"]] },
    "admissions.html": { selector: ".admission-tabs", title: "Admissions workflow", steps: [["Choose a pupil", "Start with a registry record"], ["Complete details", "Add admission and contact information"], ["Save changes", "Keep the admission history"]] },
    "classes.html": { selector: ".classes-head", title: "Class setup workflow", steps: [["Create a class", "Set grade, room, and capacity"], ["Assign a teacher", "Choose the homeroom lead"], ["Link pupils", "Assign students from their records"]] },
    "attendance-england.html": { selector: ".workspace-tabs", title: "Attendance workflow", steps: [["Choose the date", "Select a year group and class"], ["Mark each session", "Record the correct morning and afternoon code"], ["Save and review", "Keep the register and correction history"]] },
    "attendance.html": { selector: ".attendance-head", title: "Attendance workflow", steps: [["Choose date and class", "Load the right student roster"], ["Mark the register", "Record each pupil’s attendance"], ["Save changes", "Keep the saved school record"]] },
    "calendar.html": { selector: ".cal-tabs", title: "Calendar setup workflow", steps: [["Set the date range", "Enter the school year or term"], ["Choose school days", "Set expected morning and afternoon sessions"], ["Add exceptions", "Record closures and half days with a reason"]] },
    "england-attendance-report.html": { selector: ".report-tabs", title: "Attendance reporting workflow", steps: [["Choose a date range", "Filter year group or class if needed"], ["Review the totals", "Check session codes and pupil summaries"], ["Export the report", "Download the results for review"]] },
    "academics.html": { selector: ".academic-head", title: "Report card workflow", steps: [["Teachers submit marks", "Each teacher enters marks for their subject"], ["Class manager reviews", "Check that subjects and pupils are complete"], ["Print report cards", "Prepare and print the class results"]] },
    "finance.html": { selector: ".finance-head", title: "Monthly finance workflow", steps: [["Set monthly fee plans", "Choose a grade or class rate"], ["Bill and record payments", "Create charges and record receipts"], ["Review school accounts", "Check balances, expenses, and payroll"]] },
    "admin.html": { selector: ".admin-head", title: "Staff access workflow", steps: [["Create a staff login", "Use an individual account for each person"], ["Choose a job role", "Give access for that person’s work"], ["Review activity", "Check recorded changes and access"]] },
    "reports.html": { selector: ".reports-head", title: "School reporting workflow", steps: [["Choose a period", "Set dates, grade, or class"], ["Review the results", "Compare attendance and enrollment"], ["Export a copy", "Download the report for school review"]] },
    "account.html": { selector: ".page-heading", title: "Account security workflow", steps: [["Confirm your password", "Use the current sign-in password"], ["Choose a private password", "Use a long password you do not reuse"], ["Sign in again", "Keep the new password private"]] }
  };
  const flow = flows[page];
  if (!flow) return;

  const stylesheet = document.createElement("link");
  stylesheet.rel = "stylesheet";
  stylesheet.href = "/workflow.css";
  document.head.append(stylesheet);

  const strip = document.createElement("ol");
  strip.className = "workflow-strip";
  strip.setAttribute("aria-label", flow.title);
  flow.steps.forEach(([heading, description], index) => {
    const item = document.createElement("li");
    const number = document.createElement("span");
    number.className = "workflow-number";
    number.textContent = String(index + 1);
    const copy = document.createElement("span");
    const title = document.createElement("b");
    title.textContent = heading;
    const note = document.createElement("small");
    note.textContent = description;
    copy.append(title, note);
    item.append(number, copy);
    strip.append(item);
  });

  const target = document.querySelector(flow.selector);
  if (!target) return;
  target.insertAdjacentElement("afterend", strip);
})();
