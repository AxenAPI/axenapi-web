package pro.axenix_innovation.axenapi.web.service.git.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.GitRepositoryException;
import pro.axenix_innovation.axenapi.web.exception.git.RepositoryNotFoundException;
import pro.axenix_innovation.axenapi.web.mapper.GitRepoMapper;
import pro.axenix_innovation.axenapi.web.model.GitRepoDto;
import pro.axenix_innovation.axenapi.web.repository.GitRepository;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;

import java.util.List;
import java.util.Map;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.RESP_UNEXPECTED_ERROR;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_GIT_REPOSITORY_NOT_FOUND;

@Slf4j
@Service
@RequiredArgsConstructor
public class GitRepositoryServiceImpl implements GitRepositoryService {

    private final GitRepository gitRepository;
    private final GitRepoMapper gitRepoMapper;

    private final MessageHelper messageHelper;

    @Override
    public GitRepo getDocumentationGitRepository() {
        return gitRepository.findFirstByTypeAndEnabled(GitRepoType.DOCUMENTATION, true);
    }

    @Override
    @Transactional
    public List<GitRepo> getList() {
        List<GitRepo> gitRepos = gitRepository.findAll();
        log.info(messageHelper.getMessage("axenapi.info.git.get.list"), gitRepos.size());
        return gitRepos;
    }

    @Override
    public GitRepo getById(String id) {
        log.info(messageHelper.getMessage("axenapi.info.git.get"), id);
        return gitRepository.findById(id)
                .orElseThrow(() -> new RepositoryNotFoundException(
                        AppCodeMessageKey.REPOSITORY_NOT_FOUND,
                        Map.of("repositoryName", id.toString()),
                        WARN_GIT_REPOSITORY_NOT_FOUND.getCode(),
                        RESP_UNEXPECTED_ERROR.getMessageKey()
                ));

    }

    @Override
    @Transactional
    public void delete(String id) {
        log.info(messageHelper.getMessage("axenapi.info.git.delete"), id);
        gitRepository.deleteById(id);
    }

    @Override
    @Transactional
    public GitRepo put(String id, GitRepoDto gitRepoDto) {
        try {
            log.info(messageHelper.getMessage("axenapi.info.git.update"), id);
            updateUrl(gitRepoDto);
            GitRepo entity = getById(id);
            gitRepoMapper.fillEntity(gitRepoDto, entity);

            return gitRepository.save(entity);
        } catch (Exception e) {
            throw new GitRepositoryException(e.getMessage());
        }
    }

    @Override
    @Transactional
    public GitRepo create(GitRepoDto gitRepoDto) {
        try {
            log.info(messageHelper.getMessage("axenapi.info.git.create"), gitRepoDto);
            updateUrl(gitRepoDto);
            return gitRepository.save(gitRepoMapper.toGitRepo(gitRepoDto));
        } catch (Exception e) {
            throw new GitRepositoryException(e.getMessage());
        }
    }

    @Override
    @Transactional
    public void changeActivation(String id, boolean activate) {
        log.info("Изменение флага активации репозитория {} на {}", id, activate);

        int res = gitRepository.updateEnabled(id, activate);

        if (res < 1) {
            throw prepareNotFoundException(id);
        }
    }

    private NotFoundException prepareNotFoundException(String id) {
        return new RepositoryNotFoundException(
                AppCodeMessageKey.REPOSITORY_NOT_FOUND,
                Map.of("repositoryName", id),
                WARN_GIT_REPOSITORY_NOT_FOUND.getCode(),
                RESP_UNEXPECTED_ERROR.getMessageKey()
        );
    }


    private void updateUrl(GitRepoDto gitRepoDto) {
        if (gitRepoDto.getUrl() != null) {
            gitRepoDto.setUrl(StringUtils.removeEnd(gitRepoDto.getUrl(), ".git"));
        }
    }
}
