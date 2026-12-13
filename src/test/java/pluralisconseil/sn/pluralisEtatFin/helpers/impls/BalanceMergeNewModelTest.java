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

    private static void header(Sheet sh) {
        String[] h = {"N Compte", "Libelles", "s1 debit", "s 1 credit", "Mouv debit", "Mouv credit", "s 2 debit", " s 2 credit"};
        Row r = sh.createRow(0);
        for (int i = 0; i < h.length; i++) r.createCell(i).setCellValue(h[i]);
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
                header(sh);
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
                Sheet sh = wb.createSheet("S" + s);
                header(sh);
                Row r = sh.createRow(1);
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
                header(sh);
                for (int r = 1; r <= 3001; r++) sh.createRow(r).createCell(0).setCellValue("6" + r);
            }
            wb.write(out);
        }
        String model = newModel();
        assertThatThrownBy(() -> service.fuseBalanceToExcel(dto(), model, file.toString()))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("3000");
    }

    private static String workbookOf(java.util.function.Consumer<Sheet> filler) throws Exception {
        Path file = Files.createTempFile("fmt_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(file.toFile())) {
            for (int s = 0; s < 2; s++) filler.accept(wb.createSheet("S" + s));
            wb.write(out);
        }
        return file.toString();
    }

    private void assertRefused(String balance, String reason) throws Exception {
        String model = newModel();
        assertThatThrownBy(() -> service.fuseBalanceToExcel(dto(), model, balance))
                .isInstanceOf(pluralisconseil.sn.pluralisEtatFin.exceptions.InvalidBalanceFormatException.class)
                .hasMessageStartingWith("[FORMAT_BALANCE]")
                .hasMessageContaining(reason);
    }

    @Test
    void headerMissing_isRefusedWithTheFormatMessage() throws Exception {
        assertRefused(workbookOf(sh -> sh.createRow(0).createCell(0).setCellValue("601000")), "en-tête");
    }

    @Test
    void wrongColumns_areRefused() throws Exception {
        assertRefused(workbookOf(sh -> {
            Row h = sh.createRow(0);
            h.createCell(0).setCellValue("Compte");
            h.createCell(1).setCellValue("Libelle");
            h.createCell(2).setCellValue("Solde");
        }), "colonnes");
    }

    @Test
    void textInAnAmountCell_isRefusedWithItsAddress() throws Exception {
        assertRefused(workbookOf(sh -> {
            header(sh);
            Row r = sh.createRow(1);
            r.createCell(0).setCellValue("601000");
            r.createCell(2).setCellValue("abc");
        }), "C2");
    }

    @Test
    void accountWithLettersAndAmounts_isRefused() throws Exception {
        assertRefused(workbookOf(sh -> {
            header(sh);
            Row r = sh.createRow(1);
            r.createCell(0).setCellValue("60X100");
            r.createCell(2).setCellValue(5);
        }), "ligne 2");
    }

    @Test
    void headerOnly_isRefused() throws Exception {
        assertRefused(workbookOf(BalanceMergeNewModelTest::header), "aucune ligne de compte");
    }

    @Test
    void balanceN1WithOnlyTheClosingBalance_isAccepted() throws Exception {
        Path n = Files.createTempFile("n_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(n.toFile())) {
            Sheet sh = wb.createSheet("N");
            header(sh);
            Row r = sh.createRow(1);
            r.createCell(0).setCellValue("601000");
            r.createCell(6).setCellValue(10);
            wb.write(out);
        }
        Path n1 = Files.createTempFile("n1_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(n1.toFile())) {
            Sheet sh = wb.createSheet("N1");
            Row h = sh.createRow(0);
            h.createCell(0).setCellValue("N Compte");
            h.createCell(1).setCellValue("Libelles");
            h.createCell(2).setCellValue("Solde debit");
            h.createCell(3).setCellValue("Solde credit");
            Row r = sh.createRow(1);
            r.createCell(0).setCellValue("601000");
            r.createCell(2).setCellValue(7);
            wb.write(out);
        }
        EtatFinancierDto res = service.fuseBalanceToExcel(dto(), newModel(), n.toString(), n1.toString());
        try (Workbook wb = new XSSFWorkbook(new FileInputStream(res.getExcelPath()))) {
            assertThat(wb.getSheet("Balance N-1").getRow(1).getCell(2).getNumericCellValue()).isEqualTo(7.0);
        }
    }

    @Test
    void balanceNAlone_oneSheetFile_leavesBalanceN1Empty() throws Exception {
        Path one = Files.createTempFile("one_", ".xlsx");
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(one.toFile())) {
            Sheet sh = wb.createSheet("N");
            header(sh);
            Row r = sh.createRow(1);
            r.createCell(0).setCellValue("601000");
            r.createCell(2).setCellValue(5);
            wb.write(out);
        }
        // a previous Balance N-1 must be cleared too
        String firstImport = service.fuseBalanceToExcel(dto(), newModel(), balanceFile()).getExcelPath();
        EtatFinancierDto res = service.fuseBalanceToExcel(dto(), firstImport, one.toString());
        try (Workbook wb = new XSSFWorkbook(new FileInputStream(res.getExcelPath()))) {
            assertThat(wb.getSheet("Balance N").getRow(1).getCell(2).getNumericCellValue()).isEqualTo(5.0);
            assertThat(wb.getSheet("Balance N-1").getRow(1).getCell(0).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(wb.getSheet("Balance N-1").getRow(1).getCell(5).getCellFormula()).isEqualTo("TRIM(A2&\"\")");
        }
    }

    @Test
    void twoFilesWithoutN1_fillsBalanceNOnly() throws Exception {
        EtatFinancierDto res = service.fuseBalanceToExcel(dto(), newModel(), balanceFile(), null);
        try (Workbook wb = new XSSFWorkbook(new FileInputStream(res.getExcelPath()))) {
            assertThat(wb.getSheet("Balance N").getRow(1).getCell(0).getStringCellValue()).isEqualTo("601000");
            Cell c = wb.getSheet("Balance N-1").getRow(1).getCell(0);
            assertThat(c == null || c.getCellType() == CellType.BLANK).isTrue();
        }
    }
}
