package pro.axenix_innovation.axenapi.web.service.git.status.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum DocumentationStatus {

    ACTUAL("Актуально"),

    OUTDATED("Устарело");

    private final String description;
}
