-- One row per submitted contract form.
CREATE TABLE submission (
    id                       UUID          PRIMARY KEY,
    created_at               TIMESTAMP(6)  WITH TIME ZONE NOT NULL,
    -- The username of who entered it (accountability).
    submitted_by             VARCHAR(100)  NOT NULL,
    -- The form as submitted, after the app's text clean-up (spacing, invisible characters).
    full_name                VARCHAR(200)  NOT NULL,
    street_address           VARCHAR(200)  NOT NULL,
    postal_code              VARCHAR(200)  NOT NULL,
    city_area                VARCHAR(200)  NOT NULL,
    supply_number            VARCHAR(200)  NOT NULL,
    -- The supply number reduced to its 11 digits: what duplicate checks look up.
    supply_number_normalized CHAR(11)      NOT NULL,
    -- What the model proposed; all null when the form was filled in by hand.
    extracted_full_name      VARCHAR(200),
    extracted_street_address VARCHAR(200),
    extracted_postal_code    VARCHAR(200),
    extracted_city_area      VARCHAR(200),
    extracted_supply_number  VARCHAR(200),
    -- The fields the user changed from the proposal, comma-separated (FULL_NAME,CITY_AREA); empty if none.
    corrected_fields         VARCHAR(100)  NOT NULL,
    -- The user was warned that the form repeats an earlier submission and submitted it anyway.
    confirmed_duplicate      BOOLEAN       NOT NULL,
    confirmed_duplicate_of   UUID
);

-- Duplicate checks: the submissions for one supply, newest first.
CREATE INDEX submission_supply_number_idx ON submission (supply_number_normalized, created_at DESC);
-- The submissions view: newest first.
CREATE INDEX submission_created_at_idx ON submission (created_at DESC);
