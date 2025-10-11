package pro.axenix_innovation.axenapi.web.exception;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.util.Map;

public class NotFoundException extends AxenApiException {

    public NotFoundException(AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
    }

    public NotFoundException(AppCodeMessageKey appCodeMessageKey, Map<String, String> args) {
        super(appCodeMessageKey, args);
    }

    public NotFoundException(AppCodeMessageKey appCodeMessageKey, String message) {
        super(appCodeMessageKey, message);
    }
}
