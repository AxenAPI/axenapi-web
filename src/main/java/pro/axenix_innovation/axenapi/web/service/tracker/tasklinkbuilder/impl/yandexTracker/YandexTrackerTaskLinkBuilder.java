package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.impl.yandexTracker;

import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskLinkBuilder;

@Component
public class YandexTrackerTaskLinkBuilder implements TaskLinkBuilder {

    @Override
    public TrackerType getSupportedType() {
        return TrackerType.YANDEX_TRACKER;
    }

    @Override
    public String buildLink(String baseUrl, String projectId, String taskId) {
        // В Яндекс.Трекере правильный формат ссылки: https://tracker.yandex.ru/{очередь}-{номер_задачи}
        // projectId должен содержать ключ очереди (например, "AXENAPI")
        // taskId содержит идентификатор задачи (может быть в формате "575" или "AXENAPI-575")

        if (taskId == null || taskId.isBlank()) {
            throw new IllegalArgumentException("Task ID is required for Yandex Tracker link");
        }

        // Для формирования URL веб-интерфейса используем https://tracker.yandex.ru, а не API URL
        String webInterfaceUrl = "https://tracker.yandex.ru";

        // Если taskId уже содержит ключ проекта (в формате PROJECT-123), используем его как есть
        if (taskId.contains("-") && !taskId.startsWith("-") && !taskId.endsWith("-")) {
            return webInterfaceUrl + "/" + taskId;
        } else {
            // taskId содержит только номер задачи, объединяем с projectId (ключом очереди)
            if (projectId == null || projectId.isBlank()) {
                throw new IllegalArgumentException("Project ID (queue key) is required for Yandex Tracker link when task ID doesn't contain queue key");
            }
            return webInterfaceUrl + "/" + projectId + "-" + taskId;
        }
    }
}