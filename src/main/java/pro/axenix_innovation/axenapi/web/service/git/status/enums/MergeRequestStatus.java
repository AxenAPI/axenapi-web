package pro.axenix_innovation.axenapi.web.service.git.status.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum MergeRequestStatus {

    PENDING_PUBLISH("Ожидает публикации"),

    REJECTED("Отклонено"),

    PUBLISHED("Опубликовано"),

    CONFLICTED("Конфликт");

    private final String description;
}
