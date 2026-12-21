-- Setup context: the public half of the server's identity key pair (Ed25519, raw 32 bytes). Apps and extensions use
-- it to recognize the server at any address (EXT-CONN-4); the private half is kept in the data folder only. The
-- server refuses to start when the key file is missing or does not fit this value. Empty for installations recorded
-- before it existed; filled on their next start.
ALTER TABLE setup.installation
    ADD COLUMN identity_public_key BYTEA;
