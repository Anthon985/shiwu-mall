import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import static java.nio.charset.StandardCharsets.UTF_8;

final class PublicCredentials {
    private static final List<String> ACCOUNTS = List.of("admin", "seller_demo", "lin_demo");
    private static final SecureRandom RANDOM = new SecureRandom();

    static void prepare(Shop shop, Path database, Path credentials) throws Exception {
        var accounts = new ArrayList<String>();
        for (String account : ACCOUNTS) {
            var current = shop.one("SELECT id FROM accounts WHERE username=? AND enabled=1", account);
            if (current != null) accounts.add(account);
            else Db.check(account.equals("seller_demo"), "Missing enabled account: " + account);
        }
        boolean create = Files.notExists(credentials);
        var values = new Properties();
        if (create) {
            values.setProperty("accessCode", secret(32));
            for (String account : accounts) values.setProperty(account, secret(24));
        } else {
            try (var input = Files.newInputStream(credentials)) { values.load(input); }
        }
        boolean rotate = false;
        for (String account : accounts) {
            String password = values.getProperty(account, "");
            Db.check(password.matches("[a-zA-Z0-9_-]{32,64}"), "Invalid saved password for " + account);
            var user = shop.one("SELECT salt,hash FROM users WHERE username=? AND archived=0", account);
            Db.check(user != null, "Missing account: " + account);
            rotate |= !MessageDigest.isEqual(Shop.derive(password, Db.str(user,"salt")).getBytes(UTF_8),
                    Db.str(user,"hash").getBytes(UTF_8));
        }
        shop.db.rollback();
        Db.check(values.getProperty("accessCode", "").matches("[a-zA-Z0-9_-]{24,64}"), "Invalid saved access code");
        if (!rotate) return;
        backup(database);
        if (create) {
            Files.createDirectories(credentials.toAbsolutePath().getParent());
            try (var output = Files.newOutputStream(credentials, StandardOpenOption.CREATE_NEW)) {
                values.store(output, "Shiwu public test credentials. Keep on this computer.");
            }
        }
        try {
            for (String account : accounts) {
                var saltBytes = new byte[16];
                RANDOM.nextBytes(saltBytes);
                String salt = Base64.getEncoder().encodeToString(saltBytes);
                shop.run("UPDATE users SET salt=?,hash=? WHERE username=?", salt, Shop.derive(values.getProperty(account), salt), account);
                shop.run("DELETE FROM sessions WHERE userId IN (SELECT id FROM users WHERE username=?)", account);
            }
            shop.db.commit();
            System.out.println("Saved new credentials for "+accounts.size()+" demo accounts in "+credentials.toAbsolutePath());
        } catch (Exception e) {
            shop.db.rollback();
            throw e;
        }
    }

    private static void backup(Path database) throws Exception {
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        var snapshot = database.toAbsolutePath().resolveSibling("before-public-" + date + "-" + database.getFileName());
        DatabaseBackup.create(database, snapshot);
    }

    private static String secret(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
