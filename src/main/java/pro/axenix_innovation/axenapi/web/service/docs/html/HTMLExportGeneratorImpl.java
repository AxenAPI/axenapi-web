package pro.axenix_innovation.axenapi.web.service.docs.html;

import com.vladsch.flexmark.ext.attributes.AttributesExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.data.MutableDataSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.config.ExportConfig;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.service.docs.ExportConstants;
import pro.axenix_innovation.axenapi.web.service.docs.md.MDExportGenerator;

import javax.validation.constraints.NotNull;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Реализация генератора HTML-документации.
 * Использует MDExportGenerator для подготовки Markdown и конвертирует его в HTML.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class HTMLExportGeneratorImpl implements HTMLExportGenerator {

    private final MDExportGenerator mdExportGenerator;
    private final ExportConfig exportConfig;

    @Override
    public String generate(@NotNull String taskId, @NotNull EventGraphFacade eventGraph, @NotNull Collection<UUID> serviceIds) {
        Path htmlPath = Path.of(exportConfig.getBasePath() + taskId + "/" + ExportConstants.DOC_HTML);
        if (Files.exists(htmlPath)) {
            log.info(ExportConstants.LOG_EXISTS_TEMPLATE, "HTML", taskId);
            return htmlPath.toAbsolutePath().toString();
        }

        // 1. Генерируем Markdown с помощью MDExportGenerator
        String mdFilePath = mdExportGenerator.generate(taskId, eventGraph, serviceIds);
        Path mdPath = Path.of(mdFilePath);
        
        // 2. Определяем путь для HTML-файла
        // htmlPath уже определен выше
        
        // 3. Конвертируем MD в HTML
        mdToHtml(mdPath, htmlPath);
        
        return htmlPath.toAbsolutePath().toString();
    }

    /**
     * Конвертирует Markdown-файл в формат HTML с использованием Flexmark.
     * Оборачивает результат в XHTML-структуру.
     *
     * @param in  путь к входному MD-файлу
     * @param out путь к выходному HTML-файлу
     * @throws RuntimeException в случае ошибок ввода-вывода
     */
    private void mdToHtml(Path in, Path out) {
        var options = new MutableDataSet();
        options.set(Parser.EXTENSIONS, List.of(
            TablesExtension.create(),
            AttributesExtension.create()
        ));
        
        var parser = Parser.builder(options).build();
        var renderer = HtmlRenderer.builder(options).build();

        try (
            var reader = Files.newBufferedReader(in, StandardCharsets.UTF_8);
            var writer = Files.newBufferedWriter(out, StandardCharsets.UTF_8)
        ) {
            var document = parser.parseReader(reader);

            wrapXHTMLBeforeBody(writer);
            renderer.render(document, writer);
            wrapXHTMLAfterBody(writer);
        } catch (IOException io) {
            log.error("Error converting Markdown to HTML", io);
            throw new RuntimeException(io);
        }
    }

    /**
     * Записывает начало XHTML-документа (заголовок, стили) в BufferedWriter.
     *
     * @param writer поток записи
     * @throws IOException в случае ошибок записи
     */
    private void wrapXHTMLBeforeBody(BufferedWriter writer) throws IOException {
        writer.write("""
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN"
                "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
            <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                    <title></title>
                    <style>
                        @page {
                            @bottom-right {
                              content: "Стр. " counter(page) " из " counter(pages);
                              font-family: Arial;
                              font-size: 11pt;
                              color: #555;
                            }
                        }
                        body {
                          font-family: Arial;
                          font-size: 11pt;
                        }
                        table {
                          border-collapse: collapse;
                          width: 100%;
                        }
                        table, th, td {
                          border: 1px solid black;
                        }
                        th, td {
                          padding: 8px;
                          text-align: left;
                        }
                        .page-break {
                          display: block;
                          page-break-after: always;
                          page-break-before: always;
                          height: 0;
                          margin: 0;
                          padding: 0;
                          border: none;
                        }
                      </style>
                </head>
                <body>
            """);
    }

    /**
     * Записывает завершение XHTML-документа в BufferedWriter.
     *
     * @param writer поток записи
     * @throws IOException в случае ошибок записи
     */
    private void wrapXHTMLAfterBody(BufferedWriter writer) throws IOException {
        writer.write("""
                        </body>
                </html>
                """);
    }
}
