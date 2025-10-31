package pro.axenix_innovation.axenapi.web.api;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.GitMergeConflictException;
import pro.axenix_innovation.axenapi.web.mapper.GitRepoMapper;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.BranchService;
import pro.axenix_innovation.axenapi.web.service.EventGraphService;
import pro.axenix_innovation.axenapi.web.service.MarkdownService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.*;
import pro.axenix_innovation.axenapi.web.util.BranchServiceFallbackUtil;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;
import pro.axenix_innovation.axenapi.web.util.NetworkExceptionUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
public class AxenAPIGitController implements GitApi {

    private final MessageHelper messageHelper;
    private final MarkdownService markdownService;
    private final GitCommandService gitCommandService;
    private final GitRepoMapper gitRepoMapper;
    private final EventGraphService eventGraphService;
    private final GitRepositoryService gitRepositoryService;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final DocumentationStatusService documentationStatusService;
    private final EventGraphFromRepoService eventGraphFromRepoService;
    private final BranchService branchService;
    private final GitCommandServiceProvider gitCommandServiceProvider;
    private final BranchServiceFallbackUtil branchServiceFallbackUtil;

    @Override
    public ResponseEntity<SaveMarkdownPost201Response> saveMarkdownPost(
            @RequestHeader("Authorization") String gitToken,
            @Parameter(name = "SaveMarkdownPostRequest", required = true)
            @Valid @RequestBody SaveMarkdownPostRequest saveMarkdownPostRequest) {

        SaveMarkdownPost201Response response = markdownService.saveMarkdownToFile(
                saveMarkdownPostRequest.getMarkdown(),
                saveMarkdownPostRequest.getFilePath()
        );

        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @Override
    public ResponseEntity cloneDocumentationPost() {
        log.info("axenapi.info.clone.doc.start");
        String cloneUrl = gitCommandService.cloneProject();
        log.info(messageHelper.getMessage("axenapi.info.clone.doc.success", cloneUrl));

        return ResponseEntity.ok().body(cloneUrl);
    }

    @Override
    public ResponseEntity addDocumentationPost(@RequestBody String docPath) {
        log.info(messageHelper.getMessage("axenapi.info.add.doc.start") + " docPath=" + docPath);
        gitCommandService.addFile(docPath);
        log.info(messageHelper.getMessage("axenapi.info.add.doc.success", docPath));
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @Override
    public ResponseEntity commitDocumentationPost() {
        log.info(messageHelper.getMessage("axenapi.info.commit.doc.start"));
        gitCommandService.createCommit();
        log.info(messageHelper.getMessage("axenapi.info.commit.doc.success"));
        return new ResponseEntity<>(HttpStatus.CREATED);
    }

    @Override
    public ResponseEntity createMRDocumentationPost() {
        log.info(messageHelper.getMessage("axenapi.info.merge.request.doc.start"));

        String titleUUID = UUID.randomUUID().toString();
        String url = gitCommandService.createMergeRequest(titleUUID);
        if (url == null || url.isEmpty()) {
            log.error(messageHelper.getMessage(ERROR_DOC_CREATE_MR, "url = null"));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    BaseResponse.builder()
                            .code(RESP_ERROR_DOC_CREATE_MR.getCode())
                            .message(messageHelper.getMessage(RESP_ERROR_DOC_CREATE_MR.getMessageKey(), "url = null"))
                            .build()
            );
        }
        log.info("axenapi.info.merge.request.doc.success", titleUUID, url);

        return ResponseEntity.ok().body(url);
    }


    @Override
    public ResponseEntity<List<GitRepoDto>> gitGet() {
        List<GitRepoDto> dtos = gitRepositoryService.getList()
                .stream()
                .map(gitRepoMapper::toGitRepoDto)
                .toList();

        return ResponseEntity.ok(dtos);
    }

    @Override
    public ResponseEntity gitIdDelete(String id) {
        gitRepositoryService.delete(id);
        return ResponseEntity.ok().build();
    }

    @Override
    public ResponseEntity gitIdGet(String id) {
        return ResponseEntity.ok(
                gitRepoMapper.toGitRepoDto(
                        gitRepositoryService.getById(id)
                )
        );
    }

    @Override
    public ResponseEntity gitIdPut(String id, GitRepoDto gitRepoDto) {
        return ResponseEntity.ok(
                gitRepoMapper.toGitRepoDto(
                        gitRepositoryService.put(id, gitRepoDto)
                )
        );
    }

    @Override
    public ResponseEntity gitPost(@Valid @RequestBody GitRepoDto gitRepoDto) {
        if (gitRepoDto.getToken() == null || gitRepoDto.getToken().trim().isEmpty()) {
            log.warn("Attempt to create repository without valid token");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(BaseResponse.builder()
                            .code(ERROR_INVALID_GIT_TOKEN.getCode())
                            .message(messageHelper.getMessage(ERROR_INVALID_GIT_TOKEN.getMessageKey()))
                            .build());
        }

        // Validate token by making a test API call
        if (!localGitRepositoryService.validateToken(gitRepoDto.getUrl(), gitRepoDto.getToken())) {
            log.warn("Attempt to create repository with invalid token for URL: {}", gitRepoDto.getUrl());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(BaseResponse.builder()
                            .code(ERROR_INVALID_GIT_TOKEN.getCode())
                            .message(messageHelper.getMessage(ERROR_INVALID_GIT_TOKEN.getMessageKey()))
                            .build());
        }

        return ResponseEntity.ok(
                gitRepoMapper.toGitRepoDto(
                        gitRepositoryService.create(gitRepoDto)
                )
        );
    }

    @Override
    public ResponseEntity gitIdEnabledEnabledPatch(String id, Boolean enabled) {
        int maxRetries = 3;
        int retryCount = 0;

        while (retryCount < maxRetries) {
            try {
                var repo = gitRepositoryService.changeActivationAndSync(id, Boolean.TRUE.equals(enabled));
                var dto = gitRepoMapper.toGitRepoDto(repo);
                return ResponseEntity.ok(dto);
            } catch (pro.axenix_innovation.axenapi.web.exception.git.GitRebaseException e) {
                log.warn("Rebase conflict while updating repository: {}", e.getMessage());
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(BaseResponse.builder()
                                .code(RESP_ERROR_UPDATE_REPOSITORY.getCode())
                                .message(e.getMessage())
                                .build());
            } catch (NotFoundException e) {
                log.warn("Repository not found: {}", e.getMessage());
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(BaseResponse.builder()
                                .code(WARN_GIT_REPOSITORY_NOT_FOUND.getCode())
                                .message(e.getMessage())
                                .build());
            } catch (pro.axenix_innovation.axenapi.web.exception.BadRequestException e) {
                log.warn("Repository switching bad request: {}", e.getAppCodeMessageKey());
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(BaseResponse.builder()
                                .code(e.getAppCodeMessageKey().getCode())
                                .message(messageHelper.getMessage(e.getAppCodeMessageKey().getMessageKey()))
                                .build());
            } catch (Exception e) {
                String errorMessage = e.getMessage() != null ? e.getMessage().toLowerCase() : "";

                // Проверяем, является ли это сетевой ошибкой
                if (NetworkExceptionUtils.isNetworkException(e)) {
                    retryCount++;
                    if (retryCount >= maxRetries) {
                        log.warn("Network error while updating repository after {} retries: {}", maxRetries, e.getMessage());
                        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                                .body(BaseResponse.builder()
                                        .code(RESP_ERROR_UPDATE_REPOSITORY.getCode())
                                        .message(messageHelper.getMessage("axenapi.error.network.connection.failed"))
                                        .build());
                    } else {
                        log.info("Network error occurred, retrying ({}/{}): {}", retryCount, maxRetries, e.getMessage());
                        try {
                            Thread.sleep(2000); // ждем 2 секунды перед повторной попыткой
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            log.warn("Retry interrupted: {}", ie.getMessage());
                            break;
                        }
                    }
                } else if (errorMessage.contains("did not advertise ref for branch") ||
                           errorMessage.contains("ref may not exist in the remote") ||
                           errorMessage.contains("not found")) {
                    // Обработка ошибки отсутствия ветки на удаленном репозитории
                    log.warn("Branch does not exist on remote repository: {}", e.getMessage());

                    // Вместо возврата ошибки, пытаемся продолжить работу с репозиторием
                    // Просто меняем статус активации без синхронизации
                    try {
                        gitRepositoryService.changeActivation(id, Boolean.TRUE.equals(enabled));
                        var repo = gitRepositoryService.getById(id); // получаем обновленный репозиторий
                        var dto = gitRepoMapper.toGitRepoDto(repo);

                        return ResponseEntity.ok(dto);
                    } catch (Exception ex) {
                        log.error("Error updating repository status: {}", ex.getMessage(), ex);
                        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                                .body(BaseResponse.builder()
                                        .code(RESP_ERROR_UPDATE_REPOSITORY.getCode())
                                        .message(messageHelper.getMessage(RESP_ERROR_UPDATE_REPOSITORY.getMessageKey(), ex.getMessage()))
                                        .build());
                    }
                } else if (errorMessage.contains("failed update repository")) {
                    // Обработка общей ошибки обновления репозитория
                    log.warn("Repository sync failed: {}", e.getMessage());

                    // Пытаемся изменить статус активации без синхронизации
                    try {
                        gitRepositoryService.changeActivation(id, Boolean.TRUE.equals(enabled));
                        var repo = gitRepositoryService.getById(id); // получаем обновленный репозиторий
                        var dto = gitRepoMapper.toGitRepoDto(repo);

                        return ResponseEntity.ok(dto);
                    } catch (Exception ex) {
                        log.error("Error updating repository status after sync failure: {}", ex.getMessage(), ex);
                        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                                .body(BaseResponse.builder()
                                        .code(RESP_ERROR_UPDATE_REPOSITORY.getCode())
                                        .message(messageHelper.getMessage(RESP_ERROR_UPDATE_REPOSITORY.getMessageKey(), ex.getMessage()))
                                        .build());
                    }
                } else {
                    log.error("Repository switching error: {}, class: {}", e.getMessage(), e.getClass().getName(), e);
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                            .body(BaseResponse.builder()
                                    .code(RESP_ERROR_UPDATE_REPOSITORY.getCode())
                                    .message(messageHelper.getMessage(RESP_ERROR_UPDATE_REPOSITORY.getMessageKey(), e.getMessage()))
                                    .build());
                }
            }
        }

        // Если достигли максимального количества попыток
        log.error("Max retries reached for repository activation");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(BaseResponse.builder()
                        .code(RESP_ERROR_UPDATE_REPOSITORY.getCode())
                        .message(messageHelper.getMessage("axenapi.error.max.retries.exceeded"))
                        .build());
    }


    @Override
    public ResponseEntity gitBranchesGet() {
        // Получаем ветки с fallback на локальные при ошибках
        List<BranchInfo> branches = branchServiceFallbackUtil.getBranchesWithFallback();
        return ResponseEntity.ok(branches);
    }

    @Override
    public ResponseEntity documentationStatusGet() {
        log.info(messageHelper.getMessage("axenapi.info.get.doc.status.start"));
        String status = documentationStatusService.getDocumentationStatus();
        log.info(messageHelper.getMessage("axenapi.info.get.doc.status.success", status));

        return ResponseEntity.ok().body(status);
    }

    @Override
    public ResponseEntity gitCheckoutNameGet(String name) {
        gitCommandServiceProvider.checkoutBranch(name);
        var response = GitCheckoutNameGet200Response.builder()
                .message(messageHelper.getMessage("axenapi.info.branch.switched", name))
                .build();

        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity gitCheckoutNameCreateGet(String name) {
        gitCommandService.createAndCheckoutBranch(name);

        var response = GitCheckoutNameCreateGet200Response.builder()
                .message(messageHelper.getMessage("axenapi.info.branch.created_and_switched", name))
                .build();
        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity addDocumentationArrayPost(@RequestBody List<String> docPaths) {
        log.info(messageHelper.getMessage("axenapi.info.add.doc.start"));
        for (String docPath : docPaths) {
            gitCommandService.addFile(docPath);
            log.info(messageHelper.getMessage("axenapi.info.add.doc.success", docPath));
        }
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @Override
    public ResponseEntity gitUpdatePost() {
        log.info(messageHelper.getMessage("axenapi.info.update.repository.start"));
        gitCommandService.updateRepository();
        log.info(messageHelper.getMessage("axenapi.info.update.repository.success"));

        return new ResponseEntity<>(HttpStatus.OK);
    }

    @Override
    public ResponseEntity addDocumentationDirectoryPost(@RequestBody String directoryPath) {
        log.info(messageHelper.getMessage("axenapi.info.add.directory.start"));

        gitCommandService.addDirectory(directoryPath);
        gitCommandService.pushDocumentation();

        log.info(messageHelper.getMessage("axenapi.info.add.directory.success", directoryPath));
        return new ResponseEntity<>(HttpStatus.OK);
    }

    public ResponseEntity gitPushBranchNamePost(String branchName) {
        log.info(messageHelper.getMessage("axenapi.info.push.start"));

        gitCommandService.push(branchName);

        log.info(messageHelper.getMessage("axenapi.info.push.success"));
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @Override
    public ResponseEntity gitRebaseBranchNamePost(String branchName) {

        try {
            log.info(messageHelper.getMessage("axenapi.info.rebase.start", branchName));

            gitCommandService.rebaseBranch(branchName);

            log.info(messageHelper.getMessage("axenapi.info.rebase.success", branchName));

            BaseResponse success = BaseResponse.builder()
                    .code(0)
                    .message(messageHelper.getMessage("axenapi.info.rebase.success", branchName))
                    .status("SUCCESS")
                    .build();

            return ResponseEntity.ok(success);

        } catch (IllegalArgumentException e) {
            log.warn("Некорректные параметры запроса при rebase: {}", branchName, e);
            BaseResponse badRequest = BaseResponse.builder()
                    .code(RESP_ERROR_INVALID_BRANCH.getCode())
                    .message(messageHelper.getMessage(RESP_ERROR_INVALID_BRANCH.getMessageKey(), branchName))
                    .status("ERROR")
                    .build();
            return ResponseEntity.badRequest().body(badRequest);

        } catch (Exception e) {
            log.error("Внутренняя ошибка при выполнении rebase для ветки: {}", branchName, e);
            BaseResponse internalError = BaseResponse.builder()
                    .code(RESP_ERROR_REBASE_FAILED.getCode())
                    .message(messageHelper.getMessage(RESP_ERROR_REBASE_FAILED.getMessageKey(), branchName))
                    .status("ERROR")
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(internalError);
        }
    }

    @Override
    public ResponseEntity<BaseResponse> gitMergeBranchNamePost(String branchName) {
        try {
            log.info(messageHelper.getMessage("axenapi.info.merge.start", branchName));

            gitCommandService.mergeBranch(branchName);

            log.info(messageHelper.getMessage("axenapi.info.merge.success", branchName));

            BaseResponse success = BaseResponse.builder()
                    .code(0)
                    .message(messageHelper.getMessage("axenapi.info.merge.success", branchName))
                    .status("SUCCESS")
                    .build();

            return ResponseEntity.ok(success);

        } catch (IllegalArgumentException e) {
            log.warn("Некорректные параметры запроса при merge: {}", branchName, e);
            BaseResponse badRequest = BaseResponse.builder()
                    .code(RESP_ERROR_INVALID_BRANCH.getCode())
                    .message(messageHelper.getMessage(RESP_ERROR_INVALID_BRANCH.getMessageKey(), branchName))
                    .status("ERROR")
                    .build();
            return ResponseEntity.badRequest().body(badRequest);

        } catch (GitMergeConflictException e) {
            log.warn(messageHelper.getMessage(e.getAppCodeMessageKey(), branchName));
            String diff = gitCommandService.getDiff();
            gitCommandService.abortMerge();
            BaseResponse conflictResponse = BaseResponse.builder()
                    .code(e.getAppCodeMessageKey().getCode())
                    .message(diff)
                    .status("ERROR")
                    .build();
            return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(conflictResponse);
        } catch (Exception e) {
            log.error("Внутренняя ошибка при выполнении merge для ветки: {}", branchName, e);
            BaseResponse internalError = BaseResponse.builder()
                    .code(RESP_ERROR_MERGE_FAILED.getCode())
                    .message(e.getMessage())
                    .status("ERROR")
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(internalError);
        }
    }

    @Override
    public ResponseEntity documentationGitInfoGet(String filePath) {
        try {
            GitRepositoryInfo info = gitCommandService.getRepositoryInfo(filePath);
            return ResponseEntity.ok(info);
        } catch (NotFoundException e) {
            BaseResponse response = BaseResponse.builder()
                    .code(REPOSITORY_NOT_FOUND.getCode())
                    .message(messageHelper.getMessage(REPOSITORY_NOT_FOUND.getMessageKey()))
                    .build();
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        } catch (Exception e) {
            BaseResponse response = BaseResponse.builder()
                    .code(RESP_UNEXPECTED_ERROR.getCode())
                    .message(messageHelper.getMessage(RESP_UNEXPECTED_ERROR.getMessageKey()))
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }


    @Override
    public ResponseEntity importEventGraphFromRepoPost(
            @Valid @RequestBody ImportEventGraphFromRepoPostRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        try {
            String token = Optional.ofNullable(authorization)
                    .filter(s -> !s.isBlank())
                    .orElse(request.getToken());

            EventGraphDTO dto = eventGraphFromRepoService.importEventGraphFromRepo(
                    request.getRepository(),
                    request.getAuthType(),
                    token,
                    request.getUsername(),
                    request.getPassword()
            );


            return ResponseEntity.ok(dto);

        } catch (IllegalStateException authEx) {
            BaseResponse resp = new BaseResponse();
            resp.setStatus("ERROR");
            resp.setMessage("Authorization failed: " + authEx.getMessage());
            resp.setCode(400);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(resp);

        } catch (IllegalArgumentException invalidRepo) {
            BaseResponse resp = new BaseResponse();
            resp.setStatus("ERROR");
            resp.setMessage(invalidRepo.getMessage());
            resp.setCode(400);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(resp);

        } catch (Exception ex) {
            BaseResponse err = new BaseResponse();
            err.setStatus("ERROR");
            err.setMessage("Internal import error: " + ex.getMessage());
            err.setCode(500);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err);
        }
    }
}