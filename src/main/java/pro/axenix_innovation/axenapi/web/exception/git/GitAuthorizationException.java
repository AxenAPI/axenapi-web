package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;

@Getter
public class GitAuthorizationException extends AxenApiException {

    private final String message;

    public GitAuthorizationException(String message, AppCodeMessageKey appCodeMessageKey) {
        super(appCodeMessageKey);
        this.message = message;
    }

}
