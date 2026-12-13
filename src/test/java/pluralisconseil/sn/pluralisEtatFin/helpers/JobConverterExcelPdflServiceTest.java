package pluralisconseil.sn.pluralisEtatFin.helpers;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jodconverter.core.DocumentConverter;
import org.jodconverter.core.job.ConversionJobWithOptionalSourceFormatUnspecified;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import pluralisconseil.sn.pluralisEtatFin.services.interfaces.ModelPdfPageService;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;

class JobConverterExcelPdflServiceTest {

    @TempDir
    Path dir;

    /** The xlsx handed to LibreOffice, for a model whose page de garde reads the sheet Paramètres. */
    private XSSFWorkbook exported(List<String> pages) throws Exception {
        var source = dir.resolve("model.xlsx");
        try (var wb = new XSSFWorkbook()) {
            wb.createSheet("Page de garde").createRow(0).createCell(0).setCellFormula("'Paramètres'!A1");
            wb.createSheet("Paramètres").createRow(0).createCell(0).setCellValue("CABINET");
            wb.createSheet("NOTE 1").createRow(0).createCell(0).setCellValue("note");
            wb.setPrintArea(1, "$A$1:$B$2");
            wb.setPrintArea(2, "$A$1:$F$47");
            try (var out = new FileOutputStream(source.toFile())) { wb.write(out); }
        }
        var sent = dir.resolve("sent.xlsx");
        var settings = Mockito.mock(ModelPdfPageService.class);
        Mockito.when(settings.settingsByModel(anyLong())).thenReturn(Map.of("note 1", new PdfPageSettings("$A$1:$F$47", false)));
        var converter = Mockito.mock(DocumentConverter.class, Mockito.RETURNS_DEEP_STUBS);
        Mockito.when(converter.convert(any(File.class))).thenAnswer(inv -> {
            Files.copy(((File) inv.getArgument(0)).toPath(), sent, StandardCopyOption.REPLACE_EXISTING);
            return Mockito.mock(ConversionJobWithOptionalSourceFormatUnspecified.class, Mockito.RETURNS_DEEP_STUBS);
        });
        new JobConverterExcelPdflService(converter, settings).export(source.toString(), pages, 1L);
        return new XSSFWorkbook(new FileInputStream(sent.toFile()));
    }

    @Test
    void pagesNotChosen_areHiddenWithoutPrintArea_soFormulasStillReadThem() throws Exception {
        try (var wb = exported(List.of("Page de garde", "NOTE 1"))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(3);              // nothing removed
            assertThat(wb.isSheetHidden(wb.getSheetIndex("Paramètres"))).isTrue();
            assertThat(wb.getPrintArea(wb.getSheetIndex("Paramètres"))).isNull();
            assertThat(wb.isSheetHidden(wb.getSheetIndex("Page de garde"))).isFalse();
            assertThat(wb.isSheetHidden(wb.getSheetIndex("NOTE 1"))).isFalse();
            assertThat(wb.getSheet("Page de garde").getRow(0).getCell(0).getCellFormula()).isEqualTo("Paramètres!A1");
            assertThat(wb.getPrintArea(wb.getSheetIndex("NOTE 1"))).isEqualTo("'NOTE 1'!$A$1:$F$47");
        }
    }

    @Test
    void firstChosenPage_becomesTheActiveSheet() throws Exception {
        try (var wb = exported(List.of("NOTE 1"))) {
            assertThat(wb.getActiveSheetIndex()).isEqualTo(wb.getSheetIndex("NOTE 1"));
            assertThat(wb.isSheetHidden(wb.getSheetIndex("Page de garde"))).isTrue();
        }
    }
}
