ALTER TABLE students DROP CHECK chk_students_status;
ALTER TABLE students ADD CONSTRAINT chk_students_status
    CHECK (status IN ('Enrolled', 'Needs review', 'Withdrawn'));

CREATE TABLE attendance_records (
    student_id VARCHAR(32) NOT NULL,
    attendance_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    marked_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (student_id, attendance_date),
    CONSTRAINT chk_attendance_status CHECK (status IN ('Present', 'Absent', 'Late', 'Excused')),
    CONSTRAINT fk_attendance_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_attendance_staff FOREIGN KEY (marked_by) REFERENCES app_users(username),
    INDEX idx_attendance_date_status (attendance_date, status)
);
