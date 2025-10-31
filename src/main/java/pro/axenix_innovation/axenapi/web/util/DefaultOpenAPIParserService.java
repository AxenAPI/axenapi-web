package pro.axenix_innovation.axenapi.web.util;

import io.swagger.v3.oas.models.OpenAPI;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.OpenAPISpecParseException;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

/**
 * Default implementation of OpenAPIParserService using OpenAPIParser utility.
 */
@Service
public class DefaultOpenAPIParserService implements OpenAPIParserService {
    @Autowired
    private MessageHelper messageHelper;

    // Setter for manual injection in non-Spring contexts (e.g., SolidOpenAPITranslator)
    public void setMessageHelper(MessageHelper messageHelper) {
        this.messageHelper = messageHelper;
    }

    @Override
    public OpenAPI parse(String spec) throws OpenAPISpecParseException {
        return OpenAPIParser.parseSpecification(spec, messageHelper);
    }
}
