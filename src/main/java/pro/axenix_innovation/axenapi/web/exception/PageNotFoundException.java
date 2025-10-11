package pro.axenix_innovation.axenapi.web.exception;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.util.Map;

public class PageNotFoundException extends AxenApiException {
    public PageNotFoundException(AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
    }

    public PageNotFoundException(AppCodeMessageKey appCodeMessageKey, Map<String, String> args) {
        super(appCodeMessageKey, args);
    }

}