package pro.axenix_innovation.axenapi.web.exception.downloadFile;

import lombok.Getter;

@Getter
public class FileNotFoundException extends RuntimeException {

    private final String fileId;

    public FileNotFoundException(String fileId, String message) {
        super(message);
        this.fileId = fileId;
    }
}
