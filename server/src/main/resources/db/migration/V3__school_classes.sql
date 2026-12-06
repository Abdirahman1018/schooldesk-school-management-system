CREATE TABLE school_classes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    grade VARCHAR(20) NOT NULL,
    class_name VARCHAR(30) NOT NULL,
    room VARCHAR(40) NULL,
    capacity SMALLINT UNSIGNED NOT NULL DEFAULT 40,
    homeroom_teacher VARCHAR(120) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_school_class_grade_name UNIQUE (grade, class_name),
    CONSTRAINT chk_school_class_capacity CHECK (capacity BETWEEN 1 AND 500)
);

INSERT INTO school_classes (grade, class_name)
SELECT DISTINCT grade, TRIM(class_name)
FROM students
WHERE class_name IS NOT NULL AND TRIM(class_name) <> '';

UPDATE students SET class_name = NULL WHERE TRIM(class_name) = '';

ALTER TABLE students
    ADD CONSTRAINT fk_students_school_class
    FOREIGN KEY (grade, class_name)
    REFERENCES school_classes (grade, class_name)
    ON UPDATE CASCADE;
