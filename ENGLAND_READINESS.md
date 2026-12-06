# SchoolDesk: England school readiness

**Status: early demo, not ready for live pupil data, procurement, or sale as a production MIS.** This is an engineering checklist, not legal advice or a statement of DfE approval. England's requirements do not automatically apply in Scotland, Wales, or Northern Ireland.

## What we have now

- The existing MVP has separate staff accounts and work roles, a student list, classes, teacher marks, printable demo report cards, and an accountant workspace.
- Staff attendance is intentionally out of scope, as agreed.
- A separate England attendance screen records AM and PM using the England code set and captures an amendment reason and actor. Administrators can configure regular school weekdays and dated AM/PM exceptions; changes have a reason and history. The report can show overall expected sessions for a fully covered date range and offers CSV export. It does not calculate pupil attendance percentages because pupil-specific start/leaving dates and school-approved calculation rules are not yet applied.
- An England admission-details screen stores a pupil's school-used name, sex, date of birth, home address, start date, last school, parent names and addresses, normal residence, and emergency numbers. Admission details are restricted to administrators and registrars; saved changes require a reason and save before/after field snapshots.
- The general student register now records simple status changes (including a reason, staff member, and time) and keeps the student and attendance history when marked withdrawn. This is not the England statutory admission-register deletion workflow and does not decide whether a permitted deletion ground applies.
- It is still a prototype: code selection requires school policy knowledge; this screen does not connect to DfE systems or submit statutory returns.

## Work required before an England school pilot

### 1. Admission register and pupil records

- Extend the admission screen with admission/withdrawal decisions, permitted deletion grounds, address and school-history changes, an auditable original-value history, and six-year retention controls.
- Support transfers and pupil information transfer with current Common Transfer File and DfE specifications.
- The admission screen can store an existing school-assigned UPN and prevents duplicates; it does not generate temporary UPNs. Agree the UPN workflow with a school before relying on it. Do not collect other optional or sensitive pupil information until a school has a clear purpose and retention rule.
- Map all fields to the current School Census and Common Transfer File specifications, then validate import/export files against current DfE guidance.
- The base student list still has one general-purpose pupil-name field. A restricted admission-details screen now captures separate legal forename, middle names, surname, preferred/former surname, an existing UPN, and postcode, with reasoned before/after history. Older admission records need school review and completion; SchoolDesk does not generate UPNs. The structured model still lacks other census/share items such as national curriculum year, ethnicity, first language, and applicable pupil-characteristic fields. Design these with a school and its data-protection lead before collecting them; do not treat the current CSV reports as official returns.

### 2. Attendance

- The date-range report summarizes the codes saved so far. The configurable school calendar now supplies overall expected AM/PM sessions, with dated closures and half-day overrides. Build missed-register follow-up, configurable register times, pupil-specific expected-session rules, approved percentage calculations, and statutory data exports.
- Complete DfE compatibility and integration work for daily attendance sharing and relevant returns. Localhost-only screens do not meet this need.
- SchoolDesk is not on DfE's published list of MIS suppliers compatible with Wonde. The current local prototype therefore has no continuous secure DfE attendance-sharing route. Direct weekly portal submission is described for the small number of schools without a compatible MIS; it is not evidence that this prototype is approved or compatible.
- Have a school attendance lead review every code, note requirement, workflow, and report against their policy and current regulations before a pilot.
- Set and enforce the six-year register retention period, and prove corrections keep the original, amended value, reason, timestamp, and staff member.

### 3. Privacy and child safeguarding

- Agree controller/processor roles with each school; prepare a UK GDPR Article 28 processor agreement, data-flow map, privacy information, subprocessor list, breach process, data-subject request process, retention schedule, deletion/export process, and international-transfer review.
- Support each school's DPIA and safeguarding/privacy review; give schools controls for minimisation and retention.
- Avoid placing medical diagnoses or detailed family circumstances in attendance notes. Restrict access to any notes that a school legitimately requires.

### 4. Cyber security and operations

- Choose paid, UK-appropriate secure hosting before remote access. Require HTTPS, managed secrets, network isolation, least-privilege database accounts, MFA for staff, rate limits, monitoring, patching, incident response, and tested recovery.
- Demonstrate scheduled encrypted off-site backups and regular restore drills. Document uptime, support, disaster recovery, data return, and secure deletion when a school leaves.
- Complete an independent security review and assess Cyber Essentials certification; DfE supplier guidance identifies Cyber Essentials as a common school expectation.
- Do not expose the local `localhost:8080` demo to the internet. Use fictional pupil data in screen recordings and demonstrations.

### 5. England school workflows

- Get a school to approve the report-card template, assessment scale, term calendar, roles, attendance, and admission workflows. The current report card is a demo template and is not a statutory report guarantee.
- Keep fees optional and configurable. For many state primary schools, “monthly tuition fees” is not the right default; explore school-defined charges such as meals, clubs, trips, or other approved payments with an accountant.
- Complete accessibility checks, keyboard operation, readable print/PDF layouts, and school-led acceptance using fictional data.
- Write onboarding, staff training, support, procurement, pricing, and service terms before offering a paid pilot.

## Next order of work

1. Build admission, transfer, and withdrawal workflows against the permitted deletion grounds, and record those decisions with a school-approved process.
2. Map School Census and Common Transfer File formats and build validators/import/export.
3. Add attendance follow-up, pupil-specific expected-session calculations, statutory data sharing/export, and six-year register retention controls; have the school validate the calendar before using it.
4. Add data-protection, retention, backup, and support controls.
5. Run school-led acceptance on a private, fictional-data demo; only then plan hosting and a pilot.

## Official references

- [DfE: Working together to improve school attendance, July 2026](https://www.gov.uk/government/publications/working-together-to-improve-school-attendance) — session registers, national codes, register amendments, and six-year register retention.
- [DfE: Share daily school attendance data](https://www.gov.uk/guidance/share-your-daily-school-attendance-data) — compatible MIS and daily attendance sharing.
- [DfE: Common Transfer File 26 specification](https://www.gov.uk/government/publications/common-transfer-file-26-specification) — current CTF specification, valid from September 2026.
- [DfE: School Census data items, 2026 to 2027](https://www.gov.uk/guidance/complete-the-school-census/data-items-2026-to-2027).
- [DfE: Cyber security core standard for schools and colleges](https://www.gov.uk/guidance/meeting-digital-and-technology-standards-in-schools-and-colleges/cyber-security-core-standard).
- [DfE Cyber Security Hub: Third-party suppliers for schools](https://cyber-security-hub.education.gov.uk/third-party-suppliers) — supplier checks, Cyber Essentials, incident response, backup, and exit expectations.
- [ICO: Edtech examined — findings from audits](https://ico.org.uk/media2/13yfm55z/edtech-examined-key-findings-from-our-audits.pdf) — processor contracts, privacy information, data flows, minimisation, and DPIA support.
