ALTER TABLE doctors
    ADD COLUMN biography VARCHAR(4000) NOT NULL DEFAULT 'Профиль ожидает заполнения администратором перед публикацией.',
    ADD COLUMN photo_url VARCHAR(508) NOT NULL DEFAULT 'https://example.invalid/unpublished-profile.jpg',
    ADD COLUMN public_email VARCHAR(255) NOT NULL DEFAULT 'unpublished@example.invalid',
    ADD COLUMN public_phone VARCHAR(16) NOT NULL DEFAULT '+10000000000',
    ADD COLUMN office_address VARCHAR(300) NOT NULL DEFAULT 'Адрес будет опубликован после проверки профиля.',
    ADD COLUMN experience_years INTEGER NOT NULL DEFAULT 0 CHECK (experience_years >= 0),
    ADD COLUMN services_json TEXT NOT NULL DEFAULT '[]',
    ADD COLUMN credentials_json TEXT NOT NULL DEFAULT '[]',
    ADD COLUMN is_published BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE doctors
    ADD CONSTRAINT ck_doctors_biography_length CHECK (char_length(biography) BETWEEN 40 AND 4000),
    ADD CONSTRAINT ck_doctors_photo_https CHECK (photo_url LIKE 'https://%'),
    ADD CONSTRAINT ck_doctors_public_phone CHECK (public_phone ~ '^\+[1-9][0-9]{1,14}$');

ALTER TABLE doctors
    ALTER COLUMN biography DROP DEFAULT,
    ALTER COLUMN photo_url DROP DEFAULT,
    ALTER COLUMN public_email DROP DEFAULT,
    ALTER COLUMN public_phone DROP DEFAULT,
    ALTER COLUMN office_address DROP DEFAULT,
    ALTER COLUMN is_published SET DEFAULT TRUE;
