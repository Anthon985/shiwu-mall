import java.nio.file.*;
import java.sql.*;
import java.util.*;
import com.google.gson.*;

class Db {
    final Connection db;
    Db(Path file) throws Exception {
        Files.createDirectories(file.toAbsolutePath().getParent());
        db = DriverManager.getConnection("jdbc:sqlite:"+file.toAbsolutePath());
        try (Statement s = db.createStatement()) {
            s.execute("PRAGMA foreign_keys=ON");
            s.execute("PRAGMA busy_timeout=5000");
        }
        db.setAutoCommit(false);
    }

    PreparedStatement prepare(String sql, Object... args) throws SQLException {
        var p = db.prepareStatement(sql);
        for(int i=0;i<args.length;i++) p.setObject(i+1,args[i]);
        return p;
    }

    int run(String sql,Object... args) throws SQLException {
        try(var p=prepare(sql,args)){return p.executeUpdate();}
    }

    List<JsonObject> rows(String sql,Object... args) throws SQLException {
        var out=new ArrayList<JsonObject>();
        try(var p=prepare(sql,args);var r=p.executeQuery()){
            var meta=r.getMetaData();
            while(r.next()){
                var o=new JsonObject();
                for(int i=1;i<=meta.getColumnCount();i++){
                    String k=meta.getColumnLabel(i);
                    Object v=r.getObject(i);
                    if(v==null) continue;
                    if(Set.of("active","deleted","enabled","checked","preferred").contains(k)) o.addProperty(k,r.getBoolean(i));
                    else if(v instanceof Number n) o.addProperty(k,n);
                    else o.addProperty(k,v.toString());
                }
                out.add(o);
            }
        }
        return out;
    }

    JsonObject one(String sql,Object... args) throws SQLException {
        var result=rows(sql,args);
        return result.isEmpty()?null:result.get(0);
    }

    static final Gson JSON=new Gson();
    static JsonObject obj(Object... fields){
        var o=new JsonObject();
        for(int i=0;i<fields.length;i+=2) o.add((String)fields[i],JSON.toJsonTree(fields[i+1]));
        return o;
    }
    static String str(JsonObject o,String k){return o.has(k)?o.get(k).getAsString():"";}
    static void check(boolean pass,String message){
        if(!pass) throw new IllegalArgumentException(message);
    }
    static String field(JsonObject o,String k,int max){
        var s=str(o,k).strip();
        check(!s.isEmpty() && s.length()<=max,"请检查必填信息及长度");
        return s;
    }
    static int num(JsonObject o,String k,int min,int max){
        var s=str(o,k);
        check(s.matches("[0-9]{1,9}"),"请输入有效整数");
        int n=Integer.parseInt(s);
        check(n>=min && n<=max,"数值应在 "+min+" 至 "+max+" 之间");
        return n;
    }
    static boolean flag(JsonObject o,String k){
        check(o.has(k) && o.get(k).isJsonPrimitive() && o.getAsJsonPrimitive(k).isBoolean(),"缺少状态");
        return o.get(k).getAsBoolean();
    }
}
