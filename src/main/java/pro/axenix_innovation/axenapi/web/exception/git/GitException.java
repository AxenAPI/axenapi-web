package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;

@Getter
public class GitException extends AxenApiException {

    private final String message;
    private final HttpStatus httpStatus;

    public GitException(String message, AppCodeMessageKey appCodeMessageKey, HttpStatus httpStatus) {
        super(appCodeMessageKey);
        this.message = message;
        this.httpStatus = httpStatus;
    }

}
