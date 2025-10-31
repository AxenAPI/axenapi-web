package pro.axenix_innovation.axenapi.web.service.git;

import pro.axenix_innovation.axenapi.web.model.GitRepositoryInfo;

public interface GitCommandService {

    String cloneProject();

    void createCommit();

    /**
     * Проверка наличия незафиксированных изменений в репозитории
     * @return true - изменения есть, false - нет
     */
    boolean hasChanged();

    void addFile(String docPath);

    String createMergeRequest(String title);

    void createAndCheckoutBranch(String branchName);

    /**
     * ереключение на существующую (локально или удаленно) ветку
     * @param branch мя ветки
     * @throws
     */
    void checkout(String branch);

    void updateRepository();

    GitRepositoryInfo getRepositoryInfo(String filePath);

    void addDirectory(String directory);

    void pushDocumentation();

    void push(String branchName);

    void rebaseBranch(String branchName);

    void mergeBranch(String branchName);

    String getDiff();

    void abortMerge();
}
