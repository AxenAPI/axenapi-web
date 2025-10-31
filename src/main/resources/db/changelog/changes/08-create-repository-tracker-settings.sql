-- Создание таблицы для хранения настроек интеграции репозитория с трекером задач
CREATE TABLE IF NOT EXISTS repository_tracker_settings (
    id UUID DEFAULT RANDOM_UUID() PRIMARY KEY,
    repository_id VARCHAR(255) NOT NULL,
    tracker_type VARCHAR(50) NOT NULL,
    base_url VARCHAR(255) NOT NULL,
    auth_config TEXT NOT NULL,
    project_id VARCHAR(50) NOT NULL,
    project_name VARCHAR(255),
    is_active BOOLEAN DEFAULT true,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_repository_tracker_repo 
        FOREIGN KEY (repository_id) 
        REFERENCES gitrepo(id) 
        ON DELETE CASCADE,
    CONSTRAINT unique_repository_tracker 
        UNIQUE (repository_id)
);

-- Индекс для быстрого поиска по repository_id
CREATE INDEX IF NOT EXISTS idx_repository_tracker_repo_id 
    ON repository_tracker_settings(repository_id);

-- Индекс для быстрого поиска по типу трекера
CREATE INDEX IF NOT EXISTS idx_repository_tracker_type 
    ON repository_tracker_settings(tracker_type);

-- Комментарии к таблице и колонкам
COMMENT ON TABLE repository_tracker_settings IS 'Настройки интеграции репозитория документации с трекером задач';
COMMENT ON COLUMN repository_tracker_settings.id IS 'Уникальный идентификатор записи';
COMMENT ON COLUMN repository_tracker_settings.repository_id IS 'ID репозитория документации (внешний ключ на gitrepo)';
COMMENT ON COLUMN repository_tracker_settings.tracker_type IS 'Тип трекера (KANBANBOARD, JIRA, GITHUB, GITLAB, TRELLO, ASANA)';
COMMENT ON COLUMN repository_tracker_settings.base_url IS 'Базовый URL трекера';
COMMENT ON COLUMN repository_tracker_settings.auth_config IS 'JSON конфигурация авторизации (зависит от типа трекера)';
COMMENT ON COLUMN repository_tracker_settings.project_id IS 'ID проекта в трекере';
COMMENT ON COLUMN repository_tracker_settings.project_name IS 'Название проекта в трекере';
COMMENT ON COLUMN repository_tracker_settings.is_active IS 'Активна ли интеграция';
COMMENT ON COLUMN repository_tracker_settings.created_at IS 'Дата создания настройки';
COMMENT ON COLUMN repository_tracker_settings.updated_at IS 'Дата последнего обновления';
