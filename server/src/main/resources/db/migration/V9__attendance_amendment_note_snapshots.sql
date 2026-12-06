-- Preserve attendance notes as well as codes when a saved register entry is amended.
ALTER TABLE england_attendance_amendments
    ADD COLUMN previous_note VARCHAR(200) NULL AFTER new_code,
    ADD COLUMN new_note VARCHAR(200) NULL AFTER previous_note;
