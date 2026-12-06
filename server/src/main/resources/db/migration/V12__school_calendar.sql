-- Configurable school-day schedule for England AM/PM attendance sessions.
CREATE TABLE school_calendar_settings (
    id TINYINT NOT NULL PRIMARY KEY,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    weekdays VARCHAR(20) NOT NULL,
    updated_by VARCHAR(80) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT chk_school_calendar_singleton CHECK (id = 1),
    CONSTRAINT chk_school_calendar_dates CHECK (start_date <= end_date),
    CONSTRAINT fk_school_calendar_actor FOREIGN KEY (updated_by) REFERENCES app_users(username)
);

CREATE TABLE school_calendar_overrides (
    calendar_date DATE NOT NULL PRIMARY KEY,
    am_expected BOOLEAN NOT NULL,
    pm_expected BOOLEAN NOT NULL,
    reason VARCHAR(500) NULL,
    updated_by VARCHAR(80) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_school_calendar_override_actor FOREIGN KEY (updated_by) REFERENCES app_users(username),
    INDEX idx_school_calendar_override_date (calendar_date)
);

-- Preserve the full before/after calendar configuration for every schedule change.
CREATE TABLE school_calendar_changes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    change_reason VARCHAR(500) NOT NULL,
    previous_config JSON NULL,
    new_config JSON NOT NULL,
    changed_by VARCHAR(80) NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_school_calendar_change_actor FOREIGN KEY (changed_by) REFERENCES app_users(username),
    INDEX idx_school_calendar_change_time (changed_at)
);
