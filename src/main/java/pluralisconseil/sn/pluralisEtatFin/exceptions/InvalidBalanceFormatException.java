package pluralisconseil.sn.pluralisEtatFin.exceptions;

/**
 * A balance file that does not follow the expected layout. The message starts with
 * {@link #MARKER} so the front end can recognise it and show the example balance.
 */
public class InvalidBalanceFormatException extends BadRequestException {
    public static final String MARKER = "[FORMAT_BALANCE]";

    public InvalidBalanceFormatException(String message) {
        super(MARKER + " " + message);
    }
}
