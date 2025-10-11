package pro.axenix_innovation.axenapi.web.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;
import pro.axenix_innovation.axenapi.web.service.DownloadService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
public class AxenAPIDownloadController implements DownloadApi{

    private final MessageHelper messageHelper;
    private final DownloadService downloadService;

    @Override
    public ResponseEntity downloadDocxFileIdDocxGet(String fileId) {
        log.info(messageHelper.getMessage("axenapi.info.received.req.download.docx.spec", fileId));

        byte[] docxBytes = downloadService.getDocxFileBytes(fileId);
        ByteArrayResource resource = new ByteArrayResource(docxBytes);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileId + ".docx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .contentLength(docxBytes.length)
                .body(resource);
    }

    @Override
    public ResponseEntity downloadPdfFileIdPdfGet(String fileId) {
        log.info(messageHelper.getMessage("axenapi.info.received.req.download.pdf.spec", fileId));

        byte[] pdfBytes = downloadService.getPdfFileBytes(fileId);
        ByteArrayResource resource = new ByteArrayResource(pdfBytes);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileId + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdfBytes.length)
                .body(resource);
    }

    @Override
    @Transactional(readOnly = true)
    public ResponseEntity downloadMarkdownFileIdMdGet(String fileId) {
        log.info(messageHelper.getMessage("axenapi.info.received.req.download.md.spec", fileId));

        byte[] markdownBytes = downloadService.getMarkdownFileBytes(fileId);
        ByteArrayResource resource = new ByteArrayResource(markdownBytes);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileId + ".md\"")
                .contentType(MediaType.parseMediaType("text/markdown"))
                .body(resource);
    }

    @Override
    public ResponseEntity downloadSpecsFileIdJsonGet(String fileId) {
        byte[] jsonBytes = downloadService.getJsonSpecBytes(fileId);
        ByteArrayResource resource = new ByteArrayResource(jsonBytes);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileId + ".json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(resource);
    }

    @Override
    public ResponseEntity downloadSpecsFileIdYamlGet(String fileId) {
        byte[] yamlBytes = downloadService.getYamlSpecBytes(fileId);
        ByteArrayResource resource = new ByteArrayResource(yamlBytes);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileId + ".yaml\"")
                .contentType(MediaType.parseMediaType("application/x-yaml"))
                .body(resource);
    }
}
