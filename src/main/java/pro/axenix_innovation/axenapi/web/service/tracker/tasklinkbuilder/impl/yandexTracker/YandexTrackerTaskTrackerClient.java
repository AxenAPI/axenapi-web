package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.impl.yandexTracker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import pro.axenix_innovation.axenapi.web.entity.TaskInfo;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.model.ProjectInfo;
import pro.axenix_innovation.axenapi.web.model.TaskCreateRequest;
import pro.axenix_innovation.axenapi.web.model.TaskUpdateRequest;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskTrackerClient;

import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_YANDEX_TRACKER_AUTH_MISSING;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.ERROR_YANDEX_TRACKER_TASK_NOT_FOUND;

import pro.axenix_innovation.axenapi.web.service.tracker.TrackerSettingsService;

@Slf4j
@Component
@RequiredArgsConstructor
public class YandexTrackerTaskTrackerClient implements TaskTrackerClient {

    private final RestTemplate restTemplate;
    private final TrackerSettingsService trackerSettingsService;

    @Override
    public TrackerType getSupportedType() {
        return TrackerType.YANDEX_TRACKER;
    }

    private boolean isTokenValid(String baseUrl, String token, String orgId) {
        if (token == null || token.isBlank()) {
            return false; // No token to validate
        }
        if (orgId == null || orgId.isBlank()) {
            log.warn("Cannot validate token because orgId is missing. Assuming it's valid to proceed.");
            return true; // Let the actual API call fail if orgId is truly required for everything.
        }

        String url = baseUrl + "/v3/myself";
        log.info("Validating Yandex Tracker token...");

        HttpHeaders headers = new HttpHeaders();
        if (token.startsWith("AQAAAAA") || token.startsWith("OAUTH")) {
            headers.set("Authorization", "OAuth " + token);
        } else {
            headers.set("Authorization", "Bearer " + token);
        }
        headers.set("X-Org-ID", orgId);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            log.info("Token is valid.");
            return true;
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED || e.getStatusCode() == HttpStatus.FORBIDDEN) {
                log.warn("Token validation failed (HTTP {}). The token is invalid or expired.", e.getStatusCode());
                return false;
            }
            log.warn("HTTP error during token validation: {}. Assuming token is valid to let the main request proceed.", e.getMessage());
            return true;
        } catch (Exception e) {
            log.error("A non-HTTP error occurred during token validation. Assuming token is valid to let the main request proceed.", e);
            return true;
        }
    }

    private HttpHeaders createHeaders(String baseUrl, Map<String, String> authData) {
        String oauthToken = authData.get("oauthToken");
        String iamToken = authData.get("iamToken");
        String orgId = authData.get("orgId");
        String federationId = authData.get("federationId");
        String repositoryId = authData.get("repositoryId");

        String token = (iamToken != null && !iamToken.isBlank()) ? iamToken : oauthToken;

        // Validate existing token. If it's invalid, clear it to trigger refresh logic.
        if (!isTokenValid(baseUrl, token, orgId)) {
            // Only clear iamToken, as it's the one we can refresh.
            // If oauthToken is invalid, the user must manually update it.
            if (iamToken != null && !iamToken.isBlank()) {
                log.warn("Existing IAM token is invalid or expired. Clearing it to trigger refresh.");
                iamToken = null;
                authData.remove("iamToken");
            }
        }

        // Re-evaluate token after validation might have cleared it.
        token = (iamToken != null && !iamToken.isBlank()) ? iamToken : oauthToken;

        // If we still don't have a token AND we have a federationId, try to get a new IAM token.
        if ((token == null || token.isBlank()) && (federationId != null && !federationId.isBlank())) {
            if (repositoryId != null && !repositoryId.isBlank()) {
                log.info("Attempting to retrieve new IAM token automatically using federationId.");
                getAutoTokenUsingYC(repositoryId, authData);
                iamToken = authData.get("iamToken"); // Refresh from map
            } else {
                log.warn("Cannot automatically retrieve token: repositoryId is missing.");
            }
        }

        // Final evaluation of token to use
        String finalToken = (iamToken != null && !iamToken.isBlank()) ? iamToken : oauthToken;

        // Final validation for token and orgId
        if (finalToken == null || finalToken.isBlank()) {
            log.error("Authentication failed: A valid token (oauthToken or iamToken) is required and could not be obtained.");
            throw new BadRequestException(ERROR_YANDEX_TRACKER_AUTH_MISSING);
        }
        if (orgId == null || orgId.isBlank()) {
            log.error("Authentication failed: orgId is missing and must be provided by the user.");
            throw new BadRequestException(ERROR_YANDEX_TRACKER_AUTH_MISSING);
        }

        // Build headers
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));

        if (iamToken != null && !iamToken.isBlank()) {
            headers.set("Authorization", "Bearer " + iamToken);
        } else {
            headers.set("Authorization", "OAuth " + oauthToken);
        }
        headers.set("X-Cloud-Org-Id", orgId);

        return headers;
    }

    @Override
    public TaskInfo getTask(String baseUrl, Map<String, String> authData, String externalProjectId, String externalTaskId) {
        log.info("Fetching task {} from Yandex Tracker", externalTaskId);

        String url = baseUrl + "/v3/issues/" + externalTaskId;
        HttpHeaders headers = createHeaders(baseUrl, authData);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, entity, Map.class);
            Map<String, Object> issue = response.getBody();

            if (issue == null) {
                throw new NotFoundException(ERROR_YANDEX_TRACKER_TASK_NOT_FOUND);
            }

            String key = (String) issue.get("key");
            String summary = (String) issue.get("summary");
            String status = Optional.ofNullable((Map<String, Object>) issue.get("status"))
                    .map(s -> (String) s.get("display"))
                    .orElse("Unknown");
            String assigneeId = Optional.ofNullable((Map<String, Object>) issue.get("assignee"))
                    .map(a -> (String) a.get("id"))
                    .orElse(null);

            // Extract tags from the issue if they exist
            List<String> tags = Optional.ofNullable((List<?>) issue.get("tags"))
                    .map(tagList -> tagList.stream()
                            .map(Object::toString)
                            .collect(java.util.stream.Collectors.toList()))
                    .orElse(new ArrayList<>());

            return TaskInfo.builder()
                    .externalId(key != null ? key : externalTaskId)
                    .title(summary != null ? summary : "")
                    .description("")
                    .status(status)
                    .assigneeId(assigneeId)
                    .tags(tags)
                    .build();

        } catch (Exception e) {
             log.info("Error fetching task {} from Yandex Tracker", externalTaskId, e);
            if (e.getMessage() != null && e.getMessage().contains("404")) {
                throw new NotFoundException(ERROR_YANDEX_TRACKER_TASK_NOT_FOUND);
            }
            throw new RuntimeException("Failed to fetch task from Yandex Tracker", e);
        }
    }

    @Override
    public String createTask(String baseUrl, Map<String, String> authData, String externalProjectId, TaskCreateRequest request) {
        log.info("Creating task in Yandex Tracker queue: {}", externalProjectId);

        String url = baseUrl + "/v3/issues";
        HttpHeaders headers = createHeaders(baseUrl, authData);

        Map<String, Object> payload = new HashMap<>();

        String queueKey = authData.get("projectKey");
        if (queueKey == null) {
            queueKey = externalProjectId;
        }

        payload.put("queue", queueKey);
        payload.put("summary", request.getName());
        payload.put("type", "task");
        payload.put("description", request.getDescription() != null ? request.getDescription() : ""); // Убедимся, что поле всегда присутствует
        if (request.getTags() != null && !request.getTags().isEmpty()) {
            payload.put("tags", request.getTags());
        }

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> result = response.getBody();

            if (result == null || !result.containsKey("key")) {
                throw new RuntimeException("Invalid response from Yandex Tracker: missing 'key'");
            }

            String key = (String) result.get("key");
            log.info("Task created successfully: {}", key);
            return key;

        } catch (Exception e) {
            String safeToken = maskToken(authData.get("iamToken"));
            String safeOAuth = maskToken(authData.get("oauthToken"));

            log.error(
                    "Failed to create task in Yandex Tracker. Details:\n" +
                            "  URL: {}\n" +
                            "  Queue (externalProjectId): {}\n" +
                            "  IAM Token (masked): {}\n" +
                            "  OAuth Token (masked): {}\n" +
                            "  orgId: {}\n" +
                            "  federationId: {}\n" +
                            "  repositoryId: {}\n" +
                            "  Request summary: {}\n" +
                            "  Request description length: {}\n" +
                            "  Request tags: {}",
                    url,
                    externalProjectId,
                    safeToken,
                    safeOAuth,
                    authData.get("orgId"),
                    authData.get("federationId"),
                    authData.get("repositoryId"),
                    request.getName(),
                    request.getDescription() != null ? request.getDescription().length() : 0,
                    request.getTags()
            );

            // Логируем оригинальную ошибку
            log.error("Original exception:", e);

            throw new RuntimeException("Failed to create task in Yandex Tracker", e);
        }
    }

    /**
     * Маскирует токен, оставляя только первые 4 и последние 4 символа.
     * Пример: t1.cAbc...XyZ → t1.c***XyZ
     */
    private String maskToken(String token) {
        if (token == null || token.length() <= 8) {
            return token == null ? "null" : "***";
        }
        return token.substring(0, 4) + "***" + token.substring(token.length() - 4);
    }

    @Override
    public void updateTask(String baseUrl, Map<String, String> authData, String externalProjectId, String externalTaskId, TaskUpdateRequest request) {
        log.info("Updating task {} in Yandex Tracker", externalTaskId);

        String url = baseUrl + "/v3/issues/" + externalTaskId;
        HttpHeaders headers = createHeaders(baseUrl, authData);

        Map<String, Object> payload = new HashMap<>();
        if (request.getName() != null) {
            payload.put("summary", request.getName());
        }
        if (request.getDescription() != null) {
            payload.put("description", request.getDescription());
        }
        // Add tags if present
        if (request.getTags() != null) {
            payload.put("tags", request.getTags());
        }

        if (payload.isEmpty()) {
            return;
        }

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);

        try {
            restTemplate.exchange(url, HttpMethod.PATCH, entity, Void.class);
            log.info("Task {} updated successfully", externalTaskId);
        } catch (Exception e) {
             log.info("Error updating task {} in Yandex Tracker", externalTaskId, e);
            throw new RuntimeException("Failed to update task in Yandex Tracker", e);
        }
    }

    @Override
    public void deleteTask(String baseUrl, Map<String, String> authData, String externalProjectId, String externalTaskId) {
        throw new UnsupportedOperationException(
                "Yandex Tracker does not allow task deletion or status changes via API in this organization. " +
                        "Please close the task manually in the web interface."
        );
    }

    @Override
    public List<ProjectInfo> getAllProjects(String baseUrl, Map<String, String> authData) {
        log.info("Fetching all queues (projects) from Yandex Tracker");

        String url = baseUrl + "/v3/queues/_search";
        HttpHeaders headers = createHeaders(baseUrl, authData);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, entity, Map.class);
            Map<String, Object> body = response.getBody();

            if (body == null || !body.containsKey("queues")) {
                return Collections.emptyList();
            }

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> queues = (List<Map<String, Object>>) body.get("queues");

            return queues.stream()
                    .map(q -> ProjectInfo.builder()
                            .id((String) q.get("id"))
                            .name((String) q.get("name"))
                            .key((String) q.get("key"))
                            .build())
                    .collect(Collectors.toList());

        } catch (Exception e) {
             log.info("Error fetching queues from Yandex Tracker", e);
            throw new RuntimeException("Failed to fetch projects from Yandex Tracker", e);
        }
    }

// ... внутри класса YandexTrackerTaskTrackerClient ...

    private static final String YC_DEFAULT_DIR = System.getProperty("user.home") + File.separator + "yandex-cloud";
    private static final String YC_BIN_DIR = YC_DEFAULT_DIR + File.separator + "bin";
    private static final String YC_EXECUTABLE = isWindows()
            ? YC_BIN_DIR + File.separator + "yc.exe"
            : YC_BIN_DIR + File.separator + "yc";

    public Map<String, String> getAutoTokenUsingYC(String repositoryId, Map<String, String> authData) {
        String federationId = authData.get("federationId");
        if (federationId == null || federationId.isBlank()) {
             log.info("Federation ID is required for automatic token retrieval.");
            return authData;
        }

        clearYcCliState();

        try {
            String ycPath = ensureYcInstalled();
            if (ycPath == null) {
                return authData;
            }

            Path tempConfig = createTemporaryYcConfig(federationId);
            try {
                // Run 'yc init' with temporary config and auto-press Enter
                ProcessBuilder initPb = createYcProcessBuilder(tempConfig, ycPath, "init", "--federation-id=" + federationId);
                boolean initSuccess = executeProcessWithInput(initPb, "\n");
                if (!initSuccess) {
                     log.info("Failed to initialize yc CLI with federation ID: {}", federationId);
                    return authData;
                }

                // Get IAM token
                ProcessBuilder tokenPb = createYcProcessBuilder(tempConfig, ycPath, "iam", "create-token");
                List<String> output = executeProcessWithOutput(tokenPb);
                if (output == null || output.isEmpty()) {
                     log.info("Failed to retrieve token from 'yc iam create-token'");
                    return authData;
                }

                String token = extractLastNonEmptyLine(output);
                if (token != null && !token.isBlank()) {
                    log.info("Successfully obtained IAM token (length: {}) for federation: {}", token.length(), federationId);
                    authData.put("iamToken", token);

                    // Per user requirement, orgId should be provided by the user and not fetched from the cloud.
                    // Removed automatic fetching of organizationId.
                    // The orgId must be present in the initial authData provided by the user.

                    trackerSettingsService.updateTrackerAuthData(repositoryId, authData);
                } else {
                    log.info("Token output is empty or invalid. Full output: {}", output);
                }
                return authData;

            } finally {
                // Cleanup temp files
                try {
                    Files.deleteIfExists(tempConfig);
                    Files.deleteIfExists(tempConfig.getParent());
                } catch (IOException e) {
                     log.info("Failed to clean up temporary config directory: {}", e.getMessage());
                }
            }

        } catch (Exception e) {
             log.info("Error during automatic yc-based token retrieval", e);
            return authData;
        }
    }
    /**
     * Получает числовой organizationId из IAM API и сохраняет в authData.
     */
    private String fetchAndSaveOrganizationId(String iamToken, String repositoryId, Map<String, String> authData) {
        String url = "https://iam.api.cloud.yandex.net/iam/v1/userAccounts"; // ✅ БЕЗ ПРОБЕЛОВ!

        try {
            log.info("Fetching organizationId from IAM API...");
            log.debug("IAM API URL: {}", url);
            log.debug("Using IAM token prefix: {}",
                    iamToken != null ? iamToken.substring(0, Math.min(10, iamToken.length())) + "..." : "null");

            HttpHeaders headers = new HttpHeaders();
            headers.set("Authorization", "Bearer " + iamToken);
            headers.setAccept(List.of(MediaType.APPLICATION_JSON));

            HttpEntity<Void> entity = new HttpEntity<>(headers);

            long startTime = System.currentTimeMillis();
            ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, entity, Map.class);
            long duration = System.currentTimeMillis() - startTime;

            log.debug("IAM API request completed in {} ms with status: {}", duration, response.getStatusCode());

            Map<String, Object> body = response.getBody();
            if (body == null) {
                log.warn("IAM API returned empty body");
                return null;
            }

            log.trace("Full IAM API response body: {}", body);

            if (!body.containsKey("userAccounts")) {
                log.warn("IAM API response does not contain 'userAccounts' field. Full response keys: {}", body.keySet());
                return null;
            }

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> accounts = (List<Map<String, Object>>) body.get("userAccounts");
            if (accounts.isEmpty()) {
                log.warn("IAM API returned empty 'userAccounts' list");
                return null;
            }

            log.debug("Found {} user account(s)", accounts.size());
            Map<String, Object> account = accounts.get(0);
            log.trace("First user account details: {}", account);

            String orgId = (String) account.get("organizationId");
            if (orgId == null || orgId.isBlank()) {
                log.warn("organizationId is missing or empty in user account. Available fields: {}", account.keySet());
                return null;
            }

            log.info("Successfully fetched organizationId: {}", orgId);
            authData.put("orgId", orgId);
            trackerSettingsService.updateTrackerAuthData(repositoryId, authData);
            return orgId;

        } catch (Exception e) {
            log.error("Failed to fetch organizationId from IAM API (URL: {})", url, e);

            if (e instanceof org.springframework.web.client.HttpClientErrorException) {
                org.springframework.web.client.HttpClientErrorException httpEx =
                        (org.springframework.web.client.HttpClientErrorException) e;
                log.error("IAM API HTTP error response body: {}",
                        httpEx.getResponseBodyAsString());
            }

            return null;
        }
    }

    private String ensureYcInstalled() {
        File ycFile = new File(YC_EXECUTABLE);
        if (ycFile.exists() && ycFile.canExecute()) {
             log.info("yc CLI found at: {}", ycFile.getAbsolutePath());
            return ycFile.getAbsolutePath();
        }

        if (!isWindows()) {
             log.info("yc CLI not found and auto-install is only supported on Windows.");
            return null;
        }

        log.info("yc CLI not found. Attempting automatic installation...");
        try {
            installYcCli();
            if (ycFile.exists() && ycFile.canExecute()) {
                log.info("yc CLI successfully installed at: {}", ycFile.getAbsolutePath());
                return ycFile.getAbsolutePath();
            }
        } catch (Exception e) {
             log.info("Failed to auto-install yc CLI", e);
        }

         log.info("yc CLI installation failed. Please install manually from https://cloud.yandex.ru/docs/cli/operations/install-cli");
        return null;
    }

    private void installYcCli() throws IOException {
        Path binDir = Paths.get(YC_BIN_DIR);
        Files.createDirectories(binDir);

        // ✅ FIXED: removed trailing spaces!
        String downloadUrl = "https://storage.yandexcloud.net/yandexcloud-yc/release/windows/amd64/yc-windows-amd64.zip";
        Path zipPath = binDir.resolve("yc.zip");

        log.info("Downloading yc CLI from: {}", downloadUrl);
        try (InputStream in = new URL(downloadUrl).openStream()) {
            Files.copy(in, zipPath, StandardCopyOption.REPLACE_EXISTING);
        }

        log.info("Extracting yc CLI...");
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipPath))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().endsWith("yc.exe")) {
                    Path exePath = binDir.resolve("yc.exe");
                    Files.copy(zis, exePath, StandardCopyOption.REPLACE_EXISTING);
                    exePath.toFile().setExecutable(true);
                    break;
                }
            }
        }
        Files.deleteIfExists(zipPath);
         log.info("Temporary zip file deleted.");
    }

    private void clearYcCliState() {
        try {
            String userHome = System.getProperty("user.home");
            Path configDir;
            Path yaCache;

            if (isWindows()) {
                // Windows: %USERPROFILE%\.config\yandex-cloud\config.yaml
                // Но на Windows yc часто использует %APPDATA%\yandex-cloud или %USERPROFILE%\.config
                configDir = Paths.get(userHome, ".config", "yandex-cloud");
                yaCache = Paths.get(userHome, ".ya");
            } else {
                // Linux / macOS: ~/.config/yandex-cloud/config.yaml
                configDir = Paths.get(userHome, ".config", "yandex-cloud");
                yaCache = Paths.get(userHome, ".ya");
            }

            // Удаляем config.yaml
            Path configFile = configDir.resolve("config.yaml");
            if (Files.exists(configFile)) {
                Files.delete(configFile);
                 log.info("Deleted yc config file: {}", configFile);
            }

            // Удаляем весь каталог .ya (рекурсивно)
            if (Files.exists(yaCache)) {
                try (Stream<Path> paths = Files.walk(yaCache)) {
                    paths.sorted(Comparator.reverseOrder())
                            .map(Path::toFile)
                            .forEach(file -> {
                                if (!file.delete()) {
                                     log.info("Failed to delete file: {}", file.getAbsolutePath());
                                }
                            });
                }
                 log.info("Deleted yc OAuth cache: {}", yaCache);
            }

            log.info("Yandex Cloud CLI state fully cleared.");

        } catch (IOException e) {
             log.info("Failed to clear Yandex Cloud CLI state", e);
        }
    }

    private ProcessBuilder createYcProcessBuilder(Path configPath, String... args) {
        ProcessBuilder pb = new ProcessBuilder(args);
        Map<String, String> env = pb.environment();
        env.put("YC_CONFIG_PATH", configPath.toAbsolutePath().toString());
        env.put("YC_DISABLE_INTERACTIVE", "1"); // disable any interactive prompts
        pb.redirectErrorStream(true);
        return pb;
    }
    private Path createTemporaryYcConfig(String federationId) throws IOException {
        Path tempDir = Files.createTempDirectory("yc-config-");
        Path configPath = tempDir.resolve("config.yaml");

        // ✅ ПОЛНОСТЬЮ ПУСТОЙ КОНФИГ — yc сам создаст профиль при init
        String configContent = "current-profile: auto\n";

        Files.write(configPath, configContent.getBytes());
         log.info("Created minimal temporary yc config at: {}", configPath);
        return configPath;
    }

// === NEW: Execute with ProcessBuilder ===

    private boolean executeProcessWithInput(ProcessBuilder pb, String input) {
         log.info("Executing process with input: {}", String.join(" ", pb.command()));
        long start = System.currentTimeMillis();

        try {
            Process process = pb.start();

            if (input != null) {
                try (OutputStreamWriter writer = new OutputStreamWriter(process.getOutputStream())) {
                    writer.write(input);
                    writer.flush();
                     log.info("Sent to stdin: '{}'", input.replace("\n", "\\n"));
                }
            }

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append(System.lineSeparator());
                     log.info("CLI OUT: {}", line);
                }
            }

            boolean finished = process.waitFor(60, TimeUnit.SECONDS);
            int exitCode = process.exitValue();
            long duration = System.currentTimeMillis() - start;

             log.info("Process completed in {} ms with exit code: {}", duration, exitCode);

            if (!finished) {
                process.destroyForcibly();
                 log.info("Process timed out after 60 seconds and was killed");
                return false;
            }

            if (exitCode != 0) {
                 log.info("Process failed (exit code {}): {}\nFull output:\n{}",
                        exitCode, String.join(" ", pb.command()), output.toString().trim());
            }
            return exitCode == 0;

        } catch (Exception e) {
             log.info("Exception while executing process with input: {}", String.join(" ", pb.command()), e);
            return false;
        }
    }

    private List<String> executeProcessWithOutput(ProcessBuilder pb) {
         log.info("Executing process and capturing output: {}", String.join(" ", pb.command()));
        long start = System.currentTimeMillis();

        try {
            Process process = pb.start();

            List<String> output = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.add(line);
                     log.info("CLI OUT: {}", line);
                }
            }

            boolean finished = process.waitFor(60, TimeUnit.SECONDS);
            int exitCode = process.exitValue();
            long duration = System.currentTimeMillis() - start;

             log.info("Process completed in {} ms with exit code: {}", duration, exitCode);

            if (!finished) {
                process.destroyForcibly();
                 log.info("Process timed out after 60 seconds and was killed");
                return null;
            }

            if (exitCode != 0) {
                 log.info("Process failed (exit code {}): {}", exitCode, String.join(" ", pb.command()));
                return null;
            }

            return output;

        } catch (Exception e) {
             log.info("Exception while executing process with output capture: {}", String.join(" ", pb.command()), e);
            return null;
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }

    private String extractLastNonEmptyLine(List<String> lines) {
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i).trim();
            if (!line.isEmpty()) {
                return line;
            }
        }
        return null;
    }
}