package pro.axenix_innovation.axenapi.web.service;

import pro.axenix_innovation.axenapi.web.model.BranchInfo;

import java.util.List;

public interface BranchService {
    /**
     * Запрос информации по веткам репозитория документации, без обновления состояния remote (`fetch`)
     * @return список веток
     */
    List<BranchInfo> getLocalBranches();

    List<BranchInfo> getBranches();
    
    String getCurrentBranch();
    void setCurrentBranch(String branch);
}
