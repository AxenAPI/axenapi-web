package pro.axenix_innovation.axenapi.web.exception.git;

public class CloneBranchNotFoundException extends RuntimeException {

    public CloneBranchNotFoundException(String message) {
        super(message);
    }
}
