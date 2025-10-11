package pro.axenix_innovation.axenapi.web.exception.git;

import lombok.Getter;

@Getter
public class CloneRepositoryNotFoundException extends RuntimeException {

    public CloneRepositoryNotFoundException(String message) {
        super(message);
    }

}
