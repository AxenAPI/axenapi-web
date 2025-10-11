package pro.axenix_innovation.axenapi.web.exception.git;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;

import java.util.Map;

public class BranchNotFoundException extends NotFoundException {

    public BranchNotFoundException(String branchName) {
        super(AppCodeMessageKey.BRANCH_ERROR_NOT_FOUND, Map.of("0", branchName));
    }
}
