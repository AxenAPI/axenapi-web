package pro.axenix_innovation.axenapi.web.service.git.impl;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.StatusCommand;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.GitException;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.model.GitRepositoryInfo;
import pro.axenix_innovation.axenapi.web.service.BranchService;
import pro.axenix_innovation.axenapi.web.service.DocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.IndexJsonService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitExceptionResolver;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;

import java.io.File;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GitCommandServiceImpl.getRepositoryInfo Tests")
class GitCommandServiceImplGetRepositoryInfoTest {

    @InjectMocks
    private GitCommandServiceImpl gitCommandService;

    @Mock
    private MessageHelper messageHelper;

    @Mock
    private LocalGitRepositoryService localGitRepositoryService;

    @Mock
    private DocumentationStatusService documentationStatusService;

    @Mock
    private IndexJsonService indexJsonService;

    @Mock
    private DocumentationProvider documentationProvider;

    @Mock
    private GitExceptionResolver gitExceptionResolver;

    @Mock
    private BranchService branchService;

    @Mock
    private GitRepositoryService gitRepositoryService;

    @Mock
    private Git git;

    @Mock
    private Repository repository;

    @Mock
    private StatusCommand statusCommand;

    @Mock
    private Status status;

    private GitRepo createGitRepo(String id, String url, String localPath) {
        GitRepo repo = new GitRepo();
        repo.setId(id);
        repo.setUrl(url);
        repo.setLocalPath(localPath);
        return repo;
    }

    // ========== TC-1: Проверка наличия репозитория ==========

    @Nested
    @DisplayName("TC-1: Repository existence checks")
    class RepositoryExistenceTests {

        @Test
        @DisplayName("TC-1.1: Repository not found - should throw NotFoundException")
        void testRepositoryNotFound() {
            // Given
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(null);

            // When & Then
            NotFoundException exception = assertThrows(NotFoundException.class, () ->
                    gitCommandService.getRepositoryInfo(null)
            );

            assertEquals(AppCodeMessageKey.REPOSITORY_NOT_FOUND, exception.getAppCodeMessageKey());
        }
    }

    // ========== TC-2: Сценарии без локального репозитория ==========

    @Nested
    @DisplayName("TC-2: Scenarios without local repository")
    class NoLocalRepositoryTests {

        @Test
        @DisplayName("TC-2.1: No local repository, localPath not in DB")
        void testNoLocalRepository_NoLocalPathInDb() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo("file.md");

            // Then
            assertNotNull(result);
            assertEquals("project", result.getRepositoryName());
            assertNotNull(result.getRepositoryId());
            assertFalse(result.getHasLocalRepository());
            assertNull(result.getLocalRepositoryPath());
            assertFalse(result.getHasUncommittedChanges());
            assertFalse(result.getHasUnsavedFileChanges());
            assertTrue(result.getUnsavedFiles().isEmpty());
            assertTrue(result.getBranches().isEmpty());
            assertFalse(result.getIsSync());
        }

        @Test
        @DisplayName("TC-2.2: No local repository, localPath present in DB")
        void testNoLocalRepository_LocalPathInDb() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "https://gitlab.com/group/project.git", "/path/to/repo");
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo("file.md");

            // Then
            assertNotNull(result);
            assertFalse(result.getHasLocalRepository());
            assertEquals("/path/to/repo", result.getLocalRepositoryPath());
            assertFalse(result.getHasUncommittedChanges());
            assertFalse(result.getHasUnsavedFileChanges());
        }

        @Test
        @DisplayName("TC-2.3: No local repository, filePath = null")
        void testNoLocalRepository_FilePathNull() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertNull(result.getHasUnsavedFileChanges());
        }

        @Test
        @DisplayName("TC-2.4: No local repository, filePath = empty string")
        void testNoLocalRepository_FilePathEmpty() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo("");

            // Then
            assertNotNull(result);
            assertNull(result.getHasUnsavedFileChanges());
        }
    }

    // ========== TC-3: Сценарии с локальным репозиторием ==========

    @Nested
    @DisplayName("TC-3: Scenarios with local repository")
    class LocalRepositoryTests {

        @BeforeEach
        void setUp() throws Exception {
            lenient().when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
            lenient().when(localGitRepositoryService.getClonedLocalGit()).thenReturn(git);
            lenient().when(git.getRepository()).thenReturn(repository);
            lenient().when(git.status()).thenReturn(statusCommand);
            lenient().when(statusCommand.call()).thenReturn(status);
        }

        // ========== TC-3.1-3.3: Определение localPath ==========

        @Nested
        @DisplayName("TC-3.1-3.3: Local path resolution")
        class LocalPathResolutionTests {

            @Test
            @DisplayName("TC-3.1: gitDir = null")
            void testGitDirNull() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                when(repository.getDirectory()).thenReturn(null);
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                setupEmptyStatus();
                setupFetchSuccess();

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertNull(result.getLocalRepositoryPath());
            }

            @Test
            @DisplayName("TC-3.2: gitDir != null, workTree != null")
            void testGitDirNotNull_WorkTreeNotNull() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                
                File gitDir = mock(File.class);
                File workTree = mock(File.class);
                when(repository.getDirectory()).thenReturn(gitDir);
                when(gitDir.getParentFile()).thenReturn(workTree);
                when(workTree.getAbsolutePath()).thenReturn("/path/to/worktree");
                
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                setupEmptyStatus();
                setupFetchSuccess();

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertEquals("/path/to/worktree", result.getLocalRepositoryPath());
            }

            @Test
            @DisplayName("TC-3.3: gitDir != null, workTree = null")
            void testGitDirNotNull_WorkTreeNull() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                
                File gitDir = mock(File.class);
                when(repository.getDirectory()).thenReturn(gitDir);
                when(gitDir.getParentFile()).thenReturn(null);
                when(gitDir.getAbsolutePath()).thenReturn("/path/to/.git");
                
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                setupEmptyStatus();
                setupFetchSuccess();

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertEquals("/path/to/.git", result.getLocalRepositoryPath());
            }
        }

        // ========== TC-3.4-3.5: Синхронизация (fetch) ==========

        @Nested
        @DisplayName("TC-3.4-3.5: Fetch synchronization")
        class FetchSyncTests {

            @Test
            @DisplayName("TC-3.4: fetch successful (isSync = true)")
            void testFetchSuccessful() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupEmptyStatus();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getIsSync());
            }

            @Test
            @DisplayName("TC-3.5: fetch failed (isSync = false)")
            void testFetchFailed() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupEmptyStatus();
                setupFetchFailure();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertFalse(result.getIsSync());
            }
        }

        // ========== TC-3.6-3.15: Статус репозитория ==========

        @Nested
        @DisplayName("TC-3.6-3.15: Repository status")
        class RepositoryStatusTests {

            @Test
            @DisplayName("TC-3.6: No changes (all collections empty)")
            void testNoChanges() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupEmptyStatus();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertFalse(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().isEmpty());
            }

            @Test
            @DisplayName("TC-3.7: Has added files")
            void testHasAddedFiles() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("new-file.txt"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("new-file.txt"));
            }

            @Test
            @DisplayName("TC-3.8: Has changed files")
            void testHasChangedFiles() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> changed = new HashSet<>(Arrays.asList("modified-file.txt"));
                setupStatusWithChanges(Collections.emptySet(), changed, Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("modified-file.txt"));
            }

            @Test
            @DisplayName("TC-3.9: Has removed files")
            void testHasRemovedFiles() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> removed = new HashSet<>(Arrays.asList("deleted-file.txt"));
                setupStatusWithChanges(Collections.emptySet(), Collections.emptySet(), removed,
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("deleted-file.txt"));
            }

            @Test
            @DisplayName("TC-3.10: Has missing files")
            void testHasMissingFiles() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> missing = new HashSet<>(Arrays.asList("missing-file.txt"));
                setupStatusWithChanges(Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        missing, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("missing-file.txt"));
            }

            @Test
            @DisplayName("TC-3.11: Has modified files")
            void testHasModifiedFiles() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> modified = new HashSet<>(Arrays.asList("modified-content.txt"));
                setupStatusWithChanges(Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), modified, Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("modified-content.txt"));
            }

            @Test
            @DisplayName("TC-3.12: Has untracked files")
            void testHasUntrackedFiles() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> untracked = new HashSet<>(Arrays.asList("untracked-file.txt"));
                setupStatusWithChanges(Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), untracked,
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("untracked-file.txt"));
            }

            @Test
            @DisplayName("TC-3.13: Has untracked folders")
            void testHasUntrackedFolders() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> untrackedFolders = new HashSet<>(Arrays.asList("new-folder"));
                setupStatusWithChanges(Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        untrackedFolders, Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("new-folder"));
            }

            @Test
            @DisplayName("TC-3.14: Has conflicting files")
            void testHasConflictingFiles() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> conflicting = new HashSet<>(Arrays.asList("conflict-file.txt"));
                setupStatusWithChanges(Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), conflicting);

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("conflict-file.txt"));
            }

            @Test
            @DisplayName("TC-3.15: Multiple types of changes simultaneously")
            void testMultipleTypesOfChanges() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("added.txt"));
                Set<String> changed = new HashSet<>(Arrays.asList("changed.txt"));
                Set<String> removed = new HashSet<>(Arrays.asList("removed.txt"));
                setupStatusWithChanges(added, changed, removed,
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUncommittedChanges());
                assertTrue(result.getUnsavedFiles().contains("added.txt"));
                assertTrue(result.getUnsavedFiles().contains("changed.txt"));
                assertTrue(result.getUnsavedFiles().contains("removed.txt"));
                assertEquals(3, result.getUnsavedFiles().size());
            }
        }

        // ========== TC-3.16-3.24: Проверка конкретного файла ==========

        @Nested
        @DisplayName("TC-3.16-3.24: File path checking")
        class FilePathCheckingTests {

            @Test
            @DisplayName("TC-3.16: filePath = null, has changes")
            void testFilePathNull_HasChanges() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("file.txt"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertNull(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.17: filePath = empty string, has changes")
            void testFilePathEmpty_HasChanges() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("file.txt"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo("");

                // Then
                assertNotNull(result);
                assertNull(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.18: filePath = spaces only, has changes")
            void testFilePathSpaces_HasChanges() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("file.txt"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo("  ");

                // Then
                assertNotNull(result);
                assertNull(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.19: filePath matches changed file (exact match)")
            void testFilePathMatchesChangedFile_ExactMatch() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("docs/file.md"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo("docs/file.md");

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.20: filePath matches changed file (normalize backslashes)")
            void testFilePathMatchesChangedFile_NormalizeBackslashes() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("docs/file.md"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo("docs\\file.md");

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.21: filePath matches changed file (normalize leading slash)")
            void testFilePathMatchesChangedFile_NormalizeLeadingSlash() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("docs/file.md"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo("/docs/file.md");

                // Then
                assertNotNull(result);
                assertTrue(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.22: filePath does not match any changed file")
            void testFilePathDoesNotMatch() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                
                Set<String> added = new HashSet<>(Arrays.asList("other-file.txt"));
                setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet(), Collections.emptySet(),
                        Collections.emptySet(), Collections.emptySet());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo("docs/file.md");

                // Then
                assertNotNull(result);
                assertFalse(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.23: filePath = null, no changes")
            void testFilePathNull_NoChanges() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                setupEmptyStatus();

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertNull(result.getHasUnsavedFileChanges());
            }

            @Test
            @DisplayName("TC-3.24: filePath = file.md, no changes")
            void testFilePathProvided_NoChanges() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());
                setupEmptyStatus();

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo("file.md");

                // Then
                assertNotNull(result);
                assertFalse(result.getHasUnsavedFileChanges());
            }
        }

        // ========== TC-3.25-3.29: Обработка исключений ==========

        @Nested
        @DisplayName("TC-3.25-3.29: Exception handling")
        class ExceptionHandlingTests {

            @Test
            @DisplayName("TC-3.25: Exception when getting Git object")
            void testExceptionGettingGitObject() {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
                when(localGitRepositoryService.getClonedLocalGit()).thenThrow(new RuntimeException("Git error"));

                // When & Then
                GitException exception = assertThrows(GitException.class, () ->
                        gitCommandService.getRepositoryInfo(null)
                );

                assertEquals(AppCodeMessageKey.RESP_UNEXPECTED_ERROR, exception.getAppCodeMessageKey());
                assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getHttpStatus());
                assertTrue(exception.getMessage().contains("Failed to read repository status"));
            }

            @Test
            @DisplayName("TC-3.26: Exception when getting gitDir")
            void testExceptionGettingGitDir() {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
                when(localGitRepositoryService.getClonedLocalGit()).thenReturn(git);
                when(git.getRepository()).thenThrow(new RuntimeException("Repository error"));

                // When & Then
                GitException exception = assertThrows(GitException.class, () ->
                        gitCommandService.getRepositoryInfo(null)
                );

                assertEquals(AppCodeMessageKey.RESP_UNEXPECTED_ERROR, exception.getAppCodeMessageKey());
            }

            @Test
            @DisplayName("TC-3.27: Exception during fetch (handled internally)")
            void testExceptionDuringFetch() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupEmptyStatus();
                setupFetchFailure(); // fetch returns false on exception
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertFalse(result.getIsSync());
            }

            @Test
            @DisplayName("TC-3.28: Exception when calling git.status()")
            void testExceptionCallingGitStatus() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
                when(localGitRepositoryService.getClonedLocalGit()).thenReturn(git);
                when(git.getRepository()).thenReturn(repository);
                
                File gitDir = mock(File.class);
                File workTree = mock(File.class);
                when(repository.getDirectory()).thenReturn(gitDir);
                when(gitDir.getParentFile()).thenReturn(workTree);
                when(workTree.getAbsolutePath()).thenReturn("/path/to/worktree");
                
                when(git.status()).thenReturn(statusCommand);
                // GitAPIException - абстрактный класс, создаем анонимный подкласс для тестирования
                GitAPIException gitAPIException = new GitAPIException("Status error") {
                    // Анонимный класс для создания экземпляра абстрактного GitAPIException
                };
                when(statusCommand.call()).thenThrow(gitAPIException);

                // When & Then
                GitException exception = assertThrows(GitException.class, () ->
                        gitCommandService.getRepositoryInfo(null)
                );

                assertEquals(AppCodeMessageKey.RESP_UNEXPECTED_ERROR, exception.getAppCodeMessageKey());
                assertTrue(exception.getMessage().contains("Failed to read repository status"));
            }

            @Test
            @DisplayName("TC-3.29: Exception when calling branchService.getLocalBranches()")
            void testExceptionCallingBranchService() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupEmptyStatus();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenThrow(new RuntimeException("Branch service error"));

                // When & Then
                RuntimeException exception = assertThrows(RuntimeException.class, () ->
                        gitCommandService.getRepositoryInfo(null)
                );

                assertTrue(exception.getMessage().contains("Branch service error"));
            }
        }

        // ========== TC-3.30-3.31: Получение списка веток ==========

        @Nested
        @DisplayName("TC-3.30-3.31: Branch retrieval")
        class BranchRetrievalTests {

            @Test
            @DisplayName("TC-3.30: Branches successfully retrieved (non-empty list)")
            void testBranchesRetrieved_NonEmpty() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupEmptyStatus();
                setupFetchSuccess();
                
                List<BranchInfo> branches = Arrays.asList(
                        new BranchInfo("main", true, BranchInfo.RemoteStatusEnum.PUBLISHED,
                                BranchInfo.BaseStatusEnum.ACTUAL, null),
                        new BranchInfo("feature", false, BranchInfo.RemoteStatusEnum.LOCAL,
                                BranchInfo.BaseStatusEnum.OUTDATED, null)
                );
                when(branchService.getLocalBranches()).thenReturn(branches);

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertEquals(2, result.getBranches().size());
                assertTrue(result.getBranches().contains(branches.get(0)));
                assertTrue(result.getBranches().contains(branches.get(1)));
            }

            @Test
            @DisplayName("TC-3.31: Branches successfully retrieved (empty list)")
            void testBranchesRetrieved_Empty() throws Exception {
                // Given
                GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                        "https://gitlab.com/group/project.git", null);
                when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
                setupGitDir();
                setupEmptyStatus();
                setupFetchSuccess();
                when(branchService.getLocalBranches()).thenReturn(Collections.emptyList());

                // When
                GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

                // Then
                assertNotNull(result);
                assertTrue(result.getBranches().isEmpty());
            }
        }
    }

    // ========== TC-4: Извлечение имени репозитория ==========

    @Nested
    @DisplayName("TC-4: Repository name extraction")
    class RepositoryNameExtractionTests {

        @Test
        @DisplayName("TC-4.1: URL with .git suffix")
        void testUrlWithGitSuffix() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertEquals("project", result.getRepositoryName());
        }

        @Test
        @DisplayName("TC-4.2: URL without .git suffix")
        void testUrlWithoutGitSuffix() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "https://gitlab.com/group/project", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertEquals("project", result.getRepositoryName());
        }

        @Test
        @DisplayName("TC-4.3: URL with multiple slashes")
        void testUrlWithMultipleSlashes() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "https://gitlab.com/group/subgroup/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertEquals("project", result.getRepositoryName());
        }

        @Test
        @DisplayName("TC-4.4: URL without slashes (name only)")
        void testUrlWithoutSlashes() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "project", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertEquals("project", result.getRepositoryName());
        }

        @Test
        @DisplayName("TC-4.5: URL = null")
        void testUrlNull() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    null, null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertEquals("documentation", result.getRepositoryName());
        }

        @Test
        @DisplayName("TC-4.6: URL = empty string")
        void testUrlEmpty() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertEquals("documentation", result.getRepositoryName());
        }

        @Test
        @DisplayName("TC-4.7: URL = spaces only")
        void testUrlSpaces() {
            // Given
            GitRepo repo = createGitRepo("123e4567-e89b-12d3-a456-426614174000",
                    "  ", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertEquals("documentation", result.getRepositoryName());
        }
    }

    // ========== TC-5: Парсинг UUID ==========

    @Nested
    @DisplayName("TC-5: UUID parsing")
    class UuidParsingTests {

        @Test
        @DisplayName("TC-5.1: Valid UUID")
        void testValidUuid() {
            // Given
            String validUuid = "123e4567-e89b-12d3-a456-426614174000";
            GitRepo repo = createGitRepo(validUuid,
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertNotNull(result.getRepositoryId());
            assertEquals(UUID.fromString(validUuid), result.getRepositoryId());
        }

        @Test
        @DisplayName("TC-5.2: Invalid UUID")
        void testInvalidUuid() {
            // Given
            GitRepo repo = createGitRepo("invalid-uuid",
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertNull(result.getRepositoryId());
        }

        @Test
        @DisplayName("TC-5.3: UUID = null")
        void testUuidNull() {
            // Given
            GitRepo repo = createGitRepo(null,
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertNull(result.getRepositoryId());
        }

        @Test
        @DisplayName("TC-5.4: UUID = empty string")
        void testUuidEmpty() {
            // Given
            GitRepo repo = createGitRepo("",
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo(null);

            // Then
            assertNotNull(result);
            assertNull(result.getRepositoryId());
        }
    }

    // ========== TC-6: Комплексные сценарии ==========

    @Nested
    @DisplayName("TC-6: Complex scenarios")
    class ComplexScenariosTests {

        @Test
        @DisplayName("TC-6.1: Full successful scenario with local repository")
        void testFullSuccessfulScenario_WithLocalRepository() throws Exception {
            // Given
            String repoId = "123e4567-e89b-12d3-a456-426614174000";
            GitRepo repo = createGitRepo(repoId,
                    "https://gitlab.com/group/project.git", null);
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
            when(localGitRepositoryService.getClonedLocalGit()).thenReturn(git);
            when(git.getRepository()).thenReturn(repository);
            
            File gitDir = mock(File.class);
            File workTree = mock(File.class);
            when(repository.getDirectory()).thenReturn(gitDir);
            when(gitDir.getParentFile()).thenReturn(workTree);
            when(workTree.getAbsolutePath()).thenReturn("/path/to/worktree");
            
            setupFetchSuccess();
            when(git.status()).thenReturn(statusCommand);
            when(statusCommand.call()).thenReturn(status);
            
            Set<String> added = new HashSet<>(Arrays.asList("docs/file.md"));
            Set<String> modified = new HashSet<>(Arrays.asList("other-file.txt"));
            setupStatusWithChanges(added, Collections.emptySet(), Collections.emptySet(),
                    Collections.emptySet(), modified, Collections.emptySet(),
                    Collections.emptySet(), Collections.emptySet());
            
            List<BranchInfo> branches = Arrays.asList(
                    new BranchInfo("main", true, BranchInfo.RemoteStatusEnum.PUBLISHED,
                            BranchInfo.BaseStatusEnum.ACTUAL, null),
                    new BranchInfo("feature", false, BranchInfo.RemoteStatusEnum.LOCAL,
                            BranchInfo.BaseStatusEnum.OUTDATED, null)
            );
            when(branchService.getLocalBranches()).thenReturn(branches);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo("docs/file.md");

            // Then
            assertNotNull(result);
            assertEquals("project", result.getRepositoryName());
            assertEquals(UUID.fromString(repoId), result.getRepositoryId());
            assertTrue(result.getHasLocalRepository());
            assertEquals("/path/to/worktree", result.getLocalRepositoryPath());
            assertTrue(result.getHasUncommittedChanges());
            assertTrue(result.getHasUnsavedFileChanges());
            assertTrue(result.getUnsavedFiles().contains("docs/file.md"));
            assertTrue(result.getUnsavedFiles().contains("other-file.txt"));
            assertEquals(2, result.getBranches().size());
            assertTrue(result.getIsSync());
        }

        @Test
        @DisplayName("TC-6.2: Full successful scenario without local repository")
        void testFullSuccessfulScenario_WithoutLocalRepository() {
            // Given
            String repoId = "123e4567-e89b-12d3-a456-426614174000";
            GitRepo repo = createGitRepo(repoId,
                    "https://gitlab.com/group/project.git", "/path/to/repo");
            when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
            when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

            // When
            GitRepositoryInfo result = gitCommandService.getRepositoryInfo("file.md");

            // Then
            assertNotNull(result);
            assertEquals("project", result.getRepositoryName());
            assertEquals(UUID.fromString(repoId), result.getRepositoryId());
            assertFalse(result.getHasLocalRepository());
            assertEquals("/path/to/repo", result.getLocalRepositoryPath());
            assertFalse(result.getHasUncommittedChanges());
            assertFalse(result.getHasUnsavedFileChanges());
            assertTrue(result.getUnsavedFiles().isEmpty());
            assertTrue(result.getBranches().isEmpty());
            assertFalse(result.getIsSync());
        }
    }

    // ========== Helper methods ==========

    private void setupGitDir() {
        File gitDir = mock(File.class);
        File workTree = mock(File.class);
        when(repository.getDirectory()).thenReturn(gitDir);
        when(gitDir.getParentFile()).thenReturn(workTree);
        when(workTree.getAbsolutePath()).thenReturn("/path/to/worktree");
    }

    private void setupEmptyStatus() {
        when(status.getAdded()).thenReturn(Collections.emptySet());
        when(status.getChanged()).thenReturn(Collections.emptySet());
        when(status.getRemoved()).thenReturn(Collections.emptySet());
        when(status.getMissing()).thenReturn(Collections.emptySet());
        when(status.getModified()).thenReturn(Collections.emptySet());
        when(status.getUntracked()).thenReturn(Collections.emptySet());
        when(status.getUntrackedFolders()).thenReturn(Collections.emptySet());
        when(status.getConflicting()).thenReturn(Collections.emptySet());
    }

    private void setupStatusWithChanges(Set<String> added, Set<String> changed, Set<String> removed,
                                       Set<String> missing, Set<String> modified, Set<String> untracked,
                                       Set<String> untrackedFolders, Set<String> conflicting) {
        when(status.getAdded()).thenReturn(added != null ? added : Collections.emptySet());
        when(status.getChanged()).thenReturn(changed != null ? changed : Collections.emptySet());
        when(status.getRemoved()).thenReturn(removed != null ? removed : Collections.emptySet());
        when(status.getMissing()).thenReturn(missing != null ? missing : Collections.emptySet());
        when(status.getModified()).thenReturn(modified != null ? modified : Collections.emptySet());
        when(status.getUntracked()).thenReturn(untracked != null ? untracked : Collections.emptySet());
        when(status.getUntrackedFolders()).thenReturn(untrackedFolders != null ? untrackedFolders : Collections.emptySet());
        when(status.getConflicting()).thenReturn(conflicting != null ? conflicting : Collections.emptySet());
    }

    private void setupFetchSuccess() throws Exception {
        org.eclipse.jgit.api.FetchCommand fetchCommand = mock(org.eclipse.jgit.api.FetchCommand.class);
        when(git.fetch()).thenReturn(fetchCommand);
        when(localGitRepositoryService.getLocalCredentialsProvider()).thenReturn(mock(org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider.class));
        when(fetchCommand.setCredentialsProvider(any())).thenReturn(fetchCommand);
        when(fetchCommand.setRemoveDeletedRefs(true)).thenReturn(fetchCommand);
        when(fetchCommand.call()).thenReturn(mock(org.eclipse.jgit.transport.FetchResult.class));
    }

    private void setupFetchFailure() throws Exception {
        org.eclipse.jgit.api.FetchCommand fetchCommand = mock(org.eclipse.jgit.api.FetchCommand.class);
        when(git.fetch()).thenReturn(fetchCommand);
        when(localGitRepositoryService.getLocalCredentialsProvider()).thenReturn(mock(org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider.class));
        when(fetchCommand.setCredentialsProvider(any())).thenReturn(fetchCommand);
        when(fetchCommand.setRemoveDeletedRefs(true)).thenReturn(fetchCommand);
        when(fetchCommand.call()).thenThrow(new RuntimeException("Fetch error"));
    }
}
