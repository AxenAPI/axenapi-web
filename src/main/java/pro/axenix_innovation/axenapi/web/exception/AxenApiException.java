package pro.axenix_innovation.axenapi.web.exception;

import lombok.Getter;
import lombok.Setter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.util.HashMap;
import java.util.Map;

@Getter
@Setter
public class AxenApiException extends RuntimeException {
    private final AppCodeMessageKey appCodeMessageKey;
    private Map<String, String> args = new HashMap<>();
    private String message;

    protected AxenApiException(AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey.getMessageKey());
        this.appCodeMessageKey = appCodeMessageKey;
    }

    protected AxenApiException(AppCodeMessageKey appCodeMessageKey, Map<String, String> args) {
        super(appCodeMessageKey.getMessageKey());
        this.appCodeMessageKey = appCodeMessageKey;
        this.args = args != null ? args : new HashMap<>();
    }

    protected AxenApiException(AppCodeMessageKey appCodeMessageKey, String message) {
        super(appCodeMessageKey.getMessageKey());
        this.appCodeMessageKey = appCodeMessageKey;
        this.message = message;
    }
}
