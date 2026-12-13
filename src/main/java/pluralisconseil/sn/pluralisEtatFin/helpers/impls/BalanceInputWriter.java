package pluralisconseil.sn.pluralisEtatFin.helpers.impls;

import org.apache.poi.ss.usermodel.*;
import pluralisconseil.sn.pluralisEtatFin.exceptions.BadRequestException;

import java.util.ArrayList;
import java.util.List;

/**
 * Fills the input cells of the {@code Balance N} / {@code Balance N-1} sheets of the new model.
 *
 * <p>Unlike the former {@code BAL N} sheets, these sheets are not replaced: they already hold,
 * for 3000 rows, the formulas that read the balance (columns J to T of Balance N, F to L of
 * Balance N-1). Only the input cells are written, formulas and styles stay untouched.
 *
 * <ul>
 *   <li>Balance N: A account, B label, C/D opening debit/credit, E/F movements debit/credit,
 *       G/H closing debit/credit (same 8 columns as the balance file);</li>
 *   <li>Balance N-1: A account, B label, C/D closing debit/credit of the previous year.</li>
 * </ul>
 */
final class BalanceInputWriter {

    static final String SHEET_N = "Balance N";
    static final String SHEET_N_1 = "Balance N-1";
    /** The model's formulas cover rows 2 to 3001. */
    static final int MAX_ACCOUNTS = 3000;

    private static final int FIRST_ROW = 1;            // row 2 (0-based index 1)
    private static final int COLUMNS_N = 8;            // A..H
    private static final int COLUMNS_N_1 = 4;          // A..D
    private static final int SOURCE_CLOSING_DEBIT = 6; // G of a 8-column balance

    private BalanceInputWriter() {
    }

    static void fillBalanceN(Sheet target, Sheet source) {
        List<Object[]> rows = new ArrayList<>();
        for (Row row : source) {
            String account = account(row.getCell(0));
            if (account == null) continue;
            Object[] r = new Object[COLUMNS_N];
            r[0] = account;
            r[1] = text(row.getCell(1));
            for (int c = 2; c < COLUMNS_N; c++) r[c] = number(row.getCell(c));
            rows.add(r);
        }
        write(target, rows, COLUMNS_N);
    }

    /**
     * The closing balance of the source becomes the Balance N-1 of the model: columns G/H of an
     * 8-column balance (as in the former model), or C/D of a 4-column one.
     */
    static void fillBalanceN1(Sheet target, Sheet source) {
        int debitColumn = widestRow(source) > COLUMNS_N_1 ? SOURCE_CLOSING_DEBIT : 2;
        List<Object[]> rows = new ArrayList<>();
        for (Row row : source) {
            String account = account(row.getCell(0));
            if (account == null) continue;
            rows.add(new Object[]{account, text(row.getCell(1)),
                    number(row.getCell(debitColumn)), number(row.getCell(debitColumn + 1))});
        }
        write(target, rows, COLUMNS_N_1);
    }

    /** No Balance N-1 given: the sheet is emptied so the model falls back on the opening balances of Balance N. */
    static void clearBalanceN1(Sheet target) {
        write(target, List.of(), COLUMNS_N_1);
    }

    private static void write(Sheet target, List<Object[]> rows, int columns) {
        if (rows.size() > MAX_ACCOUNTS)
            throw new BadRequestException("La balance contient " + rows.size() + " comptes : le modèle en accepte "
                    + MAX_ACCOUNTS + " au maximum");
        // previous input first, so a shorter balance leaves nothing behind
        for (int r = FIRST_ROW; r <= MAX_ACCOUNTS; r++) {
            Row row = target.getRow(r);
            if (row == null) continue;
            for (int c = 0; c < columns; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) cell.setBlank();
            }
        }
        for (int i = 0; i < rows.size(); i++) {
            Row row = target.getRow(FIRST_ROW + i);
            if (row == null) row = target.createRow(FIRST_ROW + i);
            Object[] values = rows.get(i);
            for (int c = 0; c < columns; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) cell = row.createCell(c);
                Object v = values[c];
                if (v instanceof String s) cell.setCellValue(s);
                else if (v instanceof Double d) cell.setCellValue(d);
            }
        }
    }

    private static int widestRow(Sheet sheet) {
        int widest = 0;
        for (Row row : sheet) widest = Math.max(widest, row.getLastCellNum());
        return widest;
    }

    /** Account number of a balance line, as text; {@code null} for headings and total lines. */
    private static String account(Cell cell) {
        if (cell == null) return null;
        String raw;
        if (cell.getCellType() == CellType.NUMERIC
                || (cell.getCellType() == CellType.FORMULA && cell.getCachedFormulaResultType() == CellType.NUMERIC)) {
            double d = cell.getNumericCellValue();
            if (d < 0 || d != Math.rint(d)) return null;
            raw = Long.toString((long) d);
        } else {
            raw = text(cell);
        }
        if (raw == null) return null;
        raw = raw.trim().replaceAll("\\.0+$", "");
        return raw.matches("\\d+") ? raw : null;
    }

    private static String text(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> new DataFormatter().formatCellValue(cell).trim();
            case FORMULA -> cell.getCachedFormulaResultType() == CellType.STRING ? cell.getStringCellValue().trim() : null;
            default -> null;
        };
    }

    /** Amount of a cell, {@code null} when it holds nothing usable (the target cell stays blank). */
    private static Double number(Cell cell) {
        if (cell == null) return null;
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC) return cell.getNumericCellValue();
        if (type == CellType.STRING) {
            String s = cell.getStringCellValue().replace(" ", "").replace(" ", "").replace(',', '.');
            if (s.isEmpty()) return null;
            try {
                return Double.parseDouble(s);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }
}
