package pro.axenix_innovation.axenapi.web.service.git;

/**
 * todo: Можно удалить после перевода GitCommandService на поддержку данных режимов
 */
public interface GitCommandServiceProvider {
    void checkoutBranch(String branchName);
}
