import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

public class Server {
    private static final int MAX_PRODUCT_REQUEST = 4_500_000;
    static void reply(HttpExchange x,int status,String type,byte[] content) throws IOException {
        var headers=x.getResponseHeaders();
        headers.set("Content-Type",type);
        headers.set("Cache-Control","no-store");
        headers.set("X-Content-Type-Options","nosniff");
        x.sendResponseHeaders(status,content.length);
        try(var stream=x.getResponseBody()){stream.write(content);}
    }
    static void json(HttpExchange x,int status,JsonObject data) throws IOException {
        reply(x,status,"application/json; charset=utf-8",data.toString().getBytes(StandardCharsets.UTF_8));
    }
    static void api(Shop shop,HttpExchange x) throws IOException {
        try {
            Db.check(x.getRequestMethod().equals("POST") && String.valueOf(x.getRequestHeaders().getFirst("Content-Type")).startsWith("application/json"),"仅接受 JSON 请求");
            String route=x.getRequestURI().getPath().substring(5);
            int max=route.equals("admin/product") ? MAX_PRODUCT_REQUEST : 3_000_000;
            var bytes=x.getRequestBody().readNBytes(max+1);
            Db.check(bytes.length<=max,"请求过大");
            var data=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
            String auth=x.getRequestHeaders().getFirst("Authorization");
            var result=shop.request(route,auth==null?"":auth.replaceFirst("^Bearer ",""),data);
            json(x,200,result);
        } catch(SecurityException e){json(x,401,Db.obj("error",e.getMessage()));}
        catch(IllegalArgumentException e){json(x,400,Db.obj("error",e.getMessage()));}
        catch(JsonParseException|IllegalStateException|ClassCastException|UnsupportedOperationException e){json(x,400,Db.obj("error","数据格式错误"));}
        catch(Exception e){e.printStackTrace();json(x,500,Db.obj("error","保存失败，请重试"));}
    }
    public static void main(String[] args) throws Exception {
        int port=args.length>0?Integer.parseInt(args[0]):8787;
        var local=HttpServer.create(new InetSocketAddress("127.0.0.1",port),0);
        HttpServer external=null;
        if(args.length==4)external=HttpServer.create(new InetSocketAddress("127.0.0.1",Integer.parseInt(args[2])),0);
        var database=Path.of(args.length>1?args[1]:"data/shiwu.db");
        var shop=new Shop(database);
        configure(local,shop,null);
        if(external!=null){
            var credentials=Path.of(args[3]);
            PublicCredentials.prepare(shop,database,credentials);
            configure(external,shop,new PublicAccess(credentials));
            external.start();
            System.out.println("Shiwu tunnel origin http://127.0.0.1:"+external.getAddress().getPort()+"/");
        }
        local.start();
        System.out.println("Shiwu http://127.0.0.1:"+port+"/");
    }

    private static void configure(HttpServer server,Shop shop,PublicAccess access){
        HttpHandler apiHandler=x->api(shop,x);
        server.createContext("/api/",access==null?apiHandler:access.protect(apiHandler));
        var web=Path.of("web").toAbsolutePath().normalize();
        HttpHandler pages=x->{
            String name=x.getRequestURI().getPath().substring(1);
            if(name.isEmpty()) name="admin.html";
            var file=web.resolve(name).normalize();
            if(!file.startsWith(web)||!Files.isRegularFile(file)){x.sendResponseHeaders(404,-1);x.close();return;}
            String mime=switch(name.substring(name.lastIndexOf('.')+1)){
                case "html" -> "text/html; charset=utf-8";
                case "css" -> "text/css; charset=utf-8";
                case "js" -> "text/javascript; charset=utf-8";
                case "jpg" -> "image/jpeg";
                case "ttf" -> "font/ttf";
                case "woff2" -> "font/woff2";
                default -> "application/octet-stream";
            };
            reply(x,200,mime,Files.readAllBytes(file));
        };
        server.createContext("/",access==null?pages:access.protect(pages));
        server.setExecutor(Executors.newFixedThreadPool(4));
    }
}
