package pro.axenix_innovation.axenapi.web.exception.downloadFile;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;

@Getter
public class DownloadFileException extends AxenApiException {

    private final String fileId;
    private final String message;

    public DownloadFileException(String fileId, String message, AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
        this.fileId = fileId;
        this.message = message;
    }

}
