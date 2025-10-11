package pro.axenix_innovation.axenapi.web.exception.docs;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

@Getter
public class DocsGenerationException extends RuntimeException {

    private final AppCodeMessageKey appCodeMessageKey;

    public DocsGenerationException(AppCodeMessageKey appCodeMessageKey, String message) {
        super(message);
        this.appCodeMessageKey = appCodeMessageKey;
    }
}
