package pro.axenix_innovation.axenapi.web.service.git;

import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.model.GitRepoDto;

import java.util.List;

public interface GitRepositoryService {

    /**
     * Возвращает первый доступный репозиторий с документацией.
     * Если репозиторий не найден, то возвращается null.
     *
     * @return объект GitRepo, представляющий первый доступный репозиторий документации, или null.
     */
    GitRepo getDocumentationGitRepository();

    List<GitRepo> getList();

    GitRepo getById(String id);

    void delete(String id);

    GitRepo put(String id, GitRepoDto gitRepoDto);

    GitRepo create(GitRepoDto gitRepoDto);
    
    void changeActivation(String id, boolean activate);

    void updateLocalPath(String id, String localPath);

    /**
     * Changes activation flag and performs necessary local repository synchronization
     * (clone or update) when enabling. Returns the updated repository entity.
     */
    GitRepo changeActivationAndSync(String id, boolean activate);
}
