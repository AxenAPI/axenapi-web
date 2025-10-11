package pro.axenix_innovation.axenapi.web.exception.eventGraph;

import lombok.Getter;

@Getter
public class CalculatePathException extends RuntimeException {

    public CalculatePathException(String message) {
        super(message);
    }
}
