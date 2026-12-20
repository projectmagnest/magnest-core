-- Setup context: a value derived from the server's secret key (HKDF, purpose "setup.key-check"). It reveals nothing
-- about the key, but lets the server notice on start that the key file is missing or belongs to another database
-- (CORE-START-1). Empty for installations recorded before it existed; filled on their next start.
ALTER TABLE setup.installation
    ADD COLUMN secret_key_check BYTEA;
