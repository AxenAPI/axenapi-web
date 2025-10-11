package pro.axenix_innovation.axenapi.web.exception.docs;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.model.GenerateSpecPost200Response;

@Getter
public class SpecGenerationException extends RuntimeException {

    private final GenerateSpecPost200Response response;

    public SpecGenerationException(GenerateSpecPost200Response response) {
        this.response = response;
    }

}
