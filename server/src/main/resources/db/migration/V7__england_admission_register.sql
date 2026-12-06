-- England-specific admission details are separated from general student records.
-- Access to these tables is limited to ADMIN and REGISTRAR in the API.
CREATE TABLE student_admission_details (
    student_id VARCHAR(32) NOT NULL PRIMARY KEY,
    known_as VARCHAR(100) NULL,
    sex VARCHAR(20) NOT NULL,
    date_of_birth DATE NOT NULL,
    admission_date DATE NOT NULL,
    previous_school_name VARCHAR(160) NULL,
    previous_school_address VARCHAR(255) NULL,
    updated_by VARCHAR(80) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_admission_details_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_admission_details_actor FOREIGN KEY (updated_by) REFERENCES app_users(username),
    INDEX idx_admission_date (admission_date)
);

CREATE TABLE student_parent_contacts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(32) NOT NULL,
    full_name VARCHAR(160) NOT NULL,
    relationship_to_pupil VARCHAR(40) NULL,
    address VARCHAR(255) NOT NULL,
    telephone VARCHAR(30) NULL,
    emergency_telephone VARCHAR(30) NULL,
    normally_lives_with BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_parent_contact_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    INDEX idx_parent_contacts_student (student_id)
);

CREATE TABLE admission_register_amendments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(32) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_by VARCHAR(80) NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_admission_amendment_student FOREIGN KEY (student_id) REFERENCES students(student_id),
    CONSTRAINT fk_admission_amendment_actor FOREIGN KEY (changed_by) REFERENCES app_users(username),
    INDEX idx_admission_amendments_student_time (student_id, changed_at)
);
