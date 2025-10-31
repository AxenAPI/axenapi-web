package pro.axenix_innovation.axenapi.web.util;

import pro.axenix_innovation.axenapi.web.exception.eventGraph.OpenAPISpecParseException;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.UUID;

/**
 * Static compatibility wrapper for SOLID-based OpenAPI translation.
 * Use in place of legacy OpenAPITranslator for tests and legacy code.
 */
public class SolidOpenAPITranslator {

    public static EventGraphFacade parseOPenAPI(String specification, MessageHelper messageHelper) throws OpenAPISpecParseException {
        DefaultOpenAPIParserService defaultOpenAPIParserService = new DefaultOpenAPIParserService();
        defaultOpenAPIParserService.setMessageHelper(messageHelper); // Manually set for static context
        OpenAPIToEventGraphFacade facade = new OpenAPIToEventGraphFacade(defaultOpenAPIParserService, new DefaultEventGraphBuilder());
        return facade.fromSpec(specification);
    }

    public static EventGraphFacade parseOPenAPI(String specification, UUID serviceNodeId, MessageHelper messageHelper) throws OpenAPISpecParseException {
        DefaultOpenAPIParserService defaultOpenAPIParserService = new DefaultOpenAPIParserService();
        defaultOpenAPIParserService.setMessageHelper(messageHelper); // Manually set for static context
        OpenAPIToEventGraphFacade facade = new OpenAPIToEventGraphFacade(defaultOpenAPIParserService, new DefaultEventGraphBuilder());
        return facade.fromSpec(specification, serviceNodeId);
    }
}
