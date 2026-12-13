package pluralisconseil.sn.pluralisEtatFin.helpers.impls;

import org.apache.poi.ss.usermodel.*;
import pluralisconseil.sn.pluralisEtatFin.exceptions.InvalidBalanceFormatException;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Checks that a balance sheet follows the expected layout:
 * <pre>
 *   N° compte | Libellé | S1 débit | S1 crédit | Mouv. débit | Mouv. crédit | S2 débit | S2 crédit
 * </pre>
 * one account per line. The Balance N-1 may also come with only the closing balance
 * (N° compte | Libellé | Débit | Crédit).
 */
final class BalanceFormatValidator {

    private static final int HEADER_SEARCH_ROWS = 10;
    private static final String[] DEBIT_CREDIT = {"debit", "credit", "debit", "credit", "debit", "credit"};

    static final String EXPECTED = "N° compte, Libellé, Solde 1 débit, Solde 1 crédit, Mouvement débit, "
            + "Mouvement crédit, Solde 2 débit, Solde 2 crédit";

    private BalanceFormatValidator() {
    }

    /** @param label "balance N" or "balance N-1", used in the messages */
    static void validate(Sheet sheet, String label, boolean closingOnlyAllowed) {
        if (sheet == null) throw fail(label, "la feuille est introuvable");

        int headerRow = findHeader(sheet);
        if (headerRow < 0)
            throw fail(label, "la ligne d'en-tête est introuvable (les colonnes C à H doivent s'intituler débit/crédit)");

        Row header = sheet.getRow(headerRow);
        int amountColumns = countAmountColumns(header);
        boolean ok = amountColumns == 6 || (closingOnlyAllowed && amountColumns == 2);
        if (!ok) {
            throw fail(label, "les colonnes de l'en-tête ne correspondent pas ("
                    + (closingOnlyAllowed ? "6 colonnes de montants attendues, ou 2 pour le solde de clôture seul" : "6 colonnes de montants attendues")
                    + ", colonnes C à H : débit puis crédit pour le solde 1, les mouvements et le solde 2)");
        }

        int accounts = 0;
        DataFormatter formatter = new DataFormatter();
        for (int r = headerRow + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            Cell accountCell = row.getCell(0);
            String account = accountCell == null ? "" : formatter.formatCellValue(accountCell).trim();
            boolean hasAmount = false;
            for (int c = 2; c < 2 + amountColumns; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() == CellType.BLANK) continue;
                String text = formatter.formatCellValue(cell).trim();
                if (text.isEmpty()) continue;
                hasAmount = true;
                if (account.matches("\\d+(\\.0+)?") && !isNumber(cell)) {
                    throw fail(label, "la cellule " + ref(c, r) + " (« " + text + " ») n'est pas un montant");
                }
            }
            if (account.isEmpty()) continue;               // total or blank line
            if (!account.matches("\\d+(\\.0+)?")) {
                if (hasAmount)
                    throw fail(label, "le numéro de compte de la ligne " + (r + 1) + " (« " + account + " ») ne contient pas que des chiffres");
                continue;                                   // a free text line, ignored
            }
            accounts++;
        }
        if (accounts == 0) throw fail(label, "aucune ligne de compte n'a été trouvée sous l'en-tête");
    }

    private static int findHeader(Sheet sheet) {
        DataFormatter formatter = new DataFormatter();
        for (int r = 0; r <= Math.min(sheet.getLastRowNum(), HEADER_SEARCH_ROWS); r++) {
            Row row = sheet.getRow(r);
            if (row == null || row.getCell(2) == null) continue;
            if (normalize(formatter.formatCellValue(row.getCell(2))).contains("debit")) return r;
        }
        return -1;
    }

    /** Number of consecutive debit/credit columns found from column C, in the expected order. */
    private static int countAmountColumns(Row header) {
        DataFormatter formatter = new DataFormatter();
        int n = 0;
        for (int i = 0; i < DEBIT_CREDIT.length; i++) {
            Cell cell = header.getCell(2 + i);
            String text = cell == null ? "" : normalize(formatter.formatCellValue(cell));
            if (!text.contains(DEBIT_CREDIT[i])) break;
            n++;
        }
        return n;
    }

    private static boolean isNumber(Cell cell) {
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC) return true;
        if (type != CellType.STRING) return false;
        String s = cell.getStringCellValue().replace(" ", "").replace(" ", "").replace(',', '.');
        try {
            Double.parseDouble(s);
            return true;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static String normalize(String s) {
        String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String ref(int column, int row) {
        return (char) ('A' + column) + String.valueOf(row + 1);
    }

    private static InvalidBalanceFormatException fail(String label, String reason) {
        return new InvalidBalanceFormatException("La " + label + " n'est pas au bon format : " + reason
                + ". Colonnes attendues : " + EXPECTED + ", un compte par ligne. Voir l'exemple ci-dessous.");
    }
}
