package pro.axenix_innovation.axenapi.web.service.docs.docx;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.docx4j.convert.in.xhtml.XHTMLImporterImpl;
import org.docx4j.jaxb.Context;
import org.docx4j.openpackaging.exceptions.Docx4JException;
import org.docx4j.openpackaging.packages.WordprocessingMLPackage;
import org.docx4j.openpackaging.parts.WordprocessingML.FooterPart;
import org.docx4j.wml.*;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.config.ExportConfig;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.service.docs.ExportConstants;
import pro.axenix_innovation.axenapi.web.service.docs.html.HTMLExportGenerator;

import javax.validation.constraints.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.UUID;

/**
 * Реализация генератора DOCX-документации.
 * Использует HTMLExportGenerator для подготовки HTML и конвертирует его в DOCX.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class DOCXExportGeneratorImpl implements DOCXExportGenerator {

    private final HTMLExportGenerator htmlExportGenerator;
    private final ExportConfig exportConfig;

    @Override
    public String generate(@NotNull String taskId, @NotNull EventGraphFacade eventGraph, @NotNull Collection<UUID> serviceIds) {
        Path docxPath = Path.of(exportConfig.getBasePath() + taskId + "/" + ExportConstants.DOC_DOCX);
        if (Files.exists(docxPath)) {
            log.info(ExportConstants.LOG_EXISTS_TEMPLATE, "DOCX", taskId);
            return docxPath.toAbsolutePath().toString();
        }

        // 1. Генерируем HTML с помощью HTMLExportGenerator
        String htmlFilePath = htmlExportGenerator.generate(taskId, eventGraph, serviceIds);
        Path htmlPath = Path.of(htmlFilePath);

        // 2. Определяем путь для DOCX-файла
        // docxPath уже определен выше

        // 3. Конвертируем HTML в DOCX
        htmlToDocx(htmlPath, docxPath);

        return docxPath.toAbsolutePath().toString();
    }

    /**
     * Конвертирует HTML-файл в формат DOCX.
     *
     * @param in  путь к входному HTML-файлу
     * @param out путь к выходному DOCX-файлу
     * @throws RuntimeException в случае ошибок ввода-вывода или конвертации
     */
    private void htmlToDocx(Path in, Path out) {
        try {
            // 1. Создаём пустой DOCX
            var wordMLPackage = WordprocessingMLPackage.createPackage();

            // 2. Импортёр XHTML
            var importer = new XHTMLImporterImpl(wordMLPackage);
            var content = importer.convert(in.toUri().toURL());

            // 3. Очищаем основной документ и добавляем сгенерированный контент
            wordMLPackage.getMainDocumentPart().getContent().clear();
            wordMLPackage.getMainDocumentPart().getContent().addAll(content);

            // 4. Добавляем нижний колонтитул с пагинацией (кроме первой страницы)
            addFooterWithPagination(wordMLPackage);

            // 5. Сохраняем DOCX на диск
            wordMLPackage.save(out.toFile());
        } catch (IOException | Docx4JException ex) {
            log.error("Error converting HTML to DOCX", ex);
            throw new RuntimeException(ex);
        }
    }

    /**
     * Добавляет нижний колонтитул с пагинацией "Стр. X из Y".
     * Колонтитул не отображается на первой (титульной) странице.
     */
    private void addFooterWithPagination(WordprocessingMLPackage wordMLPackage) throws Docx4JException {
        ObjectFactory factory = Context.getWmlObjectFactory();
        FooterPart footerPart = new FooterPart();
        footerPart.setPackage(wordMLPackage);

        // Создаем контейнер для колонтитула
        Ftr ftr = factory.createFtr();
        footerPart.setJaxbElement(ftr);

        // Создаем параграф с выравниванием по правому краю
        P p = factory.createP();
        PPr pPr = factory.createPPr();
        Jc jc = factory.createJc();
        jc.setVal(JcEnumeration.RIGHT);
        pPr.setJc(jc);
        p.setPPr(pPr);

        // Добавляем текст и поля пагинации
        addText(p, "Стр. ", factory);
        addField(p, " PAGE ", factory);
        addText(p, " из ", factory);
        addField(p, " NUMPAGES ", factory);

        ftr.getContent().add(p);

        // Регистрируем часть колонтитула в документе
        var relationship = wordMLPackage.getMainDocumentPart().addTargetPart(footerPart);

        // Настройка секции для скрытия колонтитула на первой странице
        SectPr sectPr = wordMLPackage.getMainDocumentPart().getJaxbElement().getBody().getSectPr();
        if (sectPr == null) {
            sectPr = factory.createSectPr();
            wordMLPackage.getMainDocumentPart().getJaxbElement().getBody().setSectPr(sectPr);
        }

        // 1. Указываем, что первая страница отличается (Title Page)
        BooleanDefaultTrue titlePage = factory.createBooleanDefaultTrue();
        titlePage.setVal(true);
        sectPr.setTitlePg(titlePage);

        // 2. Добавляем ссылку на колонтитул для всех страниц (DEFAULT)
        FooterReference footerReference = factory.createFooterReference();
        footerReference.setId(relationship.getId());
        footerReference.setType(HdrFtrRef.DEFAULT);
        sectPr.getEGHdrFtrReferences().add(footerReference);

        // Примечание: так как мы НЕ добавили FooterReference с типом FIRST, 
        // на первой странице колонтитул будет пустым.
    }

    private void addText(P p, String value, ObjectFactory factory) {
        R run = factory.createR();
        Text text = factory.createText();
        text.setValue(value);
        text.setSpace("preserve");
        run.getContent().add(text);
        p.getContent().add(run);
    }

    private void addField(P p, String fieldInstruction, ObjectFactory factory) {
        R run = factory.createR();
        
        FldChar begin = factory.createFldChar();
        begin.setFldCharType(STFldCharType.BEGIN);
        run.getContent().add(begin);

        Text instr = factory.createText();
        instr.setValue(fieldInstruction);
        instr.setSpace("preserve");
        run.getContent().add(factory.createRInstrText(instr));

        FldChar end = factory.createFldChar();
        end.setFldCharType(STFldCharType.END);
        run.getContent().add(end);
        
        p.getContent().add(run);
    }
}
