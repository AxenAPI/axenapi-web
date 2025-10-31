package pro.axenix_innovation.axenapi.web.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Конфигурация экспорта документации.
 */
@Configuration
@Getter
public class ExportConfig {

    /**
     * Базовый путь для генерируемых файлов.
     */
    @Value("${axenapi.export.base-path:./data/generated/}")
    private String basePath;

}
