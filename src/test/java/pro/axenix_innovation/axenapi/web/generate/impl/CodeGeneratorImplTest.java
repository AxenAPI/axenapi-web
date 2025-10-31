package pro.axenix_innovation.axenapi.web.generate.impl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.MessageSource;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.model.ServiceInfo;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

public class CodeGeneratorImplTest {

    private MessageHelper messageHelper;

    @BeforeEach
    void setUp() {
        // Mock MessageHelper to provide messages for logging
        messageHelper = mock(MessageHelper.class);
        Mockito.when(messageHelper.getMessage(Mockito.anyString(), Mockito.any())).thenReturn("stub message");
        Mockito.when(messageHelper.getMessage(Mockito.any(AppCodeMessageKey.class), Mockito.any())).thenReturn("stub message");
    }

    @AfterEach
    void tearDown() {
        deleteDirectory(new File("out/Test Service"));
        deleteDirectory(new File("out/Test_Service"));
    }

    void deleteDirectory(File directory) {
        if (directory.exists()) {
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory()) {
                        deleteDirectory(file);
                    } else {
                        file.delete();
                    }
                }
            }
        }
        directory.delete();
    }


    @Test
    void testGenerateCode_withEmptyServiceInfoList() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);
        generator.generateCode(List.of(), "out/");
    }

    @Test
    void testGenerateCode_withNullServiceInfoList() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);
        try {
            generator.generateCode(null, "out/");
        } catch (Exception e) {
            throw new RuntimeException("Method threw exception on null list", e);
        }
    }

    @Test
    void testGenerateCode_withDirectoryEndingWithSlash() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);
        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.setName("Test Service");
        serviceInfo.setSpecificationPath("specs/api-docs.json");
        serviceInfo.setBrokerAddress("localhost:29092");
        serviceInfo.setPort("1234");

        generator.generateCode(List.of(serviceInfo), "out/");
    }

    @Test
    void testGenerateCode_withDirectoryWithoutSlash() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);
        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.setName("Test Service");
        serviceInfo.setSpecificationPath("specs/api-docs.json");
        serviceInfo.setBrokerAddress("localhost:29092");
        serviceInfo.setPort("1234");

        generator.generateCode(List.of(serviceInfo), "out");
    }

    @Test
    void testGenerateCode_withInvalidDirectory() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);
        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.setName("Invalid Service");
        serviceInfo.setSpecificationPath("nonexistent-spec.json");
        serviceInfo.setBrokerAddress("localhost:29092");
        serviceInfo.setPort("1234");

        generator.generateCode(List.of(serviceInfo), "invalid\\path");
    }

    @Test
    void testGenerateCode_createsDirectory() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);
        ServiceInfo serviceInfo = new ServiceInfo();
        serviceInfo.setName("MyService");
        serviceInfo.setSpecificationPath("path/to/spec.json");
        serviceInfo.setBrokerAddress("localhost:9092");
        serviceInfo.setPort("8080");

        String outputDir = "build/test-results/code-generator/";

        generator.generateCode(List.of(serviceInfo), outputDir);

        File expectedDir = new File(outputDir + "MyService");
        assertTrue(expectedDir.exists() && expectedDir.isDirectory());

        expectedDir.delete();
    }

    @Test
    void testGenerateCode_withNullServiceInfoList_shouldNotThrowAndPrintWarning() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);

        ByteArrayOutputStream outContent = new ByteArrayOutputStream();
        System.setOut(new PrintStream(outContent));

        generator.generateCode(null, "out/");

        String output = outContent.toString();
        assertFalse(output.isEmpty());
    }

    @Test
    void testGenerateCode_withEmptyServiceInfoList_shouldNotThrowAndPrintWarning() {
        CodeGeneratorImpl generator = new CodeGeneratorImpl(messageHelper);

        ByteArrayOutputStream outContent = new ByteArrayOutputStream();
        System.setOut(new PrintStream(outContent));

        generator.generateCode(Collections.emptyList(), "out/");

        String output = outContent.toString();
        assertFalse(output.isEmpty());
    }

}
