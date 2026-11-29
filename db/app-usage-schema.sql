-- Sovelluksen käyttöpäivät (AppUsageDay-entiteetti, paketti darkmode.demo.activity).
-- Sovellus käyttää ddl-auto=validate, joten taulu pitää luoda tästä tiedostosta.
-- Aja vasta, kun users-taulu on olemassa:
--   psql -U mealplanner -d mealplanner -h localhost -f db/app-usage-schema.sql
CREATE TABLE IF NOT EXISTS app_usage_days (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    activity_date DATE NOT NULL,
    UNIQUE (user_id, activity_date)
);
