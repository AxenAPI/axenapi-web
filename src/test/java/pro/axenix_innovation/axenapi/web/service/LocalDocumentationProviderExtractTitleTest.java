package pro.axenix_innovation.axenapi.web.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.lang.reflect.Method;

class LocalDocumentationProviderExtractTitleTest {

    @Test
    void testExtractTitleFromMarkdown_SimpleHeader() throws Exception {
        LocalDocumentationProvider provider = new LocalDocumentationProvider(null, null, null, null, null);
        Method method = LocalDocumentationProvider.class.getDeclaredMethod("extractTitleFromMarkdown", String.class);
        method.setAccessible(true);
        
        String content = "# Заголовок\n\nТекст документа.";
        String result = (String) method.invoke(provider, content);
        assertEquals("Заголовок", result);
    }

    @Test
    void testExtractTitleFromMarkdown_HeaderWithSpaces() throws Exception {
        LocalDocumentationProvider provider = new LocalDocumentationProvider(null, null, null, null, null);
        Method method = LocalDocumentationProvider.class.getDeclaredMethod("extractTitleFromMarkdown", String.class);
        method.setAccessible(true);
        
        String content = "#  Заголовок с пробелами  \n\nТекст документа.";
        String result = (String) method.invoke(provider, content);
        assertEquals("Заголовок с пробелами", result);
    }

    @Test
    void testExtractTitleFromMarkdown_MultilineHeader() throws Exception {
        LocalDocumentationProvider provider = new LocalDocumentationProvider(null, null, null, null, null);
        Method method = LocalDocumentationProvider.class.getDeclaredMethod("extractTitleFromMarkdown", String.class);
        method.setAccessible(true);
        
        String content = "# Заголовок\nВторая строка\n\n# Другой заголовок";
        String result = (String) method.invoke(provider, content);
        assertEquals("Заголовок", result);
    }

    @Test
    void testExtractTitleFromMarkdown_NoHeader() throws Exception {
        LocalDocumentationProvider provider = new LocalDocumentationProvider(null, null, null, null, null);
        Method method = LocalDocumentationProvider.class.getDeclaredMethod("extractTitleFromMarkdown", String.class);
        method.setAccessible(true);
        
        String content = "Только текст документа.\nБез заголовка.";
        String result = (String) method.invoke(provider, content);
        assertNull(result);
    }

    @Test
    void testExtractTitleFromMarkdown_HeaderWithSpecialChars() throws Exception {
        LocalDocumentationProvider provider = new LocalDocumentationProvider(null, null, null, null, null);
        Method method = LocalDocumentationProvider.class.getDeclaredMethod("extractTitleFromMarkdown", String.class);
        method.setAccessible(true);
        
        String content = "# Заголовок с # символами\n\nТекст документа.";
        String result = (String) method.invoke(provider, content);
        assertEquals("Заголовок с # символами", result);
    }

    @Test
    void testExtractTitleFromMarkdown_Level2HeaderIgnored() throws Exception {
        LocalDocumentationProvider provider = new LocalDocumentationProvider(null, null, null, null, null);
        Method method = LocalDocumentationProvider.class.getDeclaredMethod("extractTitleFromMarkdown", String.class);
        method.setAccessible(true);
        
        String content = "## Заголовок второго уровня\n\nТекст документа.";
        String result = (String) method.invoke(provider, content);
        assertNull(result);
    }

    @Test
    void testExtractTitleFromMarkdown_Level1HeaderAccepted() throws Exception {
        LocalDocumentationProvider provider = new LocalDocumentationProvider(null, null, null, null, null);
        Method method = LocalDocumentationProvider.class.getDeclaredMethod("extractTitleFromMarkdown", String.class);
        method.setAccessible(true);
        
        String content = "# Заголовок первого уровня\n\nТекст документа.";
        String result = (String) method.invoke(provider, content);
        assertEquals("Заголовок первого уровня", result);
    }
}