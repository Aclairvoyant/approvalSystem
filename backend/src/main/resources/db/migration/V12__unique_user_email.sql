-- Resolve duplicate nonempty addresses before running; see README.
UPDATE users SET email = NULL WHERE TRIM(email) = '';
ALTER TABLE users ADD UNIQUE KEY uk_users_email (email);
