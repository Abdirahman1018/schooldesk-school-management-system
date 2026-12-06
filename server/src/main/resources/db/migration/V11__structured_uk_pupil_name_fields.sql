-- Structured pupil identity fields needed for England data workflows.
-- Existing rows remain nullable until an authorised school user reviews them.
ALTER TABLE student_admission_details
    ADD COLUMN legal_forename VARCHAR(100) NULL AFTER known_as,
    ADD COLUMN middle_names VARCHAR(160) NULL AFTER legal_forename,
    ADD COLUMN legal_surname VARCHAR(100) NULL AFTER middle_names,
    ADD COLUMN preferred_surname VARCHAR(100) NULL AFTER legal_surname,
    ADD COLUMN former_surname VARCHAR(100) NULL AFTER preferred_surname,
    ADD COLUMN upn VARCHAR(13) NULL AFTER former_surname,
    ADD COLUMN home_postcode VARCHAR(10) NULL AFTER previous_school_address,
    ADD UNIQUE INDEX uq_admission_details_upn (upn);
