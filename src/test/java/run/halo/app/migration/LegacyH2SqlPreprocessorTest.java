package run.halo.app.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

class LegacyH2SqlPreprocessorTest {

    @Test
    void shouldConvertLegacyLobDdlAndPrimaryKeyStatement() throws Exception {
        String legacyScript = "-- 1 +/- SELECT COUNT(*) FROM PUBLIC.T;\n"
            + "CREATE TABLE IF NOT EXISTS SYSTEM_LOB_STREAM(ID INT NOT NULL, PART INT NOT NULL, "
            + "CDATA VARCHAR, BDATA BINARY);\n"
            + "CREATE PRIMARY KEY SYSTEM_LOB_STREAM_PRIMARY_KEY ON "
            + "SYSTEM_LOB_STREAM(ID, PART);\n"
            + "CREATE ALIAS IF NOT EXISTS SYSTEM_COMBINE_CLOB FOR "
            + "\"org.h2.command.dml.ScriptCommand.combineClob\";\n"
            + "INSERT INTO SYSTEM_LOB_STREAM VALUES(0, 0, NULL, '6162');\n"
            + "CREATE PRIMARY KEY CUSTOM_PK ON \"PUBLIC\".\"T\"(ID);\n"
            + "INSERT INTO \"PUBLIC\".\"T\" VALUES(1, 'multi\n"
            + "CREATE PRIMARY KEY NOT_A_STATEMENT ON FAKE(ID);\n"
            + "line', X'0102');\n";
        StringWriter writer = new StringWriter();
        LegacyH2SqlPreprocessor.normalize(new StringReader(legacyScript), writer);
        String normalized = writer.toString();

        assertTrue(normalized.contains(
            "CREATE CACHED LOCAL TEMPORARY TABLE IF NOT EXISTS SYSTEM_LOB_STREAM("
                + "ID INT NOT NULL, PART INT NOT NULL, CDATA VARCHAR, BDATA VARBINARY);"));
        assertFalse(normalized.contains("SYSTEM_LOB_STREAM_PRIMARY_KEY"));
        assertTrue(normalized.contains(
            "ALTER TABLE \"PUBLIC\".\"T\" ADD CONSTRAINT CUSTOM_PK PRIMARY KEY (ID);"));
        assertTrue(normalized.contains(
            "INSERT INTO SYSTEM_LOB_STREAM VALUES(0, 0, NULL, X'6162');"));
        assertTrue(normalized.contains("CREATE PRIMARY KEY NOT_A_STATEMENT ON FAKE(ID);"));
        assertTrue(normalized.contains("-- 1 +/- SELECT COUNT(*) FROM PUBLIC.T;"));
    }

    @Test
    void shouldKeepAlreadyCompatibleStatementUnchanged() throws Exception {
        String script = "CREATE TABLE T(ID INT PRIMARY KEY);\n"
            + "ALTER TABLE T ADD CONSTRAINT T_PK PRIMARY KEY(ID);\n";
        StringWriter writer = new StringWriter();
        LegacyH2SqlPreprocessor.normalize(new StringReader(script), writer);
        assertEquals(script, writer.toString());
    }
}
