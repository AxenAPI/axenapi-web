package pro.axenix_innovation.axenapi.web.exception;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.util.Map;

public class BadRequestException extends AxenApiException {

    public BadRequestException(AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
    }

    public BadRequestException(AppCodeMessageKey appCodeMessageKey, Map<String, String> args) {
        super(appCodeMessageKey, args);
    }
}
