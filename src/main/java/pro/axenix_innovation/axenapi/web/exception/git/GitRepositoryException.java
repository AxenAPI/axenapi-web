package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;

@Getter
public class GitRepositoryException extends RuntimeException {

    public GitRepositoryException(String message) {
        super(message != null && !message.isBlank() ? message : "Git repository operation failed");
    }

    public GitRepositoryException(String message, Throwable cause) {
        super(message != null && !message.isBlank() ? message : (cause != null && cause.getMessage() != null ? cause.getMessage() : "Git repository operation failed"), cause);
    }
}
