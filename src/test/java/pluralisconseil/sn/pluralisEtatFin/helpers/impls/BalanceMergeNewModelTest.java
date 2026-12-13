package pluralisconseil.sn.pluralisEtatFin.helpers.impls;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import pluralisconseil.sn.pluralisEtatFin.api.models.EntrepriseSubstituteDto;
import pluralisconseil.sn.pluralisEtatFin.api.models.EtatFinancierDto;
import pluralisconseil.sn.pluralisEtatFin.exceptions.BadRequestException;
import pluralisconseil.sn.pluralisEtatFin.helpers.HelperService;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Balance N / Balance N-1 of the new model: only input cells are written, formulas are kept. */
class BalanceMergeNewModelTest {

    private final BalanceMergeServiceImpl service =
            new BalanceMergeServiceImpl(new HelperService(), null, null, null, null, null, null);

    private static EtatFinancierDto dto() {
        EtatFinancierDto dto = new EtatFinancierDto();
        dto.setId(1L);
        EntrepriseSubstituteDto e = new EntrepriseSubstituteDto();
        e.setNameEntreprise("Acme");
        dto.setEntreprise(e);
        dto.setAnnee_n(2025);
        return dto;
    }

    /** Model with the two new sheets: a formula in the helper column and a stale input on row 2. */
    private static String newModel() throws Exception {
        Path file = Files.createTempFile("modele_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(file.toFile())) {
            Sheet n = wb.createSheet("Balance N");
            Sheet n1 = wb.createSheet("Balance N-1");
            for (int r = 1; r <= 3000; r++) {
                n.createRow(r).createCell(9).setCellFormula("TRIM(A" + (r + 1) + "&\"\")");
                n1.createRow(r).createCell(5).setCellFormula("TRIM(A" + (r + 1) + "&\"\")");
            }
            n.getRow(1).createCell(0).setCellValue("STALE");
            n.getRow(1).createCell(2).setCellValue(999);
            wb.createSheet("Bilan");
            wb.write(out);
        }
        return file.toString();
    }

    /** 8-column balance file (two sheets) with a heading, two accounts and a total line. */
    private static String balanceFile() throws Exception {
        Path file = Files.createTempFile("balance_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(file.toFile())) {
            for (int s = 0; s < 2; s++) {
                Sheet sh = wb.createSheet("S" + s);
                Row h = sh.createRow(0);
                h.createCell(0).setCellValue("N Compte");
                Row a = sh.createRow(1);
                a.createCell(0).setCellValue(601000);                 // numeric account
                a.createCell(1).setCellValue("Achats");
                a.createCell(2).setCellValue(100);
                a.createCell(4).setCellValue("1 500,50");             // text amount
                a.createCell(6).setCellValue(1600.5);
                Row b = sh.createRow(2);
                b.createCell(0).setCellValue("701100");               // text account
                b.createCell(1).setCellValue("Ventes");
                b.createCell(3).setCellValue(700);
                b.createCell(7).setCellValue(800);
                Row t = sh.createRow(4);                              // total line without account
                t.createCell(2).setCellValue(12345);
            }
            wb.write(out);
        }
        return file.toString();
    }

    @Test
    void writesBalanceNAndBalanceN1_keepsFormulas_andDropsStaleInput() throws Exception {
        EtatFinancierDto result = service.fuseBalanceToExcel(dto(), newModel(), balanceFile());

        try (Workbook wb = new XSSFWorkbook(new FileInputStream(result.getExcelPath()))) {
            Sheet n = wb.getSheet("Balance N");
            assertThat(n.getRow(1).getCell(0).getStringCellValue()).isEqualTo("601000");
            assertThat(n.getRow(1).getCell(1).getStringCellValue()).isEqualTo("Achats");
            assertThat(n.getRow(1).getCell(2).getNumericCellValue()).isEqualTo(100.0);
            assertThat(n.getRow(1).getCell(4).getNumericCellValue()).isEqualTo(1500.5);
            assertThat(n.getRow(1).getCell(6).getNumericCellValue()).isEqualTo(1600.5);
            assertThat(n.getRow(2).getCell(0).getStringCellValue()).isEqualTo("701100");
            assertThat(n.getRow(2).getCell(7).getNumericCellValue()).isEqualTo(800.0);
            // the total line is not an account, row 4 stays empty
            assertThat(n.getRow(3).getCell(0)).isNull();
            assertThat(n.getRow(3).getCell(2)).isNull();
            // formulas of the model are intact
            assertThat(n.getRow(1).getCell(9).getCellFormula()).isEqualTo("TRIM(A2&\"\")");
            assertThat(n.getRow(3000).getCell(9).getCellFormula()).isEqualTo("TRIM(A3001&\"\")");

            Sheet n1 = wb.getSheet("Balance N-1");
            assertThat(n1.getRow(1).getCell(0).getStringCellValue()).isEqualTo("601000");
            assertThat(n1.getRow(1).getCell(2).getNumericCellValue()).isEqualTo(1600.5); // closing debit
            assertThat(n1.getRow(2).getCell(3).getNumericCellValue()).isEqualTo(800.0);  // closing credit
            assertThat(n1.getRow(1).getCell(5).getCellFormula()).isEqualTo("TRIM(A2&\"\")");
        }
    }

    @Test
    void stalePreviousBalanceIsClearedWhenTheNewOneIsShorter() throws Exception {
        String once = service.fuseBalanceToExcel(dto(), newModel(), balanceFile()).getExcelPath();
        // second import on the produced workbook with a one-account balance
        Path file = Files.createTempFile("balance1_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(file.toFile())) {
            for (int s = 0; s < 2; s++) {
                Row r = wb.createSheet("S" + s).createRow(1);
                r.createCell(0).setCellValue("101000");
                r.createCell(7).setCellValue(5);
            }
            wb.write(out);
        }
        String twice = service.fuseBalanceToExcel(dto(), once, file.toString()).getExcelPath();
        try (Workbook wb = new XSSFWorkbook(new FileInputStream(twice))) {
            Sheet n = wb.getSheet("Balance N");
            assertThat(n.getRow(1).getCell(0).getStringCellValue()).isEqualTo("101000");
            assertThat(n.getRow(2).getCell(0).getCellType()).isEqualTo(CellType.BLANK);
        }
    }

    @Test
    void moreThan3000Accounts_isRejected() throws Exception {
        Path file = Files.createTempFile("big_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(file.toFile())) {
            for (int s = 0; s < 2; s++) {
                Sheet sh = wb.createSheet("S" + s);
                for (int r = 1; r <= 3001; r++) sh.createRow(r).createCell(0).setCellValue("6" + r);
            }
            wb.write(out);
        }
        String model = newModel();
        assertThatThrownBy(() -> service.fuseBalanceToExcel(dto(), model, file.toString()))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("3000");
    }
}
