package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;

import java.util.Map;

@Getter
public class RepositoryNotFoundException extends NotFoundException {

    private int code;
    private String messageKey;

    public RepositoryNotFoundException() {
        super(AppCodeMessageKey.REPOSITORY_NOT_FOUND, Map.of());
    }

    public RepositoryNotFoundException(
            AppCodeMessageKey appCodeMessageKey,
            Map<String, String> args,
            int code,
            String messageKey
    ) {
        super(appCodeMessageKey, args);
        this.code = code;
        this.messageKey = messageKey;
    }
}
