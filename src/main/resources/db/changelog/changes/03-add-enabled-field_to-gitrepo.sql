ALTER TABLE IF EXISTS gitrepo ADD COLUMN IF NOT EXISTS enabled boolean not null default false;

delete from gitrepo where token = 'glpat-YyqWE7SsSdkise7Z5kzo';