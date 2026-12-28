-- Sign-in without a second step (D-75): with factoryhub.iam.policy.second-factor-enabled=false the password step
-- returns a NONE challenge that the web app exchanges for a session without a code.
ALTER TABLE iam.sign_in_challenge DROP CONSTRAINT sign_in_challenge_kind_check;
ALTER TABLE iam.sign_in_challenge
    ADD CONSTRAINT sign_in_challenge_kind_check CHECK (kind IN ('OTP', 'TOTP', 'TOTP_ENROLMENT', 'NONE'));
