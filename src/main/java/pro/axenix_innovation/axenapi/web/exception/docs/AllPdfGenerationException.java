package pro.axenix_innovation.axenapi.web.exception.docs;

import lombok.Getter;

@Getter
public class AllPdfGenerationException extends RuntimeException {

    public AllPdfGenerationException(String message) {
        super(message);
    }

}
