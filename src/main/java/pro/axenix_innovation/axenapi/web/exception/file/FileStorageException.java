package pro.axenix_innovation.axenapi.web.exception.file;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;

@Getter
public class FileStorageException extends AxenApiException {

    private final String message;

    public FileStorageException(AppCodeMessageKey appCodeMessageKey, String message) {
        super(appCodeMessageKey);
        this.message = message;
    }

}
