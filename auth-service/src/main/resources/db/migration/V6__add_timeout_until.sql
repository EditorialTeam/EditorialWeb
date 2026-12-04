ALTER TABLE email_verifications
    ADD COLUMN timeout_until TIMESTAMP WITH TIME ZONE;
