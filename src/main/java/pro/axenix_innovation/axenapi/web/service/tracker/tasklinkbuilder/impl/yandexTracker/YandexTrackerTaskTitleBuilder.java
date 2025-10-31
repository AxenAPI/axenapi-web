package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.impl.yandexTracker;

import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskTitleBuilder;

@Component
public class YandexTrackerTaskTitleBuilder implements TaskTitleBuilder {

    @Override
    public TrackerType getSupportedType() {
        return TrackerType.YANDEX_TRACKER;
    }

    @Override
    public String buildTitle(String taskId, String title) {
        if (taskId == null || taskId.isBlank()) {
            return title != null ? title : "Без названия";
        }
        // Формат: "AXENAPI-123: Название задачи"
        return taskId + ": " + (title != null ? title : "");
    }
}