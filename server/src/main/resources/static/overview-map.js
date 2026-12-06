(() => {
  const group = document.querySelector("#wheel-sectors");
  if (!group) return;

  const cx = 360;
  const cy = 323;
  const outerRadius = 286;
  const innerRadius = 99;
  const labelRadius = 194;
  const modules = [
    { label: ["Students"], href: "/#students", color: "#e6f3f8", description: "Pupil records and class assignments" },
    { label: ["Admissions"], href: "/admissions.html", color: "#f7eee0", description: "Pupil admission details and contacts" },
    { label: ["Classes", "and year groups"], href: "/classes.html", color: "#e9f2e4", description: "Classes, capacity, and class teachers" },
    { label: ["Attendance"], href: "/attendance-england.html", color: "#f5e8ef", description: "Morning and afternoon attendance register" },
    { label: ["Staff", "and roles"], href: "/admin.html#staff", color: "#f4e9ec", description: "Staff accounts and role access" },
    { label: ["Marks and", "report cards"], href: "/academics.html", color: "#e9edf8", description: "Teacher marks, review, and printable report cards" },
    { label: ["Fees and", "finance"], href: "/finance.html", color: "#f7eddf", description: "Monthly fees, payments, and school accounts" },
    { label: ["Reports and", "insights"], href: "/reports.html", color: "#e4f1ec", description: "School attendance and enrollment reports" }
  ];

  const polar = (radius, degrees) => {
    const radians = degrees * Math.PI / 180;
    return { x: cx + radius * Math.cos(radians), y: cy + radius * Math.sin(radians) };
  };
  const svg = (name, attributes = {}) => {
    const element = document.createElementNS("http://www.w3.org/2000/svg", name);
    for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
    return element;
  };

  modules.forEach((module, index) => {
    const middle = -90 + index * 45;
    const start = polar(outerRadius, middle - 22.5);
    const end = polar(outerRadius, middle + 22.5);
    const innerEnd = polar(innerRadius, middle + 22.5);
    const innerStart = polar(innerRadius, middle - 22.5);
    const sector = svg("a", { href: module.href, class: "wheel-sector-link", "aria-label": `${module.label.join(" ")}: ${module.description}` });
    const title = svg("title");
    title.textContent = `${module.label.join(" ")} — ${module.description}`;
    sector.append(title);
    sector.append(svg("path", {
      class: "wheel-sector",
      fill: module.color,
      d: `M ${start.x} ${start.y} A ${outerRadius} ${outerRadius} 0 0 1 ${end.x} ${end.y} L ${innerEnd.x} ${innerEnd.y} A ${innerRadius} ${innerRadius} 0 0 0 ${innerStart.x} ${innerStart.y} Z`
    }));

    const point = polar(labelRadius, middle);
    const text = svg("text", { class: "wheel-sector-text", x: point.x, y: point.y, "text-anchor": "middle", "dominant-baseline": "middle" });
    const offset = module.label.length > 1 ? -7 : 0;
    module.label.forEach((line, lineIndex) => {
      const tspan = svg("tspan", { x: point.x, dy: lineIndex === 0 ? offset : 17 });
      tspan.textContent = line;
      text.append(tspan);
    });
    sector.append(text);
    group.append(sector);
  });
})();
