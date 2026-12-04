ALTER TABLE refresh_tokens
    DROP CONSTRAINT refresh_tokens_account_id_fkey;

ALTER TABLE refresh_tokens
        ADD CONSTRAINT refresh_tokens_account_id_fkey
            FOREIGN KEY (account_id) REFERENCES accounts(id) ON DELETE CASCADE;