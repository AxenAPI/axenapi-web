package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class MarkdownException extends RuntimeException {

    private final HttpStatus httpStatus;

    public MarkdownException(String message, HttpStatus httpStatus) {
        super(message);
        this.httpStatus = httpStatus;
    }

}
