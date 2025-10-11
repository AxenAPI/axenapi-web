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
import pro.axenix_innovation.axenapi.web.mapper.GitRepoMapper;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.MarkdownService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;

import java.util.List;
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
    private final GitRepositoryService gitRepositoryService;
    private final LocalGitRepositoryService gitBranchService;
    private final DocumentationStatusService documentationStatusService;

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
        log.info(messageHelper.getMessage("axenapi.info.add.doc.start"));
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
        return ResponseEntity.ok(
                gitRepoMapper.toGitRepoDto(
                        gitRepositoryService.create(gitRepoDto)
                )
        );
    }

    @Override
    public ResponseEntity gitIdEnabledEnabledPatch(String id, Boolean enabled) {
        gitRepositoryService.changeActivation(id, enabled);

        return ResponseEntity.status(HttpStatus.OK).build();
    }

    @Override
    public ResponseEntity gitBranchesGet() {
        List<BranchInfo> branches = gitBranchService.getBranches();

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
        gitCommandService.checkoutBranch(name);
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
}
