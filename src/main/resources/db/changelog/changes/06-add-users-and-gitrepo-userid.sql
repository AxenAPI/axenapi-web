create table if not exists users
(
    id    varchar(255) default RANDOM_UUID() primary key,
    email varchar(255) not null unique
);

-- insert fixed anonim user
MERGE INTO users (id, email)
KEY (id)
VALUES ('30de749c-10b8-4be0-a077-5eb486197a29', 'anonim@anonim');

ALTER TABLE IF EXISTS gitrepo ADD COLUMN IF NOT EXISTS userId VARCHAR(255);

ALTER TABLE IF EXISTS gitrepo ADD CONSTRAINT IF NOT EXISTS fk_gitrepo_user
    FOREIGN KEY (userId) REFERENCES users(id);
