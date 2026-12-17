import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.DriverManager;

final class DatabaseBackup {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Usage: DatabaseBackup SOURCE DESTINATION");
        create(Path.of(args[0]), Path.of(args[1]));
    }

    static void create(Path database, Path destination) throws Exception {
        var source = database.toRealPath();
        var snapshot = destination.toAbsolutePath().normalize();
        if (!Files.isRegularFile(source) || Files.exists(snapshot)) {
            throw new IllegalArgumentException("Backup requires an existing database and a new destination");
        }
        var temporary = Files.createTempFile(snapshot.getParent(), ".sqlite-backup-", ".partial");
        try {
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + source.toUri() + "?mode=ro")) {
                try (var options = connection.createStatement()) {
                    options.execute("PRAGMA busy_timeout=15000");
                }
                try (var statement = connection.prepareStatement("VACUUM INTO ?")) {
                    statement.setString(1, temporary.toString());
                    statement.execute();
                }
            }
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + temporary.toUri() + "?mode=ro");
                 var statement = connection.createStatement();
                 var result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equals(result.getString(1)) || result.next()) {
                    throw new IllegalStateException("Database backup integrity check failed");
                }
            }
            Files.move(temporary, snapshot, StandardCopyOption.ATOMIC_MOVE);
            System.out.println("Verified database backup: " + snapshot);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
