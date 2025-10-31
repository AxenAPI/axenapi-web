package pro.axenix_innovation.axenapi.web.service.tracker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskLinkBuilder;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskTitleBuilder;

@Slf4j
@Component
@RequiredArgsConstructor
public class TaskTrackerToolServiceRegistry {

    private final List<TaskTrackerClient> clients;
    private final List<TaskLinkBuilder> linkBuilders;
    private final List<TaskTitleBuilder> titleBuilders;

    private final Map<TrackerType, TaskTrackerClient> clientRegistry = new EnumMap<>(TrackerType.class);
    private final Map<TrackerType, TaskLinkBuilder> linkBuilderRegistry = new EnumMap<>(TrackerType.class);
    private final Map<TrackerType, TaskTitleBuilder> titleBuilderRegistry = new EnumMap<>(TrackerType.class);

    @PostConstruct
    public void init() {
        // Регистрация клиентов
        for (TaskTrackerClient client : clients) {
            if (client != null) {
                TrackerType type = client.getSupportedType();
                if (type != null) {
                    clientRegistry.put(type, client);
                } else {
                    log.warn("Skipping client with null tracker type: {}", client.getClass().getName());
                }
            }
        }

        // Регистрация билдеров ссылок
        for (TaskLinkBuilder builder : linkBuilders) {
            if (builder != null) {
                TrackerType type = builder.getSupportedType();
                if (type != null) {
                    linkBuilderRegistry.put(type, builder);
                } else {
                    log.warn("Skipping link builder with null tracker type: {}", builder.getClass().getName());
                }
            }
        }

        // Регистрация билдеров заголовков
        for (TaskTitleBuilder builder : titleBuilders) {
            if (builder != null) {
                TrackerType type = builder.getSupportedType();
                if (type != null) {
                    titleBuilderRegistry.put(type, builder);
                } else {
                    log.warn("Skipping title builder with null tracker type: {}", builder.getClass().getName());
                }
            }
        }

        log.info("Registered tracker clients: {}", clientRegistry.keySet());
        log.info("Registered link builders: {}", linkBuilderRegistry.keySet());
        log.info("Registered title builders: {}", titleBuilderRegistry.keySet());
    }

    public TaskTrackerClient getClient(TrackerType type) {
        TaskTrackerClient client = clientRegistry.get(type);
        if (client == null) {
            throw new IllegalArgumentException("Unsupported tracker type: " + type);
        }
        return client;
    }

    public TaskLinkBuilder getLinkBuilder(TrackerType type) {
        TaskLinkBuilder builder = linkBuilderRegistry.get(type);
        if (builder == null) {
            throw new IllegalArgumentException("No link builder found for tracker type: " + type);
        }
        return builder;
    }

    public TaskTitleBuilder getTitleBuilder(TrackerType type) {
        TaskTitleBuilder builder = titleBuilderRegistry.get(type);
        if (builder == null) {
            throw new IllegalArgumentException("No title builder found for tracker type: " + type);
        }
        return builder;
    }
}