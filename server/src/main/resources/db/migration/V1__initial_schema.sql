CREATE TABLE app_users (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(80) NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_app_users_role CHECK (role IN ('ADMIN', 'REGISTRAR', 'VIEWER'))
);

CREATE TABLE students (
    student_id VARCHAR(32) NOT NULL PRIMARY KEY,
    student_name VARCHAR(100) NOT NULL,
    gender VARCHAR(20) NULL,
    address VARCHAR(255) NULL,
    telephone VARCHAR(30) NULL,
    email VARCHAR(160) NULL,
    grade VARCHAR(20) NOT NULL,
    class_name VARCHAR(30) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'Enrolled',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT chk_students_status CHECK (status IN ('Enrolled', 'Needs review')),
    INDEX idx_students_name (student_name),
    INDEX idx_students_grade_status (grade, status)
);

CREATE TABLE audit_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    actor_username VARCHAR(80) NOT NULL,
    action VARCHAR(40) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id VARCHAR(80) NULL,
    occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_events_time (occurred_at),
    INDEX idx_audit_events_actor (actor_username, occurred_at)
);
