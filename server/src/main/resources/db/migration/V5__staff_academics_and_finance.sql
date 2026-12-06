ALTER TABLE app_users
    DROP CHECK chk_app_users_role;

ALTER TABLE app_users
    ADD CONSTRAINT chk_app_users_role
        CHECK (role IN ('ADMIN', 'REGISTRAR', 'VIEWER', 'ACCOUNTANT', 'TEACHER', 'CLASS_MANAGER')),
    ADD COLUMN employee_code VARCHAR(40) NULL,
    ADD COLUMN telephone VARCHAR(30) NULL,
    ADD COLUMN job_title VARCHAR(100) NULL,
    ADD COLUMN monthly_salary DECIMAL(12,2) NULL,
    ADD CONSTRAINT uq_app_users_employee_code UNIQUE (employee_code),
    ADD CONSTRAINT chk_app_users_salary CHECK (monthly_salary IS NULL OR monthly_salary >= 0);

ALTER TABLE school_classes
    ADD COLUMN class_manager_username VARCHAR(80) NULL,
    ADD CONSTRAINT fk_school_classes_manager
        FOREIGN KEY (class_manager_username) REFERENCES app_users(username)
        ON UPDATE CASCADE ON DELETE SET NULL;

CREATE TABLE academic_terms (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    term_name VARCHAR(100) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_academic_term_name UNIQUE (term_name),
    CONSTRAINT chk_academic_term_dates CHECK (end_date >= start_date),
    CONSTRAINT fk_academic_term_creator FOREIGN KEY (created_by) REFERENCES app_users(username)
);

CREATE TABLE subjects (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    grade VARCHAR(20) NOT NULL,
    subject_name VARCHAR(80) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_subject_grade_name UNIQUE (grade, subject_name),
    CONSTRAINT fk_subject_creator FOREIGN KEY (created_by) REFERENCES app_users(username)
);

CREATE TABLE teaching_assignments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    class_id BIGINT NOT NULL,
    subject_id BIGINT NOT NULL,
    teacher_username VARCHAR(80) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    assigned_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_teaching_assignment_class_subject UNIQUE (class_id, subject_id),
    CONSTRAINT fk_teaching_assignment_class FOREIGN KEY (class_id) REFERENCES school_classes(id),
    CONSTRAINT fk_teaching_assignment_subject FOREIGN KEY (subject_id) REFERENCES subjects(id),
    CONSTRAINT fk_teaching_assignment_teacher FOREIGN KEY (teacher_username) REFERENCES app_users(username),
    CONSTRAINT fk_teaching_assignment_assigner FOREIGN KEY (assigned_by) REFERENCES app_users(username)
);

CREATE TABLE student_marks (
    student_id VARCHAR(32) NOT NULL,
    class_id BIGINT NOT NULL,
    subject_id BIGINT NOT NULL,
    term_id BIGINT NOT NULL,
    score DECIMAL(7,2) NOT NULL,
    maximum_score DECIMAL(7,2) NOT NULL DEFAULT 100,
    submitted BOOLEAN NOT NULL DEFAULT FALSE,
    teacher_username VARCHAR(80) NOT NULL,
    submitted_at TIMESTAMP NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (student_id, subject_id, term_id),
    CONSTRAINT chk_student_mark_range CHECK (score >= 0 AND maximum_score > 0 AND score <= maximum_score),
    CONSTRAINT fk_student_mark_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_student_mark_class FOREIGN KEY (class_id) REFERENCES school_classes(id),
    CONSTRAINT fk_student_mark_subject FOREIGN KEY (subject_id) REFERENCES subjects(id),
    CONSTRAINT fk_student_mark_term FOREIGN KEY (term_id) REFERENCES academic_terms(id),
    CONSTRAINT fk_student_mark_teacher FOREIGN KEY (teacher_username) REFERENCES app_users(username),
    INDEX idx_student_marks_class_term (class_id, term_id, submitted)
);

CREATE TABLE report_cards (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(32) NOT NULL,
    class_id BIGINT NOT NULL,
    term_id BIGINT NOT NULL,
    prepared_by VARCHAR(80) NOT NULL,
    prepared_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_report_card_student_term UNIQUE (student_id, term_id),
    CONSTRAINT fk_report_card_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_report_card_class FOREIGN KEY (class_id) REFERENCES school_classes(id),
    CONSTRAINT fk_report_card_term FOREIGN KEY (term_id) REFERENCES academic_terms(id),
    CONSTRAINT fk_report_card_preparer FOREIGN KEY (prepared_by) REFERENCES app_users(username)
);

CREATE TABLE fee_plans (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    grade VARCHAR(20) NOT NULL,
    class_name VARCHAR(30) NOT NULL DEFAULT '',
    monthly_amount DECIMAL(12,2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_fee_plan_grade_class UNIQUE (grade, class_name),
    CONSTRAINT chk_fee_plan_amount CHECK (monthly_amount >= 0),
    CONSTRAINT fk_fee_plan_creator FOREIGN KEY (created_by) REFERENCES app_users(username)
);

CREATE TABLE fee_charges (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(32) NOT NULL,
    billing_month DATE NOT NULL,
    amount_due DECIMAL(12,2) NOT NULL,
    due_date DATE NOT NULL,
    created_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_fee_charge_student_month UNIQUE (student_id, billing_month),
    CONSTRAINT chk_fee_charge_amount CHECK (amount_due >= 0),
    CONSTRAINT fk_fee_charge_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_fee_charge_creator FOREIGN KEY (created_by) REFERENCES app_users(username),
    INDEX idx_fee_charge_month (billing_month, due_date)
);

CREATE TABLE fee_payments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    charge_id BIGINT NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    payment_method VARCHAR(20) NOT NULL,
    reference VARCHAR(100) NULL,
    received_on DATE NOT NULL,
    recorded_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_fee_payment_amount CHECK (amount > 0),
    CONSTRAINT chk_fee_payment_method CHECK (payment_method IN ('Cash', 'Bank', 'Mobile money', 'Other')),
    CONSTRAINT fk_fee_payment_charge FOREIGN KEY (charge_id) REFERENCES fee_charges(id),
    CONSTRAINT fk_fee_payment_recorder FOREIGN KEY (recorded_by) REFERENCES app_users(username),
    INDEX idx_fee_payment_date (received_on)
);

CREATE TABLE finance_entries (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    entry_type VARCHAR(20) NOT NULL,
    category VARCHAR(80) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    entry_date DATE NOT NULL,
    payment_method VARCHAR(20) NOT NULL,
    reference VARCHAR(100) NULL,
    note VARCHAR(500) NULL,
    recorded_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_finance_entry_type CHECK (entry_type IN ('Income', 'Expense')),
    CONSTRAINT chk_finance_entry_amount CHECK (amount > 0),
    CONSTRAINT chk_finance_entry_method CHECK (payment_method IN ('Cash', 'Bank', 'Mobile money', 'Other')),
    CONSTRAINT fk_finance_entry_recorder FOREIGN KEY (recorded_by) REFERENCES app_users(username),
    INDEX idx_finance_entry_date_type (entry_date, entry_type)
);

CREATE TABLE payroll_payments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    staff_username VARCHAR(80) NOT NULL,
    pay_month DATE NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    paid_on DATE NOT NULL,
    payment_method VARCHAR(20) NOT NULL,
    reference VARCHAR(100) NULL,
    recorded_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_payroll_staff_month UNIQUE (staff_username, pay_month),
    CONSTRAINT chk_payroll_amount CHECK (amount > 0),
    CONSTRAINT chk_payroll_method CHECK (payment_method IN ('Cash', 'Bank', 'Mobile money', 'Other')),
    CONSTRAINT fk_payroll_staff FOREIGN KEY (staff_username) REFERENCES app_users(username),
    CONSTRAINT fk_payroll_recorder FOREIGN KEY (recorded_by) REFERENCES app_users(username),
    INDEX idx_payroll_month (pay_month)
);
