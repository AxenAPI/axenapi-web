package pro.axenix_innovation.axenapi.web.exception;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

@Getter
public class DocumentationOperationException extends RuntimeException {
    private final AppCodeMessageKey appCodeMessageKey;
    private final Object[] args;

    public DocumentationOperationException(AppCodeMessageKey appCodeMessageKey, String message, Throwable cause, Object... args) {
        super(message, cause);
        this.appCodeMessageKey = appCodeMessageKey;
        this.args = args;
    }

    public DocumentationOperationException(AppCodeMessageKey appCodeMessageKey, String message, Object... args) {
        super(message);
        this.appCodeMessageKey = appCodeMessageKey;
        this.args = args;
    }

    public DocumentationOperationException(AppCodeMessageKey appCodeMessageKey, Throwable cause, Object... args) {
        super(cause);
        this.appCodeMessageKey = appCodeMessageKey;
        this.args = args;
    }
}
