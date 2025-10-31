package pro.axenix_innovation.axenapi.web.exception.git;

import pro.axenix_innovation.axenapi.web.exception.AxenApiException;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

public class GitMergeConflictException extends AxenApiException {
    public GitMergeConflictException(AppCodeMessageKey appCodeMessageKey, String branchName) {
        super(appCodeMessageKey, branchName);
    }
}
