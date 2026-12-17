import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Properties;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class PublicAccess {
    private static final String COOKIE = "__Host-shiwu_access";
    private static final long SESSION_SECONDS = 86400;
    private final byte[] code;
    private final byte[] signingKey = new byte[32];
    private int failures;
    private long retryAfter;

    PublicAccess(Path credentials) throws IOException {
        var properties = new Properties();
        try (var input = Files.newInputStream(credentials)) { properties.load(input); }
        String value = properties.getProperty("accessCode", "");
        if (!value.matches("[a-zA-Z0-9_-]{24,64}")) throw new IOException("Invalid public access code");
        code = value.getBytes(StandardCharsets.UTF_8);
        new SecureRandom().nextBytes(signingKey);
    }

    HttpHandler protect(HttpHandler next) {
        return exchange -> {
            var path = exchange.getRequestURI().getPath();
            var headers = exchange.getResponseHeaders();
            headers.set("Strict-Transport-Security", "max-age=86400");
            headers.set("Referrer-Policy", "no-referrer");
            if (path.equals("/api/access") || path.equals("/access")) {
                if (exchange.getRequestMethod().equals("POST")) unlock(exchange, path.startsWith("/api/"));
                else if (path.equals("/access") && exchange.getRequestMethod().equals("GET")) page(exchange, 200, "");
                else Server.json(exchange, 405, Db.obj("error", "仅接受 POST 请求"));
            } else if (authorized(exchange)) {
                next.handle(exchange);
            } else if (path.startsWith("/api/")) {
                Server.json(exchange, 403, Db.obj("error", "请输入真机测试访问码"));
            } else {
                page(exchange, 403, "");
            }
        };
    }

    private void unlock(HttpExchange exchange, boolean api) throws IOException {
        String submitted = "";
        byte[] bytes = exchange.getRequestBody().readNBytes(1025);
        if (bytes.length <= 1024) {
            try {
                String body = new String(bytes, StandardCharsets.UTF_8);
                if (api) submitted = Db.str(JsonParser.parseString(body).getAsJsonObject(), "code");
                else if (body.startsWith("code=")) submitted = URLDecoder.decode(body.substring(5), StandardCharsets.UTF_8);
            } catch (RuntimeException malformed) {
                submitted = "";
            }
        }
        int status = checkCode(submitted);
        if (status != 200) {
            String message = status == 429 ? "尝试次数过多，请稍后重试" : "访问码不正确";
            if (status == 429) exchange.getResponseHeaders().set("Retry-After", "60");
            if (api) Server.json(exchange, status, Db.obj("error", message));
            else page(exchange, status, message);
            return;
        }
        String expires = Long.toString(System.currentTimeMillis() / 1000 + SESSION_SECONDS);
        String nonce = java.util.UUID.randomUUID().toString();
        String session = expires + "." + nonce;
        var headers = exchange.getResponseHeaders();
        headers.add("Set-Cookie", COOKIE + "=" + session + "." + signature(session) +
                "; Max-Age=" + SESSION_SECONDS + "; Path=/; Secure; HttpOnly; SameSite=Strict");
        if (api) Server.json(exchange, 200, Db.obj("ok", true));
        else {
            headers.set("Cache-Control", "no-store");
            headers.set("Location", "/");
            exchange.sendResponseHeaders(303, -1);
            exchange.close();
        }
    }

    private synchronized int checkCode(String submitted) {
        if (MessageDigest.isEqual(code, submitted.strip().getBytes(StandardCharsets.UTF_8))) {
            failures = 0;
            retryAfter = 0;
            return 200;
        }
        long now = System.currentTimeMillis();
        if (now < retryAfter) return 429;
        if (++failures < 8) return 403;
        failures = 0;
        retryAfter = now + 60_000;
        return 429;
    }

    private boolean authorized(HttpExchange exchange) {
        var headers = exchange.getRequestHeaders().get("Cookie");
        if (headers == null) return false;
        for (String header : headers) {
            for (String cookie : header.split(";")) {
                String entry = cookie.strip();
                if (entry.startsWith(COOKIE + "=") && valid(entry.substring(COOKIE.length() + 1))) return true;
            }
        }
        return false;
    }

    private boolean valid(String session) {
        if (!session.matches("[0-9]{10,12}\\.[0-9a-f-]{36}\\.[a-zA-Z0-9_-]{43}")) return false;
        int signedLength = session.lastIndexOf('.');
        long expires = Long.parseLong(session.substring(0, session.indexOf('.')));
        if (expires <= System.currentTimeMillis() / 1000) return false;
        return MessageDigest.isEqual(session.substring(signedLength + 1).getBytes(StandardCharsets.UTF_8),
                signature(session.substring(0, signedLength)).getBytes(StandardCharsets.UTF_8));
    }

    private String signature(String session) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(session.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void page(HttpExchange exchange, int status, String message) throws IOException {
        exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
        String html = """
                <!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>拾物商城访问验证</title>
                <style>
                  body{margin:0;background:#f4f7fc;color:#17263d;font:16px/1.5 system-ui,sans-serif}
                  main{box-sizing:border-box;margin:12vh auto 0;width:min(90%%,388px);padding:28px;background:white;border:1px solid #d8e0ec;border-radius:12px}
                  h1{font-size:23px;margin:0 0 20px}label{display:block}
                  input,button{box-sizing:border-box;width:100%%;height:44px;margin-top:8px;border-radius:6px;font:inherit}
                  input{padding:0 10px;border:1px solid #677d9f}button{border:0;background:#1955b0;color:white;cursor:pointer}
                  p{color:#9b251c;margin:12px 0 0}p:empty{display:none}
                </style></head><body><main><h1>拾物商城访问验证</h1>
                <form method="post" action="/access">
                <label for="code">真机测试访问码</label>
                <input id="code" name="code" type="password" maxlength="64" required autocomplete="off">
                <button type="submit">验证并进入</button><p role="alert">%s</p>
                </form></main></body></html>
                """.formatted(message);
        Server.reply(exchange, status, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
    }
}
