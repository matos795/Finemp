package com.finemp.accounting.classification.importing;

import static com.finemp.accounting.classification.importing.GestaoClassificationImportException.Reason.*;

import com.finemp.accounting.fileimport.AccountingFileImportLimits;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.springframework.stereotype.Component;

@Component
public final class GestaoPlanoQWorkbookReader {
    private static final String WORKBOOK = "xl/workbook.xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String SHARED_STRINGS = "xl/sharedStrings.xml";
    private static final Set<String> REQUIRED_HEADERS =
            Set.of("N_CONTARESUMIDA", "DRE", "DRE ABERTA", "EBITDA");
    private static final int MAX_XML_ENTRY_BYTES = 16 * 1024 * 1024;
    private static final int MAX_XML_TOTAL_BYTES = 32 * 1024 * 1024;
    private static final int MAX_WORKSHEETS = 64;
    private static final int MAX_ROWS = 10_000;
    private static final int HEADER_SEARCH_ROWS = 20;

    public GestaoPlanoQWorkbook read(byte[] content) {
        var entries = extractXmlEntries(content);
        byte[] workbookXml = entries.get(WORKBOOK);
        byte[] relationshipsXml = entries.get(WORKBOOK_RELS);
        if (workbookXml == null || relationshipsXml == null) {
            throw failure(INVALID_FILE, "O arquivo não é um workbook Excel OOXML válido.");
        }

        String relationshipId = planoRelationshipId(workbookXml);
        String sheetPath = planoSheetPath(relationshipsXml, relationshipId);
        byte[] sheetXml = entries.get(sheetPath);
        if (sheetXml == null) {
            throw failure(INVALID_LAYOUT, "A aba Plano não pôde ser lida.");
        }

        var sharedStrings = parseSharedStrings(entries.get(SHARED_STRINGS));
        return new GestaoPlanoQWorkbook(parsePlano(sheetXml, sharedStrings));
    }

    private Map<String, byte[]> extractXmlEntries(byte[] content) {
        if (content == null || content.length == 0
                || content.length > AccountingFileImportLimits.MAX_FILE_BYTES) {
            throw failure(RESOURCE_LIMIT, "Arquivo vazio ou acima do limite permitido.");
        }

        var result = new HashMap<String, byte[]>();
        int total = 0;
        int worksheets = 0;
        boolean sawZipEntry = false;

        try (var zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                sawZipEntry = true;
                if (entry.isDirectory()) {
                    continue;
                }
                String name = safeZipPath(entry.getName());
                boolean worksheet = name.startsWith("xl/worksheets/") && name.endsWith(".xml");
                boolean wanted = name.equals(WORKBOOK)
                        || name.equals(WORKBOOK_RELS)
                        || name.equals(SHARED_STRINGS)
                        || worksheet;
                if (worksheet && ++worksheets > MAX_WORKSHEETS) {
                    throw failure(RESOURCE_LIMIT, "O workbook possui abas demais para este importador.");
                }

                ByteArrayOutputStream bytes = wanted ? new ByteArrayOutputStream() : null;
                byte[] buffer = new byte[8192];
                int read;
                int entryBytes = 0;
                while ((read = zip.read(buffer)) >= 0) {
                    if (read == 0) continue;
                    entryBytes += read;
                    total += read;
                    if (entryBytes > MAX_XML_ENTRY_BYTES || total > MAX_XML_TOTAL_BYTES) {
                        throw failure(RESOURCE_LIMIT, "O conteúdo descompactado excede o limite permitido.");
                    }
                    if (bytes != null) {
                        bytes.write(buffer, 0, read);
                    }
                }
                if (bytes != null) {
                    result.put(name, bytes.toByteArray());
                }
            }
        } catch (GestaoClassificationImportException known) {
            throw known;
        } catch (IOException invalid) {
            throw failure(INVALID_FILE, "Não foi possível abrir o workbook.");
        }

        if (!sawZipEntry) {
            throw failure(INVALID_FILE, "O arquivo não é um workbook Excel OOXML válido.");
        }
        return result;
    }

    private String safeZipPath(String raw) {
        String name = raw == null ? "" : raw.replace('\\', '/');
        if (name.startsWith("/") || name.contains("../") || name.contains("/..")) {
            throw failure(INVALID_FILE, "Workbook com caminho interno inválido.");
        }
        return name;
    }

    private String planoRelationshipId(byte[] workbookXml) {
        try {
            XMLStreamReader xml = xml(workbookXml);
            while (xml.hasNext()) {
                if (xml.next() != XMLStreamConstants.START_ELEMENT
                        || !"sheet".equals(xml.getLocalName())) {
                    continue;
                }
                String name = attribute(xml, "name");
                if (!"Plano".equalsIgnoreCase(name == null ? "" : name.strip())) {
                    continue;
                }
                String relationshipId = attribute(xml, "id");
                if (relationshipId == null || relationshipId.isBlank()) {
                    break;
                }
                return relationshipId;
            }
        } catch (XMLStreamException invalid) {
            throw failure(INVALID_FILE, "Metadados do workbook inválidos.");
        }
        throw failure(INVALID_LAYOUT, "O arquivo não contém a aba Plano.");
    }

    private String planoSheetPath(byte[] relationshipsXml, String relationshipId) {
        try {
            XMLStreamReader xml = xml(relationshipsXml);
            while (xml.hasNext()) {
                if (xml.next() != XMLStreamConstants.START_ELEMENT
                        || !"Relationship".equals(xml.getLocalName())) {
                    continue;
                }
                if (!relationshipId.equals(attribute(xml, "Id"))) {
                    continue;
                }
                String target = attribute(xml, "Target");
                if (target == null || target.isBlank()) {
                    break;
                }
                String normalized = target.replace('\\', '/');
                while (normalized.startsWith("/")) normalized = normalized.substring(1);
                if (normalized.startsWith("xl/")) normalized = normalized.substring(3);
                if (normalized.contains("../") || normalized.contains("/..")) {
                    throw failure(INVALID_FILE, "Workbook com relacionamento interno inválido.");
                }
                return "xl/" + normalized;
            }
        } catch (XMLStreamException invalid) {
            throw failure(INVALID_FILE, "Relacionamentos do workbook inválidos.");
        }
        throw failure(INVALID_LAYOUT, "A aba Plano não possui relacionamento válido.");
    }

    private List<String> parseSharedStrings(byte[] xmlBytes) {
        if (xmlBytes == null) {
            return List.of();
        }
        var values = new ArrayList<String>();
        try {
            XMLStreamReader xml = xml(xmlBytes);
            StringBuilder current = null;
            while (xml.hasNext()) {
                int event = xml.next();
                if (event == XMLStreamConstants.START_ELEMENT && "si".equals(xml.getLocalName())) {
                    current = new StringBuilder();
                } else if (event == XMLStreamConstants.START_ELEMENT
                        && "t".equals(xml.getLocalName()) && current != null) {
                    current.append(xml.getElementText());
                } else if (event == XMLStreamConstants.END_ELEMENT
                        && "si".equals(xml.getLocalName()) && current != null) {
                    values.add(current.toString());
                    current = null;
                }
            }
        } catch (XMLStreamException invalid) {
            throw failure(INVALID_FILE, "Tabela de textos do workbook inválida.");
        }
        return values;
    }

    private List<GestaoPlanoQRow> parsePlano(byte[] sheetXml, List<String> sharedStrings) {
        Map<String, Integer> headerColumns = null;
        var rows = new ArrayList<GestaoPlanoQRow>();
        Map<Integer, String> current = null;
        int currentRow = 0;
        String cellType = null;
        int cellColumn = -1;
        String cellValue = null;
        StringBuilder inline = null;

        try {
            XMLStreamReader xml = xml(sheetXml);
            while (xml.hasNext()) {
                int event = xml.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    switch (xml.getLocalName()) {
                        case "row" -> {
                            current = new LinkedHashMap<>();
                            currentRow = integer(attribute(xml, "r"), currentRow + 1);
                        }
                        case "c" -> {
                            cellType = attribute(xml, "t");
                            cellColumn = columnIndex(attribute(xml, "r"));
                            cellValue = null;
                            inline = new StringBuilder();
                        }
                        case "v" -> {
                            if (current != null && cellColumn >= 0) {
                                cellValue = xml.getElementText();
                            }
                        }
                        case "t" -> {
                            if (current != null && cellColumn >= 0) {
                                inline.append(xml.getElementText());
                            }
                        }
                        default -> { }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    if ("c".equals(xml.getLocalName()) && current != null && cellColumn >= 0) {
                        current.put(cellColumn, cellText(cellType, cellValue, inline.toString(), sharedStrings));
                        cellType = null;
                        cellColumn = -1;
                        cellValue = null;
                        inline = null;
                    } else if ("row".equals(xml.getLocalName()) && current != null) {
                        if (headerColumns == null) {
                            if (currentRow <= HEADER_SEARCH_ROWS) {
                                headerColumns = detectHeaders(current);
                            }
                        } else if (!allBlank(current)) {
                            if (rows.size() >= MAX_ROWS) {
                                throw failure(RESOURCE_LIMIT, "A aba Plano excede o limite de linhas.");
                            }
                            rows.add(new GestaoPlanoQRow(
                                    currentRow,
                                    value(current, headerColumns.get("N_CONTARESUMIDA")),
                                    value(current, headerColumns.get("DRE")),
                                    value(current, headerColumns.get("DRE ABERTA")),
                                    value(current, headerColumns.get("EBITDA"))));
                        }
                        current = null;
                    }
                }
            }
        } catch (GestaoClassificationImportException known) {
            throw known;
        } catch (XMLStreamException | NumberFormatException invalid) {
            throw failure(INVALID_FILE, "A aba Plano possui XML inválido.");
        }

        if (headerColumns == null) {
            throw failure(INVALID_LAYOUT,
                    "A aba Plano deve conter N_CONTARESUMIDA, DRE, DRE ABERTA e EBITDA.");
        }
        if (rows.isEmpty()) {
            throw failure(INVALID_LAYOUT, "A aba Plano não possui linhas de classificação.");
        }
        return rows;
    }

    private Map<String, Integer> detectHeaders(Map<Integer, String> row) {
        var found = new HashMap<String, Integer>();
        for (var entry : row.entrySet()) {
            String header = entry.getValue() == null
                    ? ""
                    : entry.getValue().strip().toUpperCase(Locale.ROOT);
            if (REQUIRED_HEADERS.contains(header)) {
                found.putIfAbsent(header, entry.getKey());
            }
        }
        return found.keySet().containsAll(REQUIRED_HEADERS) ? found : null;
    }

    private String cellText(String type, String raw, String inline, List<String> sharedStrings) {
        if ("s".equals(type)) {
            if (raw == null) return "";
            int index = Integer.parseInt(raw.strip());
            if (index < 0 || index >= sharedStrings.size()) {
                throw failure(INVALID_FILE, "Índice de texto inválido no workbook.");
            }
            return sharedStrings.get(index).strip();
        }
        if ("inlineStr".equals(type)) {
            return inline == null ? "" : inline.strip();
        }
        return raw == null ? "" : raw.strip();
    }

    private boolean allBlank(Map<Integer, String> row) {
        return row.values().stream().allMatch(value -> value == null || value.isBlank());
    }

    private String value(Map<Integer, String> row, Integer column) {
        return column == null ? "" : row.getOrDefault(column, "").strip();
    }

    private int columnIndex(String reference) {
        if (reference == null || reference.isBlank()) return -1;
        int value = 0;
        int letters = 0;
        for (int index = 0; index < reference.length(); index++) {
            char character = reference.charAt(index);
            if (character >= 'A' && character <= 'Z') {
                value = value * 26 + (character - 'A' + 1);
                letters++;
            } else if (character >= 'a' && character <= 'z') {
                value = value * 26 + (character - 'a' + 1);
                letters++;
            } else {
                break;
            }
        }
        return letters == 0 ? -1 : value - 1;
    }

    private int integer(String value, int fallback) {
        if (value == null || value.isBlank()) return fallback;
        return Integer.parseInt(value);
    }

    private XMLStreamReader xml(byte[] bytes) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty("javax.xml.stream.isSupportingExternalEntities", false);
        return factory.createXMLStreamReader(new ByteArrayInputStream(bytes), "UTF-8");
    }

    private String attribute(XMLStreamReader xml, String localName) {
        for (int index = 0; index < xml.getAttributeCount(); index++) {
            if (localName.equals(xml.getAttributeLocalName(index))) {
                return xml.getAttributeValue(index);
            }
        }
        return null;
    }

    private GestaoClassificationImportException failure(
            GestaoClassificationImportException.Reason reason,
            String message) {
        return new GestaoClassificationImportException(reason, message);
    }
}
