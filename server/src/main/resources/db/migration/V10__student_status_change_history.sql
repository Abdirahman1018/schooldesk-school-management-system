-- Preserve each student status transition with a staff member, reason, and time.
CREATE TABLE student_status_changes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(32) NOT NULL,
    previous_status VARCHAR(20) NULL,
    new_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_by VARCHAR(80) NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_student_status_change_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_student_status_change_actor FOREIGN KEY (changed_by) REFERENCES app_users(username),
    INDEX idx_student_status_change_time (student_id, changed_at)
);
