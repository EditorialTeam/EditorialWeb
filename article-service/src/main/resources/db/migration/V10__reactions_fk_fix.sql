ALTER TABLE comments
    DROP CONSTRAINT reactions_article_id_fkey;

ALTER TABLE reactions
    ADD CONSTRAINT reactions_article_id_fkey
        FOREIGN KEY (article_id)
            REFERENCES articles(id)
            ON DELETE CASCADE;