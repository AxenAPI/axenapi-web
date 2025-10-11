package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;

@Getter
public class GitRebaseException extends RuntimeException {

    public GitRebaseException(String message) {
        super(message);
    }

}
