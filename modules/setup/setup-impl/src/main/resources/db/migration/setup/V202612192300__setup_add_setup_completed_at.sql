-- Setup context: when the first admin was created. Once set, the setup page is closed for good (CORE-START-5).
ALTER TABLE setup.installation
    ADD COLUMN setup_completed_at TIMESTAMPTZ;
