package pro.axenix_innovation.axenapi.web.exception;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.util.Map;

public class PageConflictException extends AxenApiException {
    public PageConflictException(AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
    }

    public PageConflictException(AppCodeMessageKey appCodeMessageKey, Map<String, String> args) {
        super(appCodeMessageKey, args);
    }
}