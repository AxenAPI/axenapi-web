package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;

@Getter
public class GitCloneException extends RuntimeException {

    public GitCloneException(String message) {
        super(message);
    }

}
