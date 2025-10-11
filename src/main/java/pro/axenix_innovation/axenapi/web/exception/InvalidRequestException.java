package pro.axenix_innovation.axenapi.web.exception;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.util.Map;

public class InvalidRequestException extends AxenApiException {

    public InvalidRequestException(AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
    }
    public InvalidRequestException(AppCodeMessageKey appCodeMessageKey, Map<String, String> args) {
        super(appCodeMessageKey, args);
    }
}