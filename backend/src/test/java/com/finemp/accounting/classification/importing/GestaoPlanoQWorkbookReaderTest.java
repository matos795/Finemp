package com.finemp.accounting.classification.importing;

import static org.assertj.core.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class GestaoPlanoQWorkbookReaderTest {

    private final GestaoPlanoQWorkbookReader reader = new GestaoPlanoQWorkbookReader();

    @Test
    void shouldReadKnownPlanoQColumnsFromXlsx() {
        byte[] workbook = workbook(
                List.of("N_CONTARESUMIDA", "DRE", "DRE ABERTA", "EBITDA"),
                List.of(
                        List.of("1.1.01.001.001.10", "RESULTADO", "RECEITAS", "SERVICOS"),
                        List.of("3.1.01.002.001.20", "RESULTADO", "DESPESAS", "PESSOAL")),
                false);

        var result = reader.read(workbook);

        assertThat(result.rows()).containsExactly(
                new GestaoPlanoQRow(2, "1.1.01.001.001.10", "RESULTADO", "RECEITAS", "SERVICOS"),
                new GestaoPlanoQRow(3, "3.1.01.002.001.20", "RESULTADO", "DESPESAS", "PESSOAL"));
    }

    @Test
    void shouldReadXlsmPackageWithoutInspectingOrExecutingMacroBinary() {
        byte[] workbook = workbook(
                List.of("N_CONTARESUMIDA", "DRE", "DRE ABERTA", "EBITDA"),
                List.of(List.of("4.1.01.001.001.30", "RESULTADO", "OUTRAS", "OUTROS")),
                true);

        var result = reader.read(workbook);

        assertThat(result.rows()).hasSize(1);
        assertThat(result.rows().getFirst().accountKey()).isEqualTo("4.1.01.001.001.30");
    }

    @Test
    void shouldApplyDecompressionLimitToIgnoredMacroEntry() {
        byte[] workbook = workbookWithLargeIgnoredMacro();

        assertThatThrownBy(() -> reader.read(workbook))
                .isInstanceOf(GestaoClassificationImportException.class)
                .extracting(error -> ((GestaoClassificationImportException) error).reason())
                .isEqualTo(GestaoClassificationImportException.Reason.RESOURCE_LIMIT);
    }

    @Test
    void shouldRejectWorkbookWithoutRequiredHeader() {
        byte[] workbook = workbook(
                List.of("N_CONTARESUMIDA", "DRE", "EBITDA"),
                List.of(List.of("1.1.01.1", "RESULTADO", "SERVICOS")),
                false);

        assertThatThrownBy(() -> reader.read(workbook))
                .isInstanceOf(GestaoClassificationImportException.class)
                .extracting(error -> ((GestaoClassificationImportException) error).reason())
                .isEqualTo(GestaoClassificationImportException.Reason.INVALID_LAYOUT);
    }

    @Test
    void shouldRejectNonOoxmlPayload() {
        assertThatThrownBy(() -> reader.read("not-a-workbook".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(GestaoClassificationImportException.class)
                .extracting(error -> ((GestaoClassificationImportException) error).reason())
                .isEqualTo(GestaoClassificationImportException.Reason.INVALID_FILE);
    }

    private byte[] workbookWithLargeIgnoredMacro() {
        try {
            var output = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(output)) {
                put(zip, "xl/workbook.xml", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <sheets><sheet name="Plano" sheetId="1" r:id="rId1"/></sheets>
                        </workbook>
                        """);
                put(zip, "xl/_rels/workbook.xml.rels", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rId1"
                            Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet"
                            Target="worksheets/sheet1.xml"/>
                        </Relationships>
                        """);
                put(zip, "xl/sharedStrings.xml", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"/>
                        """);
                put(zip, "xl/worksheets/sheet1.xml", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData/></worksheet>
                        """);
                zip.putNextEntry(new ZipEntry("xl/vbaProject.bin"));
                byte[] block = new byte[8192];
                int remaining = 16 * 1024 * 1024 + 1;
                while (remaining > 0) {
                    int write = Math.min(block.length, remaining);
                    zip.write(block, 0, write);
                    remaining -= write;
                }
                zip.closeEntry();
            }
            return output.toByteArray();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private byte[] workbook(List<String> headers, List<List<String>> rows, boolean includeMacro) {
        try {
            var strings = new ArrayList<String>();
            strings.addAll(headers);
            rows.forEach(strings::addAll);

            var output = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(output)) {
                put(zip, "xl/workbook.xml", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                          <sheets><sheet name="Plano" sheetId="1" r:id="rId1"/></sheets>
                        </workbook>
                        """);
                put(zip, "xl/_rels/workbook.xml.rels", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                          <Relationship Id="rId1"
                            Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet"
                            Target="worksheets/sheet1.xml"/>
                        </Relationships>
                        """);

                var shared = new StringBuilder("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                        """);
                for (String value : strings) {
                    shared.append("<si><t>")
                            .append(xml(value))
                            .append("</t></si>");
                }
                shared.append("</sst>");
                put(zip, "xl/sharedStrings.xml", shared.toString());

                var sheet = new StringBuilder("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
                        """);
                int stringIndex = 0;
                sheet.append("<row r=\"1\">");
                for (int column = 0; column < headers.size(); column++) {
                    sheet.append(cell(column, 1, stringIndex++));
                }
                sheet.append("</row>");

                int rowNumber = 2;
                for (var row : rows) {
                    sheet.append("<row r=\"").append(rowNumber).append("\">");
                    for (int column = 0; column < row.size(); column++) {
                        sheet.append(cell(column, rowNumber, stringIndex++));
                    }
                    sheet.append("</row>");
                    rowNumber++;
                }
                sheet.append("</sheetData></worksheet>");
                put(zip, "xl/worksheets/sheet1.xml", sheet.toString());

                if (includeMacro) {
                    zip.putNextEntry(new ZipEntry("xl/vbaProject.bin"));
                    zip.write(new byte[] {0, 1, 2, 3, 4});
                    zip.closeEntry();
                }
            }
            return output.toByteArray();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private String cell(int column, int row, int sharedStringIndex) {
        return "<c r=\"" + columnName(column) + row + "\" t=\"s\"><v>"
                + sharedStringIndex + "</v></c>";
    }

    private String columnName(int zeroBased) {
        int value = zeroBased + 1;
        var name = new StringBuilder();
        while (value > 0) {
            int remainder = (value - 1) % 26;
            name.insert(0, (char) ('A' + remainder));
            value = (value - 1) / 26;
        }
        return name.toString();
    }

    private String xml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private void put(ZipOutputStream zip, String path, String content) throws Exception {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
