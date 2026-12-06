# SchoolDesk

**SchoolDesk is a portfolio project:** an early school-administration prototype that brings pupil records, classes, attendance, academics, fees, staff access, and reports into one role-based workspace.

> **Status:** early demo, not ready for live pupil records or production use. Use fictional data only. It is not certified or approved by a government or school authority.

The prototype uses separate staff logins and job roles in a single-school setup. The England-specific admissions and attendance screens are exploratory workflows and need school-led review before any pilot. See [England school readiness](ENGLAND_READINESS.md) for known gaps.

## Preview

![SchoolDesk visual design preview with fictional pupil records](schooldesk-preview.png)

*This is a browser-only design preview with fictional sample records. It does not connect to the server or a database.*

## Technology and project layout

- **Server:** Java, Spring Boot, MySQL, and Flyway database migrations.
- **Web interface:** HTML, CSS, and JavaScript served by the Java app.
- **Desktop shell:** a small JavaFX client in `desktop-client/`.
- **Server code and setup:** `server/`, including the database migrations, local startup script, and development deployment examples.
- **Project notes:** `ENGLAND_READINESS.md` lists known prototype limitations and remaining school-review work.

## What is in this MVP

- Staff sign-in using server sessions and hashed passwords.
- Individual staff roles: `ADMIN`, `REGISTRAR`, `VIEWER`, `ACCOUNTANT`, `TEACHER`, and `CLASS_MANAGER`; each role opens its own work area.
- Student list with paging, search, grade/status filters, add, edit, and reasoned withdraw/status changes. Each status change stores the previous and new status, reason, staff member, and time; admins/registrars can view the history. Attendance history stays linked to withdrawn students.
- Classes with grade, room, capacity, homeroom teacher, student counts, and active/closed status.
- Staff profiles with employee code, phone, job title, separate logins, role changes, temporary password resets, and audit-history review.
- Daily attendance by grade/class with Present, Absent, Late, and Excused statuses, staff attribution, and activity records.
- England-specific AM/PM attendance prototype using current England codes, required activity/cause notes for selected codes, staff attribution, and a reasoned amendment history. It is separate from the original daily-status table and has no DfE integration or statutory export yet.
- Administrator-managed school calendar for regular expected weekdays and reasoned date exceptions for closure/half-days; its history records who changed the schedule. England attendance summaries can show overall expected sessions only when the full report range is configured; pupil-specific percentages remain intentionally unavailable until individual attendance spans and school-approved rules are implemented.
- England admission-details prototype for existing student records, including separate legal forename, middle names, surname, preferred/former surname, optional existing UPN and postcode, and parent contacts. Changes are reasoned and auditable. Only administrators and registrars can access those details. SchoolDesk does not generate UPNs. The admission/withdrawal decision workflow, transfer formats, and retention controls remain unfinished.
- Attendance date-range reports with daily totals, individual marks, and CSV export; current enrollment counts by grade/status.
- Academic terms and grade subjects; teacher-to-class/subject assignments; draft and submitted student marks.
- Class managers review completeness and prepare individual report cards that can be printed from the browser.
- Accountant workspace for monthly grade/class fee plans, monthly student charges, fee payments, other income/expenses, salary details, and monthly payroll records.
- Staff attendance is intentionally not part of this demo. Term naming and score display stay flexible until the school confirms its calendar and grading scale.
- Database migrations create and update the MySQL schema, including dated attendance records.
- CSRF protection, HTTP-only session cookies, server-side validation, parameterized SQL, and a 200-record maximum per list request.
- Staff password change with current-password verification, a 14-character minimum, password hashing, audit logging, and expiry of other active sessions.
- New staff and administrator-reset passwords are temporary; the staff member must change the password before opening student records.
- Active sessions are expired after an administrator changes a staff member's role or disables that account.

## Preview the design

Open [the visual demo](index.html) in a browser. It uses fictional browser-only sample records; it is just a design preview. The connected early MVP starts from its own sign-in page when you run the server.

## Local setup (Windows, development only)

1. Install MySQL Server and make sure its service is running. Create a dedicated empty database and local account in MySQL Workbench. For a local development database, run this SQL after replacing the example password with a new, unique password:

   ```sql
   CREATE DATABASE schooldesk CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   CREATE USER 'schooldesk_app'@'localhost' IDENTIFIED BY 'REPLACE_WITH_A_UNIQUE_PASSWORD';
   GRANT ALL PRIVILEGES ON schooldesk.* TO 'schooldesk_app'@'localhost';
   ```

   This broad grant is for a disposable local development database so Flyway can create its schema. The local bootstrap administrator must change the initial password at first sign-in. This is not an acceptable production database grant.

2. Open PowerShell in the `SchoolDesk\server` folder and start the setup script. Local finance totals default to GBP; change `SCHOOLDESK_CURRENCY` in `start-local.ps1` if you are configuring another currency:

   ```powershell
   .\start-local.ps1
   ```

   The server's Maven output is shown in PowerShell and copied to a timestamped log in your Windows temporary folder. If startup stops, use the log path printed at the beginning to find the first cause. The password prompts use secure input and are not echoed into this Maven log.

   The launcher checks port 8080 before asking for database credentials. If another SchoolDesk copy is already using that port, leave it running and start this copy on port 8081 with `.\start-local.ps1 -Port 8081`. Use the matching address `http://localhost:8081` below.

   It asks for the database, school name, and first administrator details. Password prompts are hidden. Leave the administrator username/password blank on later starts after your first account has been created. The admin password on first startup must have at least 14 characters.

   If the script cannot find Maven, install Maven or Apache NetBeans. If you prefer manual setup, set the documented `SCHOOLDESK_*` environment variables in that PowerShell window and run `mvn spring-boot:run` from `server`.

3. Visit `http://localhost:8080` (or `http://localhost:8081` if you started with `-Port 8081`). Sign in with the administrator account you created. On first start, Flyway creates the schema and SchoolDesk creates that administrator account. Later startups leave existing accounts alone. The local script disables the cookie's HTTPS-only flag for localhost; the server defaults it to enabled for HTTPS deployments.

For the England attendance prototype, sign in as an administrator, open **Attendance → School calendar**, confirm the date range and regular school days with the school, then add closure or half-day exceptions. The attendance report shows overall expected AM/PM sessions only when the report range is fully inside that calendar. These totals are a setup aid, not statutory attendance percentages or DfE returns.

Do not expose port 8080 to the public internet. A real deployment must terminate HTTPS at a trusted reverse proxy and keep the app/database private behind it.

## Local container deployment (Windows pilot)

The Docker Compose bundle is a single-school pilot setup. It runs the app and MySQL in separate Linux containers, keeps MySQL off the host network, binds the app only to `localhost`, and uses separate database accounts: the app account can read and change records, while Flyway uses a schema-scoped migration account. The first administrator receives a generated one-time password and must replace it at first sign-in.

Install Docker Desktop with Linux containers and PowerShell 7. From `server\deployment`, run:

```powershell
.\start-docker.ps1
```

The first run generates protected database secret files under `deployment\secrets`. Keep those files private and retain a protected copy; losing them prevents the app from connecting to that database. The startup script runs a one-time database setup, displays the initial administrator password once, then clears it from the temporary bootstrap file. Save the password securely before closing the terminal. Edit `deployment\school.env` to set the school name and `SCHOOLDESK_CURRENCY` (GBP by default). Open `http://localhost:8080` on the same computer.

The app port is loopback-only and the MySQL port is not published. This is useful for a local pilot and testing. To let staff use it across a school network, place it behind a trusted HTTPS reverse proxy and configure secure certificates and backups. Do not expose the app directly to the internet. Database data lives in the named Docker volume `schooldesk_database`; preserve that volume and the secret files together during host moves and restore work. `docker compose down` leaves the database volume in place; deleting the volume permanently removes its data.

Before the first run, copy `school.env.example` to `school.env` in `server\deployment` and edit the local school name and currency. The local `school.env` file is ignored by Git so those settings are not published with the portfolio repository.

The container bundle has not been built or launched on this computer because Docker Desktop is not installed here. It needs a live deployment rehearsal, database restore drill, and HTTPS proxy configuration before a school pilot.

## API outline

- `GET /api/me`, `GET /api/csrf`, `POST /api/me/password`
- `GET /api/students?q=&grade=&status=&limit=&offset=`
- `POST /api/students`, `PUT /api/students/{id}`, `POST /api/students/{id}/archive` (withdrawal requires a reason), `GET /api/students/{id}/status-history` (admin/registrar)
- `GET /api/students/summary`
- `GET /api/attendance?date=YYYY-MM-DD&grade=Grade%201&className=`
- `GET /api/attendance/summary?date=YYYY-MM-DD`, `POST /api/attendance`
- Admin/registrar only: `GET /api/admissions`, `GET /api/admissions/{studentId}`, `GET /api/admissions/{studentId}/amendments`, `PUT /api/admissions/{studentId}`. Amendments keep before/after field snapshots, reason, staff member, and time.
- England attendance: `GET /api/england-attendance?date=&grade=&className=`, `GET /api/england-attendance/summary?date=`, `GET /api/england-attendance/amendments?date=`, `GET /api/england-attendance/report?from=&to=&grade=&className=`, `POST /api/england-attendance`. Corrections keep old/new codes and notes, reason, staff member, and time. Calendar reads are available at `GET /api/england-attendance/calendar` and `/calendar/day?date=`; only admins can change the regular schedule or reasoned date exceptions.
- `GET /api/classes`, `POST /api/classes`, `PUT /api/classes/{id}`
- `GET /api/reports/enrollment`, `GET /api/reports/attendance?from=&to=&grade=&className=`
- Academics: `/api/academics/terms`, `/api/academics/subjects`, `/api/academics/assignments`, `/api/academics/marks`, `/api/academics/class-report`, and `/api/academics/report-card`.
- Finance (administrator/accountant only): `/api/finance/summary`, `/api/finance/fee-plans`, `/api/finance/charges`, `/api/finance/payments`, `/api/finance/entries`, and `/api/finance/payroll`.
- Admin only: `GET/POST /api/admin/staff`, `PATCH /api/admin/staff/{id}`, `POST /api/admin/staff/{id}/reset-password`, `GET /api/audit`

The connected screens are served by the Java app at `/`, `/admissions.html`, `/attendance.html`, `/attendance-england.html`, `/england-attendance-report.html`, `/calendar.html`, `/classes.html`, `/reports.html`, `/admin.html`, `/academics.html`, `/report-card.html`, `/finance.html`, and `/account.html`. Open them through the running app, for example `http://localhost:8080/admissions.html`; do not double-click an HTML file in File Explorer because its API calls need the running server. The separate root `index.html` remains the browser-only visual demo.

Mutating requests require the signed-in session and CSRF token. New staff accounts are created by an administrator; there is no public registration endpoint. Temporary passwords are not returned by the server after account creation or reset, so the administrator should provide the chosen value to the staff member through an appropriate private channel.

## Encrypted MySQL backups (Windows)

The maintenance scripts require PowerShell 7 or later and the MySQL command-line tools (`mysql.exe` and `mysqldump.exe`). Put the MySQL Server `bin` folder on `PATH`, or set `MYSQL_BIN` to that folder in the PowerShell window. The scripts ask for connection details and hide the database password.

Create an encrypted backup from the `server` folder:

```powershell
pwsh -NoProfile -File .\maintenance\Backup-SchoolDesk.ps1
```

Backups go to `server\maintenance\backups` by default. The script prompts for a new passphrase twice, writes an AES-GCM authenticated encrypted file (`.sdbk`), and prints its SHA-256 checksum. Use a long passphrase and store it separately from the backup. SchoolDesk cannot recover a lost passphrase. The raw SQL dump and temporary MySQL credentials are kept in a temporary folder restricted to your Windows account and removed when the script exits normally. Do not put backups in a shared or web-served folder; protect the backup drive and keep an encrypted offsite copy.

Use a MySQL account with `SELECT` access to the SchoolDesk tables. Add `SHOW VIEW` or `TRIGGER` only if the database contains views or triggers. The backup command uses a consistent InnoDB snapshot and disables GTID metadata; see the [MySQL `mysqldump` privilege and option reference](https://dev.mysql.com/doc/refman/8.4/en/mysqldump.html).

Restore only while the SchoolDesk app is stopped. Create a separate, empty MySQL database first, then run:

```powershell
pwsh -NoProfile -File .\maintenance\Restore-SchoolDesk.ps1 -BackupFile 'D:\SchoolDeskBackups\SchoolDesk-schooldesk-20261202-120000Z.sdbk'
```

The script verifies the whole encrypted file before connecting to MySQL, checks that the target database has no tables or views, and asks you to type its name before importing. Use a database account with sufficient restore privileges. If the import reports an error, keep the app stopped and inspect the target database; a failed SQL import may have applied only part of the backup. The scripts do not delete or overwrite an existing database. Perform restore drills using a separate database before relying on backups.

The encrypted file format uses PBKDF2-HMAC-SHA-256 to derive an AES-256 key and AES-GCM authentication per chunk. This protects the backup file itself; it does not replace encrypted storage, access controls, offsite retention, or tested recovery procedures.

For a container deployment, preserve the database secret files separately in an encrypted and access-controlled location along with the encrypted SQL backup. The SQL backup does not contain those credentials.

### Docker encrypted backups and recovery copies

From the `server` folder, create an encrypted backup of the running Docker database:

```powershell
pwsh -NoProfile -File .\maintenance\Backup-SchoolDesk-Docker.ps1
```

The script asks for a new passphrase twice, streams a consistent MySQL dump into a private temporary folder, encrypts it as an authenticated `.sdbk` file, and prints a SHA-256 checksum. Store the passphrase separately from the backup. Keep the `deployment\secrets` folder in a separate encrypted, access-controlled backup; the database dump does not contain those connection secrets.

To rehearse recovery without touching the running school database, restore into a brand-new Docker project and volume:

```powershell
pwsh -NoProfile -File .\maintenance\Restore-SchoolDesk-Docker.ps1 `
  -BackupFile 'D:\SchoolDeskBackups\SchoolDesk-schooldesk-20261202-120000Z.sdbk' -Port 8081
```

On a new computer, install Docker Desktop and PowerShell 7, then run `deployment\Initialize-Deployment.ps1` once before the restore to create fresh credentials for the empty recovery database. On the original computer, keep the existing protected deployment secrets. The restore checks that its new database is empty before importing, starts the recovered copy on `http://localhost:8081`, and leaves the original project and volume alone. Review the recovery copy before changing a school’s live deployment. Failed restores remove only their uniquely named, incomplete recovery project; the encrypted backup remains unchanged.

This is a manual recovery rehearsal workflow, not a managed backup service. A school deployment still needs scheduled offsite backup retention, restore drills, monitored alerts, and a written recovery plan.

## Before a school pilot or sale

This early MVP is not certified or ready for real student records, government deployment, or sale as a production service. Fees, payroll, marks, and printable report cards are demo workflows and still need school-led acceptance, currency and grading confirmation, and data-integrity review. A school-specific privacy/security review, applicable-law review, HTTPS deployment, separate restricted database migration/runtime users, backups and restore drills, account recovery, rate limiting, accessibility review, monitoring, support process, and deployment documentation remain necessary. Parent/guardian portal and official government-system integrations are not built. England-specific gaps are tracked in [ENGLAND_READINESS.md](ENGLAND_READINESS.md).

