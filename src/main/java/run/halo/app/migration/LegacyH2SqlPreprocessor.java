package run.halo.app.migration;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Normalizes SQL scripts exported by H2 1.4.199 so that H2 2.x can import them.
 */
final class LegacyH2SqlPreprocessor {

    private static final Pattern CREATE_PRIMARY_KEY = Pattern.compile(
        "(?is)^(\\s*)CREATE\\s+PRIMARY\\s+KEY\\s+(.+?)\\s+ON\\s+(.+?)\\s*\\(([^()]*)\\)"
            + "\\s*;\\s*$");

    private static final Pattern SYSTEM_LOB_STREAM_TABLE = Pattern.compile(
        "(?is)^(\\s*)CREATE\\s+(?:CACHED\\s+|MEMORY\\s+)?TABLE\\s+IF\\s+NOT\\s+EXISTS\\s+"
            + "SYSTEM_LOB_STREAM\\s*\\(.*?\\)\\s*;\\s*$");

    private static final Pattern SYSTEM_LOB_STREAM_PRIMARY_KEY = Pattern.compile(
        "(?is)^\\s*CREATE\\s+PRIMARY\\s+KEY\\s+.*\\s+ON\\s+SYSTEM_LOB_STREAM\\s*\\([^()]*\\)"
            + "\\s*;\\s*$");

    private static final Pattern SYSTEM_LOB_STREAM_BLOB_INSERT = Pattern.compile(
        "(?is)^(\\s*INSERT\\s+INTO\\s+SYSTEM_LOB_STREAM\\s+VALUES\\s*\\(\\s*\\d+\\s*,\\s*\\d+"
            + "\\s*,\\s*NULL\\s*,\\s*)'([0-9a-fA-F]*)'(\\s*\\)\\s*;\\s*)$");

    private static final String H2_2_SYSTEM_LOB_STREAM_DDL =
        "CREATE CACHED LOCAL TEMPORARY TABLE IF NOT EXISTS SYSTEM_LOB_STREAM("
            + "ID INT NOT NULL, PART INT NOT NULL, CDATA VARCHAR, BDATA VARBINARY);";

    private LegacyH2SqlPreprocessor() {
    }

    static void normalize(Reader in, Writer out) throws IOException {
        Reader reader = in.markSupported() ? in : new BufferedReader(in);
        SqlState state = SqlState.NORMAL;
        String line;
        while ((line = readLine(reader)) != null) {
            SqlState startState = state;
            state = scan(line, state);
            if (startState == SqlState.NORMAL && isCandidateStatement(line)) {
                StringBuilder statement = new StringBuilder(line);
                while (state == SqlState.NORMAL && !statement.toString().trim().endsWith(";")) {
                    String next = readLine(reader);
                    if (next == null) {
                        break;
                    }
                    statement.append(next);
                    state = scan(next, state);
                }
                out.write(normalizeStatement(statement.toString(), state));
            } else {
                out.write(line);
            }
        }
    }

    private static boolean isCandidateStatement(String line) {
        String trimmed = line.trim().toUpperCase(java.util.Locale.ROOT);
        return trimmed.startsWith("CREATE PRIMARY KEY")
            || (trimmed.startsWith("CREATE ") && trimmed.contains("SYSTEM_LOB_STREAM"))
            || (trimmed.startsWith("INSERT INTO SYSTEM_LOB_STREAM"));
    }

    private static String normalizeStatement(String statement, SqlState state) {
        String ending = lineEnding(statement);
        String sql = statement.substring(0, statement.length() - ending.length());
        if (state == SqlState.NORMAL && SYSTEM_LOB_STREAM_PRIMARY_KEY.matcher(sql).matches()) {
            // H2 2.x validates primary key columns of SYSTEM_LOB_STREAM itself; the legacy
            // statement is no longer needed for combineClob/combineBlob to work.
            return ending;
        }
        Matcher primaryKeyMatcher = CREATE_PRIMARY_KEY.matcher(sql);
        if (primaryKeyMatcher.matches()) {
            return primaryKeyMatcher.group(1) + "ALTER TABLE " + primaryKeyMatcher.group(3)
                + " ADD CONSTRAINT " + primaryKeyMatcher.group(2) + " PRIMARY KEY ("
                + primaryKeyMatcher.group(4) + ");" + ending;
        }
        Matcher lobTableMatcher = SYSTEM_LOB_STREAM_TABLE.matcher(sql);
        if (lobTableMatcher.matches()) {
            return lobTableMatcher.group(1) + H2_2_SYSTEM_LOB_STREAM_DDL + ending;
        }
        Matcher blobInsertMatcher = SYSTEM_LOB_STREAM_BLOB_INSERT.matcher(sql);
        if (blobInsertMatcher.matches()) {
            // H2 1.4 exports BLOB chunks as quoted hex strings. H2 2.x would insert the ASCII
            // characters of the hex string into VARBINARY, so convert it to a binary literal.
            return blobInsertMatcher.group(1) + "X'" + blobInsertMatcher.group(2) + "'"
                + blobInsertMatcher.group(3) + ending;
        }
        return statement;
    }

    private static String lineEnding(String value) {
        if (value.endsWith("\r\n")) {
            return "\r\n";
        }
        if (value.endsWith("\n")) {
            return "\n";
        }
        if (value.endsWith("\r")) {
            return "\r";
        }
        return "";
    }

    private static String readLine(Reader in) throws IOException {
        StringBuilder builder = new StringBuilder();
        int ch;
        while ((ch = in.read()) != -1) {
            builder.append((char) ch);
            if (ch == '\n' || ch == '\r') {
                if (ch == '\r') {
                    in.mark(1);
                    int next = in.read();
                    if (next == '\n') {
                        builder.append((char) next);
                    } else if (next != -1) {
                        in.reset();
                    }
                }
                break;
            }
        }
        return builder.length() == 0 ? null : builder.toString();
    }

    private static SqlState scan(String text, SqlState state) {
        SqlState current = state;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            char next = i + 1 < text.length() ? text.charAt(i + 1) : '\0';
            switch (current) {
                case NORMAL:
                    if (ch == '\'') {
                        current = SqlState.SINGLE_QUOTE;
                    } else if (ch == '"') {
                        current = SqlState.DOUBLE_QUOTE;
                    } else if (ch == '-' && next == '-') {
                        current = SqlState.LINE_COMMENT;
                        i++;
                    } else if (ch == '/' && next == '*') {
                        current = SqlState.BLOCK_COMMENT;
                        i++;
                    }
                    break;
                case SINGLE_QUOTE:
                    if (ch == '\'') {
                        if (next == '\'') {
                            i++;
                        } else {
                            current = SqlState.NORMAL;
                        }
                    }
                    break;
                case DOUBLE_QUOTE:
                    if (ch == '"') {
                        if (next == '"') {
                            i++;
                        } else {
                            current = SqlState.NORMAL;
                        }
                    }
                    break;
                case LINE_COMMENT:
                    if (ch == '\n' || ch == '\r') {
                        current = SqlState.NORMAL;
                    }
                    break;
                case BLOCK_COMMENT:
                    if (ch == '*' && next == '/') {
                        current = SqlState.NORMAL;
                        i++;
                    }
                    break;
                default:
                    break;
            }
        }
        return current;
    }

    private enum SqlState {
        NORMAL,
        SINGLE_QUOTE,
        DOUBLE_QUOTE,
        LINE_COMMENT,
        BLOCK_COMMENT
    }
}
