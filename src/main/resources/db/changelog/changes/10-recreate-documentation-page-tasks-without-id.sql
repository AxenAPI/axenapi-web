DROP TABLE IF EXISTS documentation_page_tasks;

CREATE TABLE documentation_page_tasks (
    page_id   VARCHAR(36) NOT NULL,
    task_id   VARCHAR(36) NOT NULL,
    PRIMARY KEY (page_id, task_id),
    CONSTRAINT fk_doc_page_tasks_task
        FOREIGN KEY (task_id)
        REFERENCES tasks(id)
        ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_doc_page_tasks_task_id ON documentation_page_tasks(task_id);
