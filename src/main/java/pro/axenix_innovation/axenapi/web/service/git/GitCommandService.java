package pro.axenix_innovation.axenapi.web.service.git;

public interface GitCommandService {

    String cloneProject();

    void createCommit();

    void addFile(String docPath);

    String createMergeRequest(String title);

    void checkoutBranch(String branchName);

    void createAndCheckoutBranch(String branchName);

    void updateRepository();

    void addDirectory(String directory);

    void pushDocumentation();
}
