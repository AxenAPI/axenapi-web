package pro.axenix_innovation.axenapi.web.exception.git;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;

import java.util.Map;

public class BranchAlreadyExistsException extends BadRequestException {

    public BranchAlreadyExistsException(String branchName) {
        super(AppCodeMessageKey.BRANCH_ERROR_ALREADY_EXISTS, Map.of("0", branchName));
    }
}
