package pro.axenix_innovation.axenapi.web.entity;

/**
 * Типы авторизации для трекеров задач
 */
public enum AuthType {
    /**
     * Basic Authentication (username + password/token)
     * Используется: KanbanBoard, Jira
     */
    BASIC_AUTH,
    
    /**
     * Bearer Token в заголовке Authorization
     * Используется: GitHub, Jira, Asana
     */
    BEARER_TOKEN,
    
    /**
     * Private Token в кастомном заголовке
     * Используется: GitLab
     */
    PRIVATE_TOKEN,
    
    /**
     * API Key + Token (обычно в URL параметрах)
     * Используется: Trello, KanBoard
     */
    API_KEY_TOKEN,
    
    /**
     * OAuth 2.0 (для будущего расширения)
     */
    OAUTH2
}
