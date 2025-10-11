package pro.axenix_innovation.axenapi.web.exception.file;

import lombok.Getter;

@Getter
public class FileException extends RuntimeException {

    public FileException(String message) {
        super(message);
    }

}
