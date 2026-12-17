import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.time.Instant;
import java.security.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

class Shop extends Db {
    static String id(){return UUID.randomUUID().toString();}
    static String now(){return Instant.now().toString();}
    static final String CART="""
        SELECT p.id,p.name,p.subtitle,COALESCE(NULLIF(json_extract(v.value,'$.image'),''),p.image) image,
            c.spec,p.sellerId,CASE WHEN p.sellerId IS NULL THEN '拾物自营' ELSE COALESCE(NULLIF(u.nickname,''),a.username,'已注销店铺') END store,
            COALESCE(json_extract(v.value,'$.price'),p.price) price,
            (p.active AND (p.sellerId IS NULL OR COALESCE(a.enabled,0)=1)
                AND (v.value IS NOT NULL OR (p.specs='[]' AND c.spec=''))) active,
            c.quantity,c.checked,COALESCE(json_extract(v.value,'$.price'),p.price)*c.quantity subtotal
        FROM cart c JOIN products p ON c.productId=p.id LEFT JOIN accounts a ON p.sellerId=a.id
        LEFT JOIN users u ON u.id=a.id
        LEFT JOIN json_each(p.specs) v ON json_extract(v.value,'$.name')=c.spec
        WHERE c.userId=? ORDER BY c.rowid
        """;
    static final String CATALOG="""
        SELECT p.*,c.name category,u.uid storeUid,
            CASE WHEN p.sellerId IS NULL THEN '拾物自营' ELSE COALESCE(NULLIF(u.nickname,''),a.username,'已注销店铺') END store
        FROM products p JOIN categories c ON c.id=p.categoryId
        LEFT JOIN accounts a ON a.id=p.sellerId LEFT JOIN users u ON u.id=a.id
        WHERE p.deleted=0
        """;

    Shop(Path file) throws Exception {
        super(file);
        try {
            int v=one("PRAGMA user_version").get("user_version").getAsInt();
            check(v<=4,"请使用更新的服务版本");
            if(v==0) script("schema.sql");
            if(v<2) script("migrate-v2.sql");
            if(v<3)script("migrate-v3.sql");
            if(v<4)script("migrate-v4.sql");
            if(v==0) seed();
            if(v<3){
                // Existing cart rows retain their original meaning.
                run("""
                    UPDATE products SET specs=json_array(json_object('name','标准款','price',price),
                     json_object('name','礼盒款','price',price+1200),json_object('name','双件装','price',price*2))
                    WHERE ((id='p5' AND name='暖光阅读台灯' AND price=12900) OR (id='p7' AND name='方寸蓝牙音箱' AND price=8900) OR (id='p8' AND name='时刻随拍相机' AND price=129900))
                    AND NOT EXISTS(SELECT 1 FROM cart WHERE productId=products.id)
                    """);
            }
            db.commit();
        } catch(Exception e){db.rollback();throw e;}
    }

    private void script(String name) throws Exception {
        for(String sql:Files.readString(Path.of("server",name)).split(";"))
            if(!sql.isBlank())try(var stmt=db.createStatement()){stmt.execute(sql);}
    }

    void seed() throws Exception {
        run("INSERT INTO categories VALUES ('c1','数码',10),('c2','桌面',20),('c3','随行',30)");
        for(var node:JsonParser.parseString(Files.readString(Path.of("server/products.json"))).getAsJsonArray())
            saveProduct(node.getAsJsonObject(),true,null);
        register("admin","admin2026","admin");
        var seller=register("seller_demo","seller2026","seller");
        run("UPDATE products SET sellerId=? WHERE id IN ('p1','p4','p5')",seller);
        String uid=register("lin_demo","demo2026","user");
        for(String list:List.of("p2","p3,p6")){
            for(String product:list.split(",")) run("INSERT INTO cart(userId,productId,quantity,checked) VALUES(?,?,1,1)",uid,product);
            checkout(uid,obj("requestId",id(),"name","林同学","phone","00080000000","address","湖南省湘潭市 学生公寓","items",rows(CART,uid)));
        }
        run("INSERT INTO cart(userId,productId,quantity,checked) VALUES(?,'p1',1,1),(?,'p4',2,1)",uid,uid);
    }

    static String derive(String password,String salt) throws Exception {
        var spec=new PBEKeySpec(password.toCharArray(),Base64.getDecoder().decode(salt),160000,256);
        return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
    }
    String register(String name,String password,String role) throws Exception {
        check(name.matches("[a-zA-Z0-9_]{4,20}"),"用户名需为4至20位字母、数字或下划线");
        check(password.length()>=8 && password.length()<=64,"密码长度需为8至64个字符");
        check(one("SELECT id FROM users WHERE username=?",name)==null,"用户名已存在");
        var bytes=new byte[16];new SecureRandom().nextBytes(bytes);
        String salt=Base64.getEncoder().encodeToString(bytes), uid=id();
        run("INSERT INTO users(id,username,salt,hash,role,createdAt) VALUES(?,?,?,?,?,?)",uid,name,salt,derive(password,salt),role.equals("seller")?"user":role,now());
        run("UPDATE users SET uid='sw'||(100000+rowid),nickname=username WHERE id=?",uid);
        if(role.equals("seller"))run("INSERT INTO sellers VALUES(?)",uid);
        return uid;
    }

    synchronized JsonObject request(String route,String token,JsonObject b) throws Exception {
        try {
            JsonObject result=dispatch(route,token,b);
            db.commit();
            return result;
        } catch(Exception e){db.rollback();throw e;}
    }

    JsonObject dispatch(String route,String token,JsonObject b) throws Exception {
        boolean admin=route.startsWith("admin/");
        String name=str(b,"username").strip(),pass=str(b,"password");
        if(route.equals("register")){
            register(name,pass,"user");
            return obj("ok",true);
        }
        if(route.equals("login")||route.equals("admin/login")){
            var u=one("SELECT * FROM accounts WHERE username=? AND "+(admin?"role IN ('seller','admin')":"role='user'"),name);
            check(u!=null && pass.length()<=64 && MessageDigest.isEqual(derive(pass,str(u,"salt")).getBytes(),str(u,"hash").getBytes()),"账号或密码不正确");
            check(flag(u,"enabled"),"该账号已停用");
            token=id();
            run("DELETE FROM sessions WHERE expires<=?",System.currentTimeMillis());
            run("INSERT INTO sessions VALUES (?,?,?)",token,str(u,"id"),System.currentTimeMillis()+86400000L);
            var response=state(u,admin);
            response.addProperty("token",token);
            return response;
        }
        if(route.equals("logout")){
            run("DELETE FROM sessions WHERE token=?",token);
            return obj("ok",true);
        }
        if(route.equals("state") && token.isBlank()) return state(null,false);
        var u=one("SELECT u.id,u.username,u.role,u.enabled FROM accounts u JOIN sessions s ON u.id=s.userId WHERE s.token=? AND s.expires>? AND u.enabled=1 AND "+
                (admin?"role IN ('admin','seller')":"role='user'"),token,System.currentTimeMillis());
        if(u==null) throw new SecurityException("登录已失效或账号不可用，请重新登录");
        var uid=str(u,"id");
        boolean seller="seller".equals(str(u,"role"));
        if(seller)check(Set.of("admin/state","admin/product","admin/order","admin/message","admin/message/read","admin/decision","admin/profile").contains(route),"卖家没有该权限");
        String orderId=null,addressId=null;
        switch(route){
            case "state","admin/state" -> {}
            case "address" -> addressId=address(uid,b);
            case "profile","admin/profile" -> profile(uid,b);
            case "claim" -> applyClaim(uid,b);
            case "message","admin/message","admin/decision" -> conversation(uid,b,admin,seller,route.equals("admin/decision"));
            case "message/read","admin/message/read" -> {
                readMessages(uid,b,admin,seller);
                return obj("ok",true);
            }
            case "cancel" -> {
                String k=field(b,"id",80);
                check(run("UPDATE orders SET status='已取消',cancelReason='买家在发货前申请取消' WHERE id=? AND userId=? AND status='已提交'",k,uid)==1,"订单状态已变化，无法取消");
                run("INSERT INTO history(orderId,status,at,actor) VALUES(?,'已取消',?,'买家')",k,now());
            }
            case "receive" -> {
                String k=field(b,"id",80);
                check(run("UPDATE orders SET status='已完成' WHERE id=? AND userId=? AND status='已发货'",k,uid)==1,"订单状态已变化，请刷新");
                run("INSERT INTO history(orderId,status,at,actor) VALUES(?,'已完成',?,'买家签收')",k,now());
            }
            case "cart" -> cart(uid,b);
            case "checkout/status" -> {
                var saved=one("SELECT id FROM orders WHERE userId=? AND requestId=?",uid,field(b,"requestId",80));
                if(saved==null) return obj("found",false);
                var snapshot=state(u,false);
                snapshot.addProperty("found",true);
                snapshot.addProperty("orderId",str(saved,"id"));
                return snapshot;
            }
            case "checkout" -> orderId=checkout(uid,b);
            case "admin/product" -> saveProduct(b,false,seller?uid:null);
            case "admin/category" -> category(b);
            case "admin/order" -> {
                if(seller){
                    check(one("SELECT id FROM orders WHERE id=? AND sellerId=?",str(b,"id"),uid)!=null,"无权处理该订单");
                    check(!"已完成".equals(str(b,"status")),"请等待买家确认签收");
                }
                fulfill(b,seller?"卖家":"管理员");
            }
            case "admin/seller" -> register(name,pass,"seller");
            case "admin/user" -> manageAccount(b);
            default -> throw new IllegalArgumentException("未知操作");
        }
        var result=state(u,admin);
        if(addressId!=null)result.addProperty("addressId",addressId);
        if(orderId!=null)result.addProperty("orderId",orderId);
        return result;
    }

    JsonObject state(JsonObject u,boolean admin) throws Exception {
        boolean seller=admin && "seller".equals(str(u,"role"));
        String uid=u==null?"":str(u,"id");
        var catalog=seller?rows(CATALOG+"AND p.sellerId=? ORDER BY p.rowid",uid):
            rows(CATALOG+(admin?"":"AND p.active=1 AND (p.sellerId IS NULL OR a.enabled=1) ")+"ORDER BY p.rowid");
        for(var product:catalog){
            if(admin)product.addProperty("version",productVersion(product));
            product.add("specs",JsonParser.parseString(str(product,"specs")));
        }
        var out=obj("categories",rows("SELECT * FROM categories ORDER BY sort,rowid"),"catalog",catalog);
        if(u==null)return out;
        var account=one("SELECT id,uid,username,nickname,avatar,enabled FROM users WHERE id=?",uid);
        account.addProperty("role",str(u,"role"));
        out.add(admin?"admin":"user",account);
        if(admin){
            if(!seller)out.add("users",JSON.toJsonTree(rows("SELECT a.id,u.uid,u.nickname,a.username,a.role,a.enabled,a.createdAt FROM accounts a JOIN users u ON u.id=a.id WHERE a.role<>'admin' ORDER BY a.createdAt DESC")));
        }else{
            out.add("cart",JSON.toJsonTree(rows(CART,uid)));
            out.add("addresses",JSON.toJsonTree(rows("SELECT id,name,phone,address,preferred,region,tag FROM addresses WHERE userId=? ORDER BY preferred DESC,rowid DESC",uid)));
            var avatars=new JsonObject();
            for(var store:rows("""
                SELECT DISTINCT u.id,u.avatar FROM orders o JOIN users u ON u.id=o.sellerId
                WHERE o.userId=? AND u.archived=0 AND u.avatar<>''
                """,uid)) avatars.addProperty(str(store,"id"),str(store,"avatar"));
            out.add("storeAvatars",avatars);
        }
        var orders=rows("SELECT o.*,CASE WHEN o.sellerId IS NULL THEN '拾物自营' ELSE COALESCE(NULLIF(u.nickname,''),a.username,'已注销店铺') END store "+
            "FROM orders o LEFT JOIN accounts a ON a.id=o.sellerId LEFT JOIN users u ON u.id=a.id WHERE "+
            (seller?"o.sellerId=?":admin?"?<>''":"o.userId=?")+" ORDER BY o.rowid DESC",uid);
        int unreadTotal=0;
        for(var o:orders){
            var key=str(o,"id");
            o.remove("requestId");
            if(seller){o.remove("userId");o.remove("batchId");}
            o.addProperty("number",key);
            o.add("recipient",obj("name",o.remove("name"),"phone",o.remove("phone"),"address",o.remove("address")));
            if(o.has("company")) o.add("shipment",obj("company",o.remove("company"),"tracking",o.remove("tracking")));
            o.add("items",JSON.toJsonTree(rows("SELECT * FROM items WHERE orderId=? ORDER BY rowid",key)));
            if(!admin||seller||!o.has("sellerId")){
                var claims=rows("SELECT * FROM claims WHERE orderId=? ORDER BY rowid DESC",key);
                for(var claim:claims){
                    var messages=rows("SELECT id,actor,body,createdAt,readAt,("+incomingMessages(admin)+") incoming FROM messages WHERE claimId=? ORDER BY id",str(claim,"id"));
                    int unread=0;
                    for(var message:messages){
                        if(message.remove("incoming").getAsInt()==1&&!message.has("readAt"))unread++;
                    }
                    claim.addProperty("unreadMessages",unread);
                    claim.add("messages",JSON.toJsonTree(messages));
                    unreadTotal+=unread;
                }
                o.add("claims",JSON.toJsonTree(claims));
                if(admin)o.add("buyer",one("SELECT uid,nickname FROM users WHERE id=?",str(one("SELECT userId FROM orders WHERE id=?",key),"userId")));
            }
            o.add("history",JSON.toJsonTree(rows("SELECT status,at,actor FROM history WHERE orderId=? ORDER BY id",key)));
        }
        out.add("orders",JSON.toJsonTree(orders));
        out.addProperty("unreadMessages",unreadTotal);
        return out;
    }

    void cart(String uid,JsonObject b) throws Exception {
        String pid=str(b,"id"),spec=str(b,"spec"),op=str(b,"op");
        if(op.equals("all")){
            run("UPDATE cart SET checked=? WHERE userId=? AND productId IN (SELECT id FROM products WHERE active=1)",flag(b,"checked"),uid);
            return;
        }
        if(op.equals("remove")){
            run("DELETE FROM cart WHERE userId=? AND productId=? AND spec=?",uid,pid,spec);
            return;
        }
        check(one("SELECT id FROM products WHERE id=? AND active=1 AND deleted=0 AND (sellerId IS NULL OR sellerId IN (SELECT id FROM accounts WHERE enabled=1))",pid)!=null,"商品已下架，请刷新");
        check(one("SELECT 1 FROM products WHERE id=? AND ((specs='[]' AND ?='') OR EXISTS(SELECT 1 FROM json_each(specs) WHERE json_extract(value,'$.name')=?))",pid,spec,spec)!=null,"请重新选择在售规格");
        var old=one("SELECT quantity FROM cart WHERE userId=? AND productId=? AND spec=?",uid,pid,spec);
        check(old!=null||op.equals("add"),"购物车已变化，请刷新");
        if(op.equals("check")) run("UPDATE cart SET checked=? WHERE userId=? AND productId=? AND spec=?",flag(b,"checked"),uid,pid,spec);
        else {
            check(op.equals("add")||op.equals("set"),"无效操作");
            int n=num(b,"quantity",1,99);
            if(old!=null && op.equals("add")) n+=old.get("quantity").getAsInt();
            check(n<=99,"同一商品最多购买99件");
            if(old==null)run("INSERT INTO cart VALUES(?,?,?,1,?)",uid,pid,n,spec);
            else run("UPDATE cart SET quantity=?,checked=CASE WHEN ?='add' THEN 1 ELSE checked END WHERE userId=? AND productId=? AND spec=?",n,op,uid,pid,spec);
        }
    }
    String checkout(String uid,JsonObject b) throws Exception {
        var request=field(b,"requestId",80);
        var previous=one("SELECT id,userId FROM orders WHERE requestId=?",request);
        if(previous!=null){
            check(uid.equals(str(previous,"userId")),"提交标识无效");
            return str(previous,"id");
        }
        String name=field(b,"name",30),phone=field(b,"phone",20),address=field(b,"address",200);
        check(phone.matches("[0-9+ -]{6,20}") && phone.replaceAll("[^0-9]","").length()>=6,"联系电话格式有误");
        var selected=rows(CART,uid).stream().filter(i->flag(i,"checked") && flag(i,"active")).toList();
        var input=b.getAsJsonArray("items");
        String changed="商品、价格或数量已变化，请返回购物车核对";
        check(!selected.isEmpty() && input!=null && input.size()==selected.size(),changed);

        for(int i=0;i<selected.size();i++){
            var item=selected.get(i);
            var expected=input.get(i).getAsJsonObject();
            for(var key:List.of("id","quantity","price","spec")) check(str(item,key).equals(str(expected,key)),changed);

        }
        var groups=new LinkedHashMap<String,List<JsonObject>>();
        for(var i:selected)groups.computeIfAbsent(str(i,"sellerId"),k->new ArrayList<>()).add(i);
        String first=null;
        for(var group:groups.entrySet()){
            var key="SW"+System.currentTimeMillis()+id().substring(0,6);
            var time=now();
            long amount=group.getValue().stream().mapToLong(i->i.get("subtotal").getAsLong()).sum();
            if(first==null)first=key;
            run("INSERT INTO orders(id,userId,requestId,createdAt,status,total,name,phone,address,sellerId,batchId) VALUES(?,?,?,?,'已提交',?,?,?,?,?,?)",
                key,uid,key.equals(first)?request:id(),time,amount,name,phone,address,group.getKey().isEmpty()?null:group.getKey(),first);
            for(var i:group.getValue()){
                run("INSERT INTO items VALUES(?,?,?,?,?,?,?,?,(SELECT c.name FROM products p JOIN categories c ON c.id=p.categoryId WHERE p.id=?),?)",
                    key,str(i,"id"),str(i,"name"),str(i,"image"),str(i,"subtitle"),i.get("price").getAsLong(),i.get("quantity").getAsInt(),i.get("subtotal").getAsLong(),str(i,"id"),str(i,"spec"));
                run("DELETE FROM cart WHERE userId=? AND productId=? AND spec=?",uid,str(i,"id"),str(i,"spec"));
            }
            run("INSERT INTO history(orderId,status,at,actor) VALUES(?,'已提交',?,'用户')",key,time);
        }
        return first;
    }

    void fulfill(JsonObject b,String actor) throws Exception {
        var key=str(b,"id");
        String status=str(b,"status"),msg="订单状态已变化，请重新读取订单";
        int count=switch(status){
            case "已发货" -> {
                var s=b.getAsJsonObject("shipment");
                check(s!=null && str(s,"tracking").matches("[A-Za-z0-9-]{5,40}"),"请检查物流单号");
                yield run("UPDATE orders SET status=?,company=?,tracking=? WHERE id=? AND status='已提交'",status,field(s,"company",30),str(s,"tracking"),key);
            }
            case "已取消" -> run("UPDATE orders SET status=?,cancelReason=? WHERE id=? AND status='已提交'",status,field(b,"cancelReason",200),key);
            case "已完成" -> run("UPDATE orders SET status=? WHERE id=? AND status='已发货'",status,key);
            default -> throw new IllegalArgumentException("无效的订单状态");
        };
        check(count==1,msg);
        run("INSERT INTO history(orderId,status,at,actor) VALUES(?,?,?,?)",key,status,now(),actor);
    }

    String address(String uid,JsonObject b) throws Exception {
        String key=str(b,"id"),op=str(b,"op");
        var old=one("SELECT preferred FROM addresses WHERE id=? AND userId=?",key,uid);
        check(old!=null || (key.isEmpty() && op.equals("save")),"地址不存在，请刷新");
        switch(op){
            case "delete" -> run("DELETE FROM addresses WHERE id=? AND userId=?",key,uid);
            case "default" -> {
                run("UPDATE addresses SET preferred=0 WHERE userId=?",uid);
                run("UPDATE addresses SET preferred=1 WHERE id=? AND userId=?",key,uid);
            }
            case "save" -> {
                String name=field(b,"name",30),phone=field(b,"phone",20),address=field(b,"address",200);
                check(phone.matches("[0-9+ -]{6,20}") && phone.replaceAll("[^0-9]","").length()>=6,"联系电话格式有误");
                boolean preferred=flag(b,"preferred") || old!=null && flag(old,"preferred");
                if(preferred)run("UPDATE addresses SET preferred=0 WHERE userId=?",uid);
                String region=str(b,"region").strip(),tag=str(b,"tag").strip();
                check(region.length()<=80 && tag.length()<=12 && (region.isEmpty() || address.startsWith(region+" ")),"请检查地区和标签");
                if(old==null){key=id();run("INSERT INTO addresses VALUES(?,?,?,?,?,?,?,?)",key,uid,name,phone,address,preferred,region,tag);}
                else run("UPDATE addresses SET name=?,phone=?,address=?,preferred=?,region=?,tag=? WHERE id=? AND userId=?",name,phone,address,preferred,region,tag,key,uid);
            }
            default -> throw new IllegalArgumentException("无效操作");
        }
        if(one("SELECT id FROM addresses WHERE userId=? AND preferred=1",uid)==null)
            run("UPDATE addresses SET preferred=1 WHERE id=(SELECT id FROM addresses WHERE userId=? ORDER BY rowid DESC LIMIT 1)",uid);
        return key;
    }

    void manageAccount(JsonObject b) throws Exception {
        String key=field(b,"id",80);
        check(one("SELECT id FROM accounts WHERE id=? AND role<>'admin'",key)!=null,"账号不存在");
        boolean deleting="delete".equals(str(b,"op"));
        boolean enabled=!deleting && flag(b,"enabled");
        if(!enabled)run("DELETE FROM sessions WHERE userId=?",key);
        if(!deleting){
            run("UPDATE users SET enabled=? WHERE id=?",enabled,key);
            return;
        }
        run("DELETE FROM addresses WHERE userId=?",key);
        run("DELETE FROM cart WHERE userId=?",key);
        run("UPDATE products SET active=0,deleted=1,categoryId=NULL WHERE sellerId=?",key);
        run("UPDATE users SET archived=1,enabled=0,avatar='',nickname='已注销',username=?,salt='',hash='' WHERE id=?","removed-"+id(),key);
    }

    void category(JsonObject b) throws Exception {
        String key=str(b,"id");
        if("delete".equals(str(b,"op"))){
            check(one("SELECT id FROM products WHERE categoryId=?",key)==null,"该分类仍有商品，请先调整商品归属");
            check(run("DELETE FROM categories WHERE id=?",key)==1,"分类已删除");
            return;
        }
        String name=field(b,"name",12);
        int sort=num(b,"sort",0,999);
        check(!name.equals("全部") && one("SELECT id FROM categories WHERE name=? AND id<>?",name,key)==null,"分类名称已存在或为保留项");
        if(key.isEmpty()) run("INSERT INTO categories VALUES(?,?,?)",id(),name,sort);
        else check(run("UPDATE categories SET name=?,sort=? WHERE id=?",name,sort,key)==1,"分类已删除");
    }

    // The admin form is valid only for the exact snapshot the editor opened.
    static String productVersion(JsonObject row) throws NoSuchAlgorithmException {
        var bytes=row.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    void saveProduct(JsonObject p,boolean seed,String seller) throws Exception {
        String key=str(p,"id"),op=str(p,"op");
        if(!seed && !key.isEmpty()){
            var current=one(CATALOG+"AND p.id=?",key);
            check(current!=null,"商品已移除");
            check(seller==null||seller.equals(str(current,"sellerId")),"无权修改其他店铺商品");
            check(productVersion(current).equals(str(p,"version")),"商品已变化，请重新读取后再操作");
        }
        if(op.equals("delete")){
            check(run("UPDATE products SET active=0,deleted=1,categoryId=NULL WHERE id=? AND deleted=0",key)==1,"商品已移除");
            return;
        }
        if(op.equals("toggle")){
            check(run("UPDATE products SET active=? WHERE id=? AND deleted=0",flag(p,"active"),key)==1,"商品已移除");
            return;
        }
        var c=one("SELECT id FROM categories WHERE name=?",str(p,"category"));
        check(c!=null,"分类已变化，请重新选择");
        String name=field(p,"name",80),subtitle=str(p,"subtitle"),material=str(p,"material"),description=field(p,"description",2000);
        check(subtitle.length()<=80 && material.length()<=100,"简述或商品信息过长");
        String img=field(p,"image",2800000);
        if(img.startsWith("data:")){
            check(img.matches("(?s)data:image/(jpeg|png|webp);base64,.*"),"不支持的图片类型");
            byte[] bytes=Base64.getDecoder().decode(img.substring(img.indexOf(',')+1));
            check(bytes.length>0 && bytes.length<=2097152,"图片大小超出限制");
        } else check(img.matches("[a-z]+") && Files.exists(Path.of("web/assets",img+".jpg")),"请选择商品图片");
        int price=num(p,"price",0,999999999);
        boolean active=seed||flag(p,"active");
        JsonArray specs=new JsonArray();
        if(p.has("specs")){
            var input=p.getAsJsonArray("specs");
            check(input.size()<=24,"规格最多 24 种");
            Set<String> seen=new HashSet<>();
            for(var row:input){
                var option=row.getAsJsonObject();
                String label=field(option,"name",36);
                check(seen.add(label),"规格名称重复");
                int cents=num(option,"price",0,999999999);
                price=specs.isEmpty()?cents:Math.min(price,cents);
                var spec=obj("name",label,"price",cents);
                String specImage=str(option,"image");
                if(!specImage.isEmpty()){
                    String prefix="data:image/jpeg;base64,";
                    check(specImage.startsWith(prefix)&&specImage.length()<=65559,"规格图片格式错误或过大");
                    int size=Base64.getDecoder().decode(specImage.substring(prefix.length())).length;
                    check(size>0&&size<=49152,"规格图片大小超出限制");
                    spec.addProperty("image",specImage);
                }
                specs.add(spec);
            }
        }else if(!key.isEmpty()&&!seed){
            check("[]".equals(str(one("SELECT specs FROM products WHERE id=?",key),"specs")),"请刷新后编辑商品规格");
        }
        if(key.isEmpty()||seed)
            run("INSERT INTO products VALUES(?,?,?,?,?,?,?,?,?,0,?,?)",seed?key:id(),str(c,"id"),name,subtitle,description,material,img,price,active,seller,specs.toString());
        else check(run("UPDATE products SET categoryId=?,name=?,subtitle=?,description=?,material=?,image=?,price=?,active=?,specs=? WHERE id=? AND deleted=0",str(c,"id"),name,subtitle,description,material,img,price,active,specs.toString(),key)==1,"商品已移除");
    }

    void profile(String uid,JsonObject b) throws Exception {
        String nick=field(b,"nickname",24),avatar=str(b,"avatar");
        if(!avatar.isEmpty()){
            check(avatar.startsWith("data:image/jpeg;base64,")&&avatar.length()<180000,"请使用小于 128 KB 的头像");
            try(var stream=javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(Base64.getDecoder().decode(avatar.substring(23))))){
                var readers=javax.imageio.ImageIO.getImageReaders(stream);
                check(readers.hasNext(),"头像无法识别");
                var reader=readers.next();
                try{
                    reader.setInput(stream);
                    check(reader.getFormatName().equalsIgnoreCase("JPEG")&&reader.getWidth(0)<=512&&reader.getHeight(0)<=512,"头像尺寸过大");
                    reader.read(0);
                }finally{reader.dispose();}
            }catch(java.io.IOException e){throw new IllegalArgumentException("头像无法读取");}
        }
        run("UPDATE users SET nickname=?,avatar=? WHERE id=?",nick,avatar,uid);
    }
    void applyClaim(String uid,JsonObject b) throws Exception {
        String order=field(b,"orderId",80),pid=field(b,"productId",80),spec=str(b,"spec");
        check(one("""
            SELECT 1 FROM orders o JOIN items i ON i.orderId=o.id WHERE o.userId=? AND o.id=? AND
             o.status IN ('已发货','已完成') AND i.productId=? AND i.spec=?
            """,uid,order,pid,spec)!=null,"该商品当前不可申请售后");
        check(one("SELECT 1 FROM claims WHERE orderId=? AND productId=? AND spec=? AND stage<>'已拒绝'",order,pid,spec)==null,"该商品已有售后申请");
        String kind=str(b,"kind"),reason=str(b,"reason"),note=str(b,"note").strip();
        check(Set.of("退货","换货").contains(kind),"请选择售后类型");
        check(Set.of("质量问题","商品破损","错发漏发","与描述不符","不需要了","其他").contains(reason),"请选择原因");
        check(note.length()<=500&&(!reason.equals("其他")||!note.isEmpty()),"请补充具体原因，最多 500 字");
        run("INSERT INTO claims VALUES(?,?,?,?,?,?,?,'待处理',?)",id(),order,pid,spec,kind,reason,note,now());
    }
    JsonObject requireConversation(String key,String uid,boolean admin,boolean seller) throws Exception {
        var claim=one("SELECT c.stage,o.sellerId,o.userId FROM claims c JOIN orders o ON o.id=c.orderId WHERE c.id=?",key);
        check(claim!=null && (seller?uid.equals(str(claim,"sellerId")):admin?!claim.has("sellerId"):uid.equals(str(claim,"userId"))),"无权查看该售后");
        return claim;
    }
    static String incomingMessages(boolean admin){
        return admin?"actor='买家'":"actor IN ('商家','系统')";
    }
    void readMessages(String uid,JsonObject b,boolean admin,boolean seller) throws Exception {
        String key=field(b,"id",80);
        requireConversation(key,uid,admin,seller);
        String through=field(b,"throughId",19);
        check(through.matches("[1-9][0-9]{0,18}"),"请选择有效消息");
        String incoming=incomingMessages(admin);
        check(one("SELECT 1 FROM messages WHERE claimId=? AND id=? AND "+incoming,key,through)!=null,"请选择该会话中的接收消息");
        run("UPDATE messages SET readAt=? WHERE claimId=? AND id<=? AND readAt IS NULL AND "+incoming,now(),key,through);
    }
    void conversation(String uid,JsonObject b,boolean admin,boolean seller,boolean decision) throws Exception {
        String key=field(b,"id",80);
        var claim=requireConversation(key,uid,admin,seller);
        String stage=str(claim,"stage"),actor=admin?"商家":"买家";
        String message=str(b,"body").strip();
        check(message.length()<=500,"消息不能超过 500 字");
        if(decision){
            String next=str(b,"stage");
            check(stage.equals("待处理")&&Set.of("已同意","已拒绝").contains(next)||stage.equals("已同意")&&next.equals("已办结"),"处理状态已变化，请刷新");
            check(!next.equals("已拒绝")||!message.isEmpty(),"请先填写拒绝理由");
            run("UPDATE claims SET stage=? WHERE id=?",next,key);
            actor="系统";
            message="商家"+next+(message.isEmpty()?"":" · "+message);
        }else{
            check(!message.isEmpty(),"请输入消息");
            check(stage.equals("待处理")||stage.equals("已同意"),"本次售后已结束");
        }
        run("INSERT INTO messages(claimId,actor,body,createdAt) VALUES(?,?,?,?)",key,actor,message,now());
    }
}
