package com.schooldesk.finance;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/finance")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class FinanceController {
    private static final List<String> METHODS = List.of("Cash", "Bank", "Mobile money", "Other");
    private final JdbcTemplate jdbc;

    public FinanceController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record FeePlan(@NotBlank @Size(max=20) String grade, @Size(max=30) String className,
            @NotNull @DecimalMin("0.00") BigDecimal monthlyAmount) { }
    public record ChargeRun(@NotBlank String month, @NotNull LocalDate dueDate) { }
    public record FeePayment(@NotNull Long chargeId, @NotNull @DecimalMin("0.01") BigDecimal amount,
            @NotBlank String paymentMethod, @Size(max=100) String reference, @NotNull LocalDate receivedOn) { }
    public record Entry(@NotBlank String entryType, @NotBlank @Size(max=80) String category,
            @NotNull @DecimalMin("0.01") BigDecimal amount, @NotNull LocalDate entryDate,
            @NotBlank String paymentMethod, @Size(max=100) String reference, @Size(max=500) String note) { }
    public record Salary(@NotNull @DecimalMin("0.00") BigDecimal monthlySalary) { }
    public record PayrollPayment(@NotBlank String username, @NotBlank String month,
            @NotNull @DecimalMin("0.01") BigDecimal amount, @NotNull LocalDate paidOn,
            @NotBlank String paymentMethod, @Size(max=100) String reference) { }

    @GetMapping("/summary")
    public Map<String,Object> summary(@RequestParam String month) {
        YearMonth period = parseMonth(month);
        LocalDate first = period.atDay(1), next = period.plusMonths(1).atDay(1);
        Map<String,Object> result = jdbc.queryForMap("""
                SELECT
                  COALESCE((SELECT SUM(amount_due) FROM fee_charges WHERE billing_month=?),0) AS feesCharged,
                  COALESCE((SELECT SUM(amount) FROM fee_payments WHERE received_on>=? AND received_on<?),0) AS feesCollected,
                  COALESCE((SELECT SUM(amount) FROM finance_entries WHERE entry_type='Income' AND entry_date>=? AND entry_date<?),0) AS otherIncome,
                  COALESCE((SELECT SUM(amount) FROM finance_entries WHERE entry_type='Expense' AND entry_date>=? AND entry_date<?),0) AS expenses,
                  COALESCE((SELECT SUM(amount) FROM payroll_payments WHERE pay_month=?),0) AS payrollPaid
                """, first, first, next, first, next, first, next, first);
        result.put("month", period.toString());
        return result;
    }

    @GetMapping("/fee-plans")
    public List<Map<String,Object>> feePlans() {
        return jdbc.queryForList("SELECT id,grade,class_name AS className,monthly_amount AS monthlyAmount,active FROM fee_plans ORDER BY grade,class_name");
    }

    @PostMapping("/fee-plans")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> saveFeePlan(@Valid @RequestBody FeePlan request, Authentication actor) {
        String grade = request.grade().trim(), className = request.className() == null ? "" : request.className().trim();
        jdbc.update("""
                INSERT INTO fee_plans (grade,class_name,monthly_amount,created_by,active) VALUES (?,?,?,?,TRUE)
                ON DUPLICATE KEY UPDATE monthly_amount=VALUES(monthly_amount),active=TRUE
                """, grade, className, request.monthlyAmount(), actor.getName());
        audit(actor, "SAVE", "FEE_PLAN", grade + ":" + (className.isEmpty() ? "all classes" : className));
        return jdbc.queryForMap("SELECT id,grade,class_name AS className,monthly_amount AS monthlyAmount,active FROM fee_plans WHERE grade=? AND class_name=?", grade, className);
    }

    @PostMapping("/charges/generate")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String,Object> generateCharges(@Valid @RequestBody ChargeRun request, Authentication actor) {
        YearMonth period = parseMonth(request.month());
        LocalDate first = period.atDay(1);
        int count = jdbc.update("""
                INSERT IGNORE INTO fee_charges (student_id,billing_month,amount_due,due_date,created_by)
                SELECT st.student_id,?,COALESCE(class_plan.monthly_amount,grade_plan.monthly_amount),?,?
                FROM students st
                LEFT JOIN fee_plans class_plan ON class_plan.grade=st.grade AND class_plan.class_name=COALESCE(st.class_name,'') AND class_plan.active=TRUE
                LEFT JOIN fee_plans grade_plan ON grade_plan.grade=st.grade AND grade_plan.class_name='' AND grade_plan.active=TRUE
                WHERE st.status='Enrolled' AND COALESCE(class_plan.monthly_amount,grade_plan.monthly_amount) IS NOT NULL
                """, first, request.dueDate(), actor.getName());
        audit(actor, "GENERATE", "MONTHLY_FEES", period.toString());
        return Map.of("created", count, "month", period.toString());
    }

    @GetMapping("/charges")
    public List<Map<String,Object>> charges(@RequestParam String month) {
        LocalDate first = parseMonth(month).atDay(1);
        return jdbc.queryForList("""
                SELECT c.id AS chargeId,c.student_id AS studentId,s.student_name AS studentName,s.grade,s.class_name AS className,
                       c.billing_month AS billingMonth,c.due_date AS dueDate,c.amount_due AS amountDue,
                       COALESCE(SUM(p.amount),0) AS amountPaid,
                       c.amount_due-COALESCE(SUM(p.amount),0) AS balance
                FROM fee_charges c JOIN students s ON s.student_id=c.student_id
                LEFT JOIN fee_payments p ON p.charge_id=c.id
                WHERE c.billing_month=?
                GROUP BY c.id,s.student_id,s.student_name,s.grade,s.class_name,c.billing_month,c.due_date,c.amount_due
                ORDER BY s.student_name,s.student_id
                """, first);
    }

    @PostMapping("/payments")
    @Transactional
    public Map<String,Object> receivePayment(@Valid @RequestBody FeePayment request, Authentication actor) {
        checkMethod(request.paymentMethod());
        Map<String,Object> charge;
        try { charge = jdbc.queryForMap("SELECT id,amount_due FROM fee_charges WHERE id=? FOR UPDATE", request.chargeId()); }
        catch (org.springframework.dao.EmptyResultDataAccessException ex) { throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Fee charge not found."); }
        BigDecimal paid = jdbc.queryForObject("SELECT COALESCE(SUM(amount),0) FROM fee_payments WHERE charge_id=?", BigDecimal.class, request.chargeId());
        BigDecimal balance = ((BigDecimal) charge.get("amount_due")).subtract(paid == null ? BigDecimal.ZERO : paid);
        if (request.amount().compareTo(balance) > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment is larger than the remaining balance.");
        jdbc.update("INSERT INTO fee_payments (charge_id,amount,payment_method,reference,received_on,recorded_by) VALUES (?,?,?,?,?,?)",
                request.chargeId(), request.amount(), request.paymentMethod(), clean(request.reference()), request.receivedOn(), actor.getName());
        audit(actor, "RECEIVE_PAYMENT", "FEE_CHARGE", String.valueOf(request.chargeId()));
        return Map.of("received", request.amount(), "remaining", balance.subtract(request.amount()));
    }

    @GetMapping("/payments")
    public List<Map<String,Object>> payments(@RequestParam String month) {
        YearMonth period = parseMonth(month);
        return jdbc.queryForList("""
                SELECT p.id,s.student_id AS studentId,s.student_name AS studentName,p.amount,p.payment_method AS paymentMethod,
                       p.reference,p.received_on AS receivedOn,p.recorded_by AS recordedBy
                FROM fee_payments p JOIN fee_charges c ON c.id=p.charge_id JOIN students s ON s.student_id=c.student_id
                WHERE p.received_on>=? AND p.received_on<? ORDER BY p.received_on DESC,p.id DESC
                """, period.atDay(1), period.plusMonths(1).atDay(1));
    }

    @GetMapping("/entries")
    public List<Map<String,Object>> entries(@RequestParam String month) {
        YearMonth period = parseMonth(month);
        return jdbc.queryForList("""
                SELECT id,entry_type AS entryType,category,amount,entry_date AS entryDate,payment_method AS paymentMethod,
                       reference,note,recorded_by AS recordedBy
                FROM finance_entries WHERE entry_date>=? AND entry_date<? ORDER BY entry_date DESC,id DESC
                """, period.atDay(1), period.plusMonths(1).atDay(1));
    }

    @PostMapping("/entries")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> recordEntry(@Valid @RequestBody Entry request, Authentication actor) {
        String type = request.entryType().trim();
        if (!List.of("Income", "Expense").contains(type)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose income or expense.");
        checkMethod(request.paymentMethod());
        jdbc.update("INSERT INTO finance_entries (entry_type,category,amount,entry_date,payment_method,reference,note,recorded_by) VALUES (?,?,?,?,?,?,?,?)",
                type, request.category().trim(), request.amount(), request.entryDate(), request.paymentMethod(), clean(request.reference()), clean(request.note()), actor.getName());
        audit(actor, "RECORD", "FINANCE_" + type.toUpperCase(), request.category().trim());
        return Map.of("saved", true);
    }

    @GetMapping("/staff")
    public List<Map<String,Object>> staff() {
        return jdbc.queryForList("""
                SELECT username,display_name AS displayName,role,employee_code AS employeeCode,telephone,job_title AS jobTitle,monthly_salary AS monthlySalary
                FROM app_users WHERE enabled=TRUE AND role<>'VIEWER' ORDER BY display_name
                """);
    }

    @PatchMapping("/staff/{username}/salary")
    public Map<String,Object> setSalary(@PathVariable String username, @Valid @RequestBody Salary request, Authentication actor) {
        jdbc.update("UPDATE app_users SET monthly_salary=? WHERE username=? AND enabled=TRUE AND role<>'VIEWER'", request.monthlySalary(), username);
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE username=? AND enabled=TRUE AND role<>'VIEWER'", Integer.class, username);
        if (exists == null || exists == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Enabled staff account not found.");
        audit(actor, "SET_SALARY", "STAFF", username);
        return Map.of("username", username, "monthlySalary", request.monthlySalary());
    }

    @GetMapping("/payroll")
    public List<Map<String,Object>> payroll(@RequestParam String month) {
        LocalDate first = parseMonth(month).atDay(1);
        return jdbc.queryForList("""
                SELECT p.id,u.username,u.display_name AS displayName,p.pay_month AS payMonth,p.amount,p.paid_on AS paidOn,
                       p.payment_method AS paymentMethod,p.reference
                FROM payroll_payments p JOIN app_users u ON u.username=p.staff_username
                WHERE p.pay_month=? ORDER BY u.display_name
                """, first);
    }

    @PostMapping("/payroll")
    @Transactional
    public Map<String,Object> payStaff(@Valid @RequestBody PayrollPayment request, Authentication actor) {
        YearMonth period = parseMonth(request.month());
        checkMethod(request.paymentMethod());
        Integer eligible = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE username=? AND enabled=TRUE AND role<>'VIEWER'", Integer.class, request.username());
        if (eligible == null || eligible == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an enabled staff account.");
        try {
            jdbc.update("INSERT INTO payroll_payments (staff_username,pay_month,amount,paid_on,payment_method,reference,recorded_by) VALUES (?,?,?,?,?,?,?)",
                    request.username(), period.atDay(1), request.amount(), request.paidOn(), request.paymentMethod(), clean(request.reference()), actor.getName());
        } catch (DuplicateKeyException ex) { throw new ResponseStatusException(HttpStatus.CONFLICT, "A payroll payment is already recorded for this staff member and month."); }
        audit(actor, "PAYROLL", "STAFF", request.username() + ":" + period);
        return Map.of("paid", request.amount(), "username", request.username(), "month", period.toString());
    }

    private YearMonth parseMonth(String value) {
        try { return YearMonth.parse(value); }
        catch (RuntimeException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Month must use YYYY-MM format."); }
    }
    private void checkMethod(String method) {
        if (!METHODS.contains(method)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose Cash, Bank, Mobile money, or Other.");
    }
    private String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private void audit(Authentication actor, String action, String type, String id) {
        jdbc.update("INSERT INTO audit_events (actor_username,action,resource_type,resource_id) VALUES (?,?,?,?)", actor.getName(), action, type, id);
    }
}
