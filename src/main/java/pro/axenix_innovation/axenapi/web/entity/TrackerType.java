package pro.axenix_innovation.axenapi.web.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Типы поддерживаемых трекеров задач
 */
@Getter
@RequiredArgsConstructor
public enum TrackerType {
    KANBOARD("KanBoard", "https://github.com/kanboard/kanboard"),
    JIRA("Jira", "https://www.atlassian.com/software/jira"),
    GITHUB("GitHub Issues", "https://github.com"),
    GITLAB("GitLab Issues", "https://gitlab.com"),
    TRELLO("Trello", "https://trello.com"),
    ASANA("Asana", "https://asana.com"),
    YANDEX_TRACKER("Яндекс.Трекер", "https://tracker.yandex.ru"),
    TASKCAFE("TaskCafe", "https://github.com/JordanKnott/taskcafe");

    private final String displayName;
    private final String url;
}
