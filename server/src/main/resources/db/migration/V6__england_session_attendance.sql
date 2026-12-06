-- England registers are recorded separately for each school session.
-- Existing prototype attendance_records are intentionally left unchanged.
CREATE TABLE england_attendance_sessions (
    student_id VARCHAR(32) NOT NULL,
    attendance_date DATE NOT NULL,
    session_code VARCHAR(2) NOT NULL,
    code VARCHAR(2) NOT NULL,
    note VARCHAR(200) NULL,
    marked_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(80) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (student_id, attendance_date, session_code),
    CONSTRAINT chk_england_session CHECK (session_code IN ('AM', 'PM')),
    CONSTRAINT chk_england_attendance_code CHECK (code IN (
        '/', '\\', 'L', 'K', 'V', 'P', 'W', 'B',
        'C1', 'M', 'J1', 'S', 'X', 'C2', 'D', 'C',
        'T', 'R', 'I', 'E', 'Q', 'Y1', 'Y2', 'Y3', 'Y4', 'Y5', 'Y6', 'Y7',
        'G', 'N', 'O', 'U', 'Z', '#'
    )),
    CONSTRAINT fk_england_attendance_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_england_attendance_marked_by FOREIGN KEY (marked_by) REFERENCES app_users(username),
    CONSTRAINT fk_england_attendance_updated_by FOREIGN KEY (updated_by) REFERENCES app_users(username),
    INDEX idx_england_attendance_date_code (attendance_date, session_code, code)
);

-- Preserve an amendment trail: original mark, replacement, reason, time, and person.
CREATE TABLE england_attendance_amendments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(32) NOT NULL,
    attendance_date DATE NOT NULL,
    session_code VARCHAR(2) NOT NULL,
    previous_code VARCHAR(2) NOT NULL,
    new_code VARCHAR(2) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_by VARCHAR(80) NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_england_amendment_session FOREIGN KEY (student_id, attendance_date, session_code)
        REFERENCES england_attendance_sessions(student_id, attendance_date, session_code),
    CONSTRAINT fk_england_amendment_actor FOREIGN KEY (changed_by) REFERENCES app_users(username),
    INDEX idx_england_amendment_session (student_id, attendance_date, session_code, changed_at)
);
