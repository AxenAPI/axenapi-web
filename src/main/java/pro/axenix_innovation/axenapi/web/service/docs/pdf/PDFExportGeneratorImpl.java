package pro.axenix_innovation.axenapi.web.service.docs.pdf;

import com.openhtmltopdf.extend.FSSupplier;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.config.ExportConfig;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.service.docs.ExportConstants;
import pro.axenix_innovation.axenapi.web.service.docs.html.HTMLExportGenerator;

import javax.validation.constraints.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.UUID;

/**
 * Реализация генератора PDF-документации.
 * Использует HTMLExportGenerator для подготовки HTML и конвертирует его в PDF.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class PDFExportGeneratorImpl implements PDFExportGenerator {

    private final HTMLExportGenerator htmlExportGenerator;
    private final ExportConfig exportConfig;

    @Override
    public String generate(@NotNull String taskId, @NotNull EventGraphFacade eventGraph, @NotNull Collection<UUID> serviceIds) {
        Path pdfPath = Path.of(exportConfig.getBasePath() + taskId + "/" + ExportConstants.DOC_PDF);
        if (Files.exists(pdfPath)) {
            log.info(ExportConstants.LOG_EXISTS_TEMPLATE, "PDF", taskId);
            return pdfPath.toAbsolutePath().toString();
        }

        // 1. Генерируем HTML с помощью HTMLExportGenerator
        String htmlFilePath = htmlExportGenerator.generate(taskId, eventGraph, serviceIds);
        Path htmlPath = Path.of(htmlFilePath);

        // 2. Определяем путь для PDF-файла
        // pdfPath уже определен выше

        // 3. Конвертируем HTML в PDF
        htmlToPdf(htmlPath, pdfPath);

        return pdfPath.toAbsolutePath().toString();
    }

    /**
     * Конвертирует HTML-файл в формат PDF с использованием PdfRendererBuilder.
     *
     * @param in  путь к входному HTML-файлу
     * @param out путь к выходному PDF-файлу
     * @throws RuntimeException в случае ошибок ввода-вывода
     */
    private void htmlToPdf(Path in, Path out) {
        try (var writer = Files.newOutputStream(out)) {
            var pdfBuilder = new PdfRendererBuilder();
            pdfBuilder.withUri(in.toUri().toString());
            pdfBuilder.toStream(writer);

            FSSupplier<InputStream> fontSupplier = () ->
                getClass().getResourceAsStream(ExportConstants.FONT_ARIAL_PATH);

            pdfBuilder.useFont(
                fontSupplier,
                ExportConstants.FONT_ARIAL_NAME,
                400,
                BaseRendererBuilder.FontStyle.NORMAL,
                true
            );
            pdfBuilder.run();
        } catch (IOException io) {
            log.error("Error converting HTML to PDF", io);
            throw new RuntimeException(io);
        }
    }
}
