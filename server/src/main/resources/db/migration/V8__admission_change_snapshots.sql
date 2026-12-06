-- Keep the exact before/after values when a restricted admission-register record changes.
CREATE TABLE admission_register_amendment_values (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    amendment_id BIGINT NOT NULL,
    field_name VARCHAR(160) NOT NULL,
    previous_value LONGTEXT NULL,
    new_value LONGTEXT NULL,
    CONSTRAINT fk_admission_amendment_value FOREIGN KEY (amendment_id)
        REFERENCES admission_register_amendments(id) ON DELETE CASCADE,
    INDEX idx_admission_amendment_value (amendment_id, field_name)
);
