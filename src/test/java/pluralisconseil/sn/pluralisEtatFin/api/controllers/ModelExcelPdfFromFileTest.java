package pluralisconseil.sn.pluralisEtatFin.api.controllers;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import pluralisconseil.sn.pluralisEtatFin.api.mappers.ModelExcelMapper;
import pluralisconseil.sn.pluralisEtatFin.helpers.ExcelTemplateService;
import pluralisconseil.sn.pluralisEtatFin.helpers.ExcelToPdfConverter;
import pluralisconseil.sn.pluralisEtatFin.helpers.HelperService;
import pluralisconseil.sn.pluralisEtatFin.helpers.PdfExport;
import pluralisconseil.sn.pluralisEtatFin.services.interfaces.ModelExcelService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ModelExcelPdfFromFileTest {

    @Test
    void convertsTheSentFileWithTheModelAndDeletesTheTemporaryCopy() throws Exception {
        var service = mock(ModelExcelService.class);
        var templates = mock(ExcelTemplateService.class);
        var converter = mock(ExcelToPdfConverter.class);
        var controller = new ModelExcelRestController(service, templates, mock(HelperService.class), converter, mock(ModelExcelMapper.class));

        when(templates.getExcelPageNames(anyString())).thenReturn(List.of("Bilan", "NOTE 1", "Evaluation Warning"));
        var temps = ArgumentCaptor.forClass(String.class);
        when(converter.export(temps.capture(), anyList(), eq(7L))).thenReturn(new PdfExport(new byte[]{1, 2, 3}, 2, 1));

        var file = new MockMultipartFile("excel", "etat.xlsx", "application/octet-stream", new byte[]{9});
        var response = controller.exportPdfFromFile(7L, file, List.of("bilan", "note 1"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertArrayEquals(new byte[]{1, 2, 3}, response.getBody());
        assertEquals("2", response.getHeaders().getFirst("X-Pdf-Sheets"));
        var pages = ArgumentCaptor.forClass(List.class);
        verify(converter).export(anyString(), pages.capture(), eq(7L));
        assertEquals(List.of("Bilan", "NOTE 1"), pages.getValue());
        assertFalse(Files.exists(Path.of(temps.getValue())), "la copie temporaire doit être supprimée");
    }

    @Test
    void listsThePagesAndDeletesTheTemporaryCopy() throws Exception {
        var templates = mock(ExcelTemplateService.class);
        var controller = new ModelExcelRestController(mock(ModelExcelService.class), templates, mock(HelperService.class), mock(ExcelToPdfConverter.class), mock(ModelExcelMapper.class));
        var temps = ArgumentCaptor.forClass(String.class);
        when(templates.getExcelPageNames(temps.capture())).thenReturn(List.of("Bilan", "Evaluation Warning"));

        var response = controller.excelPages(new MockMultipartFile("excel", "a.xlsx", null, new byte[]{9}));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of("Bilan"), response.getBody().getPayload());
        assertFalse(Files.exists(Path.of(temps.getValue())));
    }
}
