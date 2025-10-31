package pro.axenix_innovation.axenapi.web.util;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.service.BranchService;

import java.util.List;

/**
 * Утилитарный класс для обработки получения веток с fallback
 */
@Component
@RequiredArgsConstructor
public class BranchServiceFallbackUtil {

    private final BranchService branchService;

    /**
     * Выполняет получение веток с fallback на локальные при ошибках
     */
    public List<BranchInfo> getBranchesWithFallback() {
        try {
            return branchService.getBranches();
        } catch (Exception e) {
            // Исключения BadRequest, NotFound и Authorization должны быть выброшены дальше
            if (isExceptionThatShouldBeThrown(e)) {
                throw e;
            }

            // Для остальных исключений используем fallback
            org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(this.getClass());
            log.warn("Failed to get all branches (possibly due to connection issues), falling back to local branches only: {}", e.getMessage());
            return branchService.getLocalBranches();
        }
    }

    /**
     * Проверяет, является ли исключение тем, которое должно быть выброшено дальше
     */
    private boolean isExceptionThatShouldBeThrown(Exception e) {
        return e instanceof pro.axenix_innovation.axenapi.web.exception.BadRequestException ||
               e instanceof pro.axenix_innovation.axenapi.web.exception.NotFoundException ||
               e instanceof pro.axenix_innovation.axenapi.web.exception.git.GitBranchesException ||
               e instanceof pro.axenix_innovation.axenapi.web.exception.git.GitAuthorizationException;
    }


}