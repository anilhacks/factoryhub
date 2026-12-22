-- Customer and vendor admins add users to their own company (ST-01.4): new link purpose.

ALTER TABLE iam.registration_link DROP CONSTRAINT registration_link_purpose_check;
ALTER TABLE iam.registration_link
    ADD CONSTRAINT registration_link_purpose_check
        CHECK (purpose IN ('SELF_REGISTRATION', 'INVITATION', 'STAFF_INVITATION', 'TEAM_INVITATION', 'PASSWORD_RESET'));
