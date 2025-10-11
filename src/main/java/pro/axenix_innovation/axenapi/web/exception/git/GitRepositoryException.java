package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;

@Getter
public class GitRepositoryException extends RuntimeException {

    public GitRepositoryException(String message) {
        super(message);
    }

}
