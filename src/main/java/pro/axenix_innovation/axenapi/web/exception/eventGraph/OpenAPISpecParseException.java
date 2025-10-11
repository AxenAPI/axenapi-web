package pro.axenix_innovation.axenapi.web.exception.eventGraph;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;

@Getter
public class OpenAPISpecParseException extends AxenApiException {

    private String fileName;
    private EventGraphDTO eventGraphDTO;
    private String message;

    public OpenAPISpecParseException(String message, AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
        this.message = message;
    }

    public OpenAPISpecParseException(String message, EventGraphDTO eventGraphDTO, String fileName, AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
        this.eventGraphDTO = eventGraphDTO;
        this.message = message;
        this.fileName = fileName;
    }
}
