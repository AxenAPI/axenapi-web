package pro.axenix_innovation.axenapi.web.service.tracker;

import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskLinkBuilder;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskTitleBuilder;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class TaskBuilderRegistry {

    private final Map<TrackerType, TaskLinkBuilder> linkBuilders = new EnumMap<>(TrackerType.class);
    private final Map<TrackerType, TaskTitleBuilder> titleBuilders = new EnumMap<>(TrackerType.class);

    public TaskBuilderRegistry(
            List<TaskLinkBuilder> linkBuilderList,
            List<TaskTitleBuilder> titleBuilderList) {

        for (TaskLinkBuilder builder : linkBuilderList) {
            linkBuilders.put(builder.getSupportedType(), builder);
        }
        for (TaskTitleBuilder builder : titleBuilderList) {
            titleBuilders.put(builder.getSupportedType(), builder);
        }
    }

    public TaskLinkBuilder getLinkBuilder(TrackerType type) {
        return linkBuilders.get(type);
    }

    public TaskTitleBuilder getTitleBuilder(TrackerType type) {
        return titleBuilders.get(type);
    }
}