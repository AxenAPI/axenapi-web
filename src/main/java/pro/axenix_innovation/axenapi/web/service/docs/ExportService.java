package pro.axenix_innovation.axenapi.web.service.docs;

import org.springframework.core.io.Resource;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.GenerateDocxPost200Response;
import pro.axenix_innovation.axenapi.web.model.GenerateMarkdownPost200Response;
import pro.axenix_innovation.axenapi.web.model.GeneratePdfPost200Response;

import javax.validation.constraints.NotNull;
import java.util.Collection;
import java.util.UUID;

// todo: на рефакторинг, текущая реализация - поддержка текущего контракта
public interface ExportService {

    GenerateMarkdownPost200Response generateMd(@NotNull EventGraphFacade eventGraph, @NotNull Collection<UUID> serviceIds);

    GenerateDocxPost200Response generateDocx(@NotNull EventGraphFacade eventGraph, @NotNull Collection<UUID> serviceIds);

    GeneratePdfPost200Response generatePdf(@NotNull EventGraphFacade eventGraph, @NotNull Collection<UUID> serviceIds);

    /**
     * Подготовка ресурса содержащего ссылку на скачивание сгенерированной документации
     * @param exportType формат сгенерированного документа
     * @param taskId идентификатор задачи генерации
     * @return ресурс содержащий файл документации
     */
    Resource export(ExportType exportType, String taskId);

    enum ExportType {
        docx,
        pdf,
        markdown
    }
}
