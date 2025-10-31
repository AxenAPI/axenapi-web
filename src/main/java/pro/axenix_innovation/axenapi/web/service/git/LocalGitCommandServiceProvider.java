package pro.axenix_innovation.axenapi.web.service.git;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
@Profile("local")
public class LocalGitCommandServiceProvider implements GitCommandServiceProvider{

    private final GitCommandService gitCommandService;

    @Override
    public void checkoutBranch(String branchName) {
        gitCommandService.checkout(branchName);
    }
}
