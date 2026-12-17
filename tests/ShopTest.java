import com.google.gson.*;
import java.nio.file.*;
import java.util.*;

public class ShopTest extends Db {
    ShopTest(Path p)throws Exception{super(p);}
    static Shop shop;
    static int passed;
    static void verify(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
        System.out.println("PASS "+name);passed++;
    }
    static JsonObject request(String path,String token,Object... args)throws Exception{
        return shop.request(path,token,obj(args));
    }
    static void denied(String label,String path,String token,JsonObject data,String error)throws Exception {
        try {shop.request(path,token,data);throw new AssertionError(label);}
        catch(IllegalArgumentException|SecurityException e){verify(e.getMessage().contains(error),label);}
    }
    static JsonObject first(JsonObject data,String key){
        return data.getAsJsonArray(key).get(0).getAsJsonObject();
    }
    static JsonObject product(String name,int price){
        return obj("name",name,"price",price,"category","桌面","image","lamp","description","测试商品","active",true);
    }
    static String version(JsonObject state,String id){
        for(var item:state.getAsJsonArray("catalog"))
            if(id.equals(str(item.getAsJsonObject(),"id")))return str(item.getAsJsonObject(),"version");
        throw new AssertionError("product missing");
    }
    public static void main(String[] args)throws Exception{
        Path file=Files.createTempFile("shiwu-test-", ".db");
        shop=new Shop(file);
        var publicList=request("state","");
        verify(publicList.getAsJsonArray("catalog").size()==9&&!publicList.has("orders"),"guest catalog");
        var demo=obj("username","lin_demo","password","demo2026");
        denied("user on admin page","admin/login","",demo,"密码");
        var admin=shop.request("admin/login","",obj("username","admin","password","admin2026"));
        String a=str(admin,"token");
        var d=shop.request("login","",demo);
        String other=str(d,"token");
        verify(d.getAsJsonArray("orders").size()==2 && !d.has("users"),"demo history");
        var account=obj("username","test_buyer","password","password1122");
        shop.request("register","",account);
        denied("duplicate username","register","",obj("username","TEST_buyer","password","password1122"),"已存在");
        var buyer=shop.request("login","",account);
        String u=str(buyer,"token"),uid=str(buyer.getAsJsonObject("user"),"id");
        verify(buyer.getAsJsonArray("orders").size()==0&&buyer.getAsJsonArray("cart").size()==0,"new account isolated");
        denied("role check","admin/user",u,obj("id",uid,"enabled",false),"登录");
        denied("quantity limit","cart",u,obj("op","add","id","p6","quantity",100),"99");
        denied("category in use","admin/category",a,obj("op","delete","id","c1"),"仍有商品");
        var c=request("admin/category",a,"name","新分类","sort",1);
        String cat=str(first(c,"categories"),"id");
        request("admin/category",a,"name","改名","sort",2,"id",cat);
        verify(request("admin/category",a,"op","delete","id",cat).getAsJsonArray("categories").size()==3,"category CRUD");
        var p=product("示例商品",1250);
        var products=shop.request("admin/product",a,p).getAsJsonArray("catalog");
        var id=str(products.get(products.size()-1).getAsJsonObject(),"id");p.addProperty("id",id);
        request("cart",u,"op","add","id","p6","quantity",1);
        request("cart",u,"op","add","id","p6","quantity",1);
        request("cart",u,"op","add","id",id,"quantity",3);
        request("cart",u,"op","add","id","p3","quantity",1);
        var items=request("cart",u,"op","check","id","p3","checked",false).getAsJsonArray("cart");
        items.remove(2);
        verify(items.size()==2&&items.get(0).getAsJsonObject().get("quantity").getAsInt()==2,"merge");
        var order=obj("items",items,"requestId","unique","name","Lin","phone","00080000000","address","校区".repeat(100));
        var lookup=obj("requestId","unique");
        verify(!flag(shop.request("checkout/status",u,lookup),"found") && request("state",u).getAsJsonArray("orders").size()==0,"lookup never submits");
        var original=products.get(products.size()-1).getAsJsonObject();
        p.addProperty("version",str(original,"version"));
        p.addProperty("price",999);
        var changed=shop.request("admin/product",a,p);
        denied("stale edit rejected","admin/product",a,original,"已变化");
        denied("stale toggle rejected","admin/product",a,obj("op","toggle","id",id,"active",false,"version",str(original,"version")),"已变化");
        denied("stale deletion rejected","admin/product",a,obj("op","delete","id",id,"version",str(original,"version")),"已变化");
        p.addProperty("version",version(changed,id));
        denied("price changed","checkout",u,order,"核对");
        p.addProperty("price",1250);changed=shop.request("admin/product",a,p);
        changed=request("admin/product",a,"id",id,"op","toggle","active",false,"version",version(changed,id));
        denied("unavailable product","checkout",u,order,"核对");
        changed=request("admin/product",a,"id",id,"op","toggle","active",true,"version",version(changed,id));
        // Fail inside the transaction after creating the order and removing the first cart row.
        shop.run("CREATE TRIGGER fail_test BEFORE INSERT ON items WHEN NEW.quantity=3 BEGIN SELECT RAISE(ABORT,'test rollback'); END");
        shop.db.commit();
        try{shop.request("checkout",u,order);throw new AssertionError("expected SQL failure");}
        catch(java.sql.SQLException e){verify(e.getMessage().contains("test rollback"),"forced database error");}
        shop.run("DROP TRIGGER fail_test");
        var restored=request("state",u);
        verify(restored.getAsJsonArray("cart").size()==3&&restored.getAsJsonArray("orders").size()==0,"transaction rollback");
        var result=shop.request("checkout",u,order);
        var key=str(result,"orderId");
        verify(first(result,"orders").get("total").getAsLong()==7730 && result.getAsJsonArray("cart").size()==1,"77.30 and partial checkout");
        verify(str(shop.request("checkout",u,order),"orderId").equals(key),"idempotent");
        denied("another user replay","checkout",other,order,"标识");
        var found=shop.request("checkout/status",u,lookup);
        verify(flag(found,"found")&&key.equals(str(found,"orderId")),"recover successful checkout");
        verify(!flag(shop.request("checkout/status",other,lookup),"found"),"private lookup");
        request("admin/product",a,"op","delete","id",id,"version",version(changed,id));
        verify(first(request("state",u),"orders").getAsJsonArray("items").size()==2,"snapshot");
        denied("cannot complete before shipping","admin/order",a,obj("id",key,"status","已完成"),"状态");
        request("admin/order",a,"id",key,"status","已发货","shipment",obj("company","物流","tracking","SW12345"));
        denied("stale cancel","admin/order",a,obj("id",key,"status","已取消","cancelReason","旧请求"),"状态");
        request("admin/order",a,"id",key,"status","已完成");
        verify(first(request("state",u),"orders").getAsJsonArray("history").size()==3,"history");
        request("admin/order",a,"id",str(first(d,"orders"),"id"),"status","已取消","cancelReason","测试");
        verify(str(first(request("state",other),"orders"),"cancelReason").equals("测试"),"cancel reason");
        request("admin/user",a,"id",uid,"enabled",false);
        denied("session revoked","state",u,obj(),"登录");
        denied("disabled account","login","",account,"停用");
        request("admin/user",a,"id",uid,"enabled",true);
        shop.db.close();shop=new Shop(file);
        var again=shop.request("login","",account);
        verify(again.getAsJsonArray("orders").size()==1 && str(first(again,"orders"),"status").equals("已完成"),"durable and scoped");
        verify(shop.one("PRAGMA foreign_key_check")==null,"foreign keys");
        String t=str(again,"token");
        var addr=request("address",t,"op","save","name","甲","phone","00080000000","address","一号楼","preferred",false);
        var home=first(addr,"addresses");
        verify(flag(home,"preferred"),"first address preferred");
        String hid=str(home,"id");
        var second=request("address",t,"op","save","name","乙","phone","00080000000","address","二号楼","preferred",true);
        String sid=str(first(second,"addresses"),"id");
        verify(!sid.equals(hid)&&!flag(second.getAsJsonArray("addresses").get(1).getAsJsonObject(),"preferred"),"one default");
        denied("address isolation","address",other,obj("op","delete","id",hid),"不存在");
        request("address",t,"op","save","id",hid,"name","甲","phone","00080000000","address","新地址","preferred",false);
        verify(str(first(request("address",t,"op","default","id",hid),"addresses"),"address").equals("新地址"),"edit and select");
        verify(flag(first(request("address",t,"op","delete","id",hid),"addresses"),"preferred"),"default fallback");
        var seller=shop.request("admin/login","",obj("username","seller_demo","password","seller2026"));
        String st=str(seller,"token"),shopId=str(seller.getAsJsonObject("admin"),"id");
        verify(seller.getAsJsonArray("orders").isEmpty()&&!seller.has("users")&&seller.getAsJsonArray("catalog").size()==3,"seller scoped");
        denied("seller cannot disable","admin/user",st,obj("id",uid,"enabled",false),"权限");
        denied("seller cannot delete","admin/user",st,obj("id",uid,"op","delete"),"权限");
        denied("seller cannot create sellers","admin/seller",st,obj(),"权限");
        denied("seller cannot edit other goods","admin/product",st,obj("id","p2","op","delete"),"无权");
        denied("seller cannot ship other orders","admin/order",st,obj("id",key,"status","已发货"),"无权");
        denied("cannot delete admin","admin/user",a,obj("id",str(admin.getAsJsonObject("admin"),"id"),"op","delete"),"不存在");
        request("admin/seller",a,"username","store_two","password","password2");
        var seller2=request("admin/login","","username","store_two","password","password2");
        String st2=str(seller2,"token");
        var goods=shop.request("admin/product",st2,product("商家新商品",1000));
        verify(str(first(goods,"catalog"),"sellerId").equals(str(seller2.getAsJsonObject("admin"),"id")),"new store ownership");
        request("cart",t,"op","all","checked",true);
        var bag=request("cart",t,"op","add","id","p1","quantity",1);
        var mixed=obj("items",bag.getAsJsonArray("cart"),"requestId","two-shops","name","Lin","phone","00080000000","address","测试地址");
        var split=shop.request("checkout",t,mixed);
        var batch=str(split,"orderId");
        verify(split.getAsJsonArray("orders").size()==3&&split.getAsJsonArray("cart").size()==0,"split by store");
        verify(shop.request("checkout",t,mixed).getAsJsonArray("orders").size()==3,"batch idempotent");
        var scoped=request("admin/state",st);
        var sub=first(scoped,"orders");
        verify(scoped.getAsJsonArray("orders").size()==1&&!sub.has("userId")&&sub.get("total").getAsInt()==29900,"scope and amount");
        verify(request("admin/state",st2).getAsJsonArray("orders").isEmpty(),"second seller isolated");
        var pixels=new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var jpeg=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(pixels,"jpeg",jpeg);
        String avatar="data:image/jpeg;base64,"+java.util.Base64.getEncoder().encodeToString(jpeg.toByteArray());
        String publicStore="拾物测试店";
        var edited=request("admin/profile",st,"id",str(seller2.getAsJsonObject("admin"),"id"),"nickname",publicStore,"avatar",avatar);
        var shopProfile=edited.getAsJsonObject("admin");
        verify(str(shopProfile,"nickname").equals(publicStore)&&str(shopProfile,"avatar").equals(avatar)&&
            str(shopProfile,"username").equals("seller_demo")&&str(shopProfile,"uid").equals(str(seller.getAsJsonObject("admin"),"uid"))&&
            str(request("admin/state",st2).getAsJsonObject("admin"),"nickname").equals("store_two"),"seller profile owns only its display fields");
        var buyerSnapshot=request("state",t);
        verify(str(buyerSnapshot.getAsJsonObject("storeAvatars"),shopId).equals(avatar)&&
            str(first(edited,"orders"),"store").equals(publicStore)&&
            edited.getAsJsonArray("catalog").asList().stream().allMatch(product->str(product.getAsJsonObject(),"store").equals(publicStore)),
            "shop profile reaches existing orders and catalog");
        request("admin/profile",st,"nickname",publicStore,"avatar","");
        verify(!request("state",t).getAsJsonObject("storeAvatars").has(shopId),"removed shop avatar falls back to default");
        String shipped=str(sub,"id");
        denied("cannot receive unshipped","receive",t,obj("id",shipped),"状态");
        request("admin/order",st,"id",shipped,"status","已发货","shipment",obj("company","物流","tracking","SW88888"));
        denied("cannot receive for another buyer","receive",other,obj("id",shipped),"状态");
        denied("cancel after shipment","cancel",t,obj("id",shipped),"状态");
        denied("cancel other buyer","cancel",other,obj("id",batch),"状态");
        var cancelled=request("cancel",t,"id",batch);
        verify(str(cancelled.getAsJsonArray("orders").get(1).getAsJsonObject(),"status").equals("已取消"),"cancel immediately");
        denied("cancel twice","cancel",t,obj("id",batch),"状态");
        denied("ship after cancellation","admin/order",a,obj("id",batch,"status","已发货","shipment",obj("company","物流","tracking","SW11111")),"状态");
        denied("seller cannot sign","admin/order",st,obj("id",shipped,"status","已完成"),"签收");
        request("receive",t,"id",shipped);
        denied("receive only once","receive",t,obj("id",shipped),"状态");
        var completed=first(request("admin/state",st),"orders");
        verify(str(completed,"status").equals("已完成")&&str(completed.getAsJsonArray("history").get(2).getAsJsonObject(),"actor").equals("买家签收"),"seller sees buyer receipt");
        messageReceipts(file,t,st,other,st2,a,shipped);
        request("admin/user",a,"id",shopId,"enabled",false);
        denied("seller revoked","admin/state",st,obj(),"登录");
        verify(request("state","").getAsJsonArray("catalog").size()==7,"disabled shop hidden");
        request("admin/user",a,"id",shopId,"op","delete");
        denied("seller deleted","admin/login","",obj("username","seller_demo","password","seller2026"),"密码");
        request("admin/user",a,"id",uid,"op","delete");
        denied("deleted buyer revoked","state",t,obj(),"登录");
        verify(shop.one("SELECT id FROM addresses WHERE userId=?",uid)==null&&shop.one("SELECT id FROM orders WHERE id=?",batch)!=null,"address purged order preserved");
        verify(shop.one("PRAGMA foreign_key_check")==null,"migration foreign keys");
        shop.db.close();
        Files.delete(file);
        System.out.println("PASSED "+passed);
    }

    static void messageReceipts(Path file,String buyer,String seller,String otherBuyer,String otherSeller,String admin,String orderId) throws Exception {
        request("claim",buyer,"orderId",orderId,"productId","p1","spec","","kind","退货","reason","质量问题");
        String claim=str(first(first(request("admin/state",seller),"orders"),"claims"),"id");
        request("message",buyer,"id",claim,"body","包装破损");
        var received=request("admin/state",seller);
        var sellerClaim=first(first(received,"orders"),"claims");
        long firstId=first(sellerClaim,"messages").get("id").getAsLong();
        verify(received.get("unreadMessages").getAsInt()==1&&sellerClaim.get("unreadMessages").getAsInt()==1,"seller unread badge");
        verify(request("admin/state",seller).get("unreadMessages").getAsInt()==1,"listing never marks messages read");
        var mark=obj("id",claim,"throughId",firstId);
        denied("other buyer cannot mark read","message/read",otherBuyer,mark,"无权");
        denied("other seller cannot mark read","admin/message/read",otherSeller,mark,"无权");
        denied("platform cannot mark seller messages read","admin/message/read",admin,mark,"无权");
        denied("sender cannot mark own message read","message/read",buyer,mark,"接收消息");
        request("message",buyer,"id",claim,"body","商品也有划痕");
        request("admin/message/read",seller,"id",claim,"throughId",firstId);
        String readAt=str(shop.one("SELECT readAt FROM messages WHERE id=?",firstId),"readAt");
        request("admin/message/read",seller,"id",claim,"throughId",firstId);
        verify(!readAt.isEmpty()&&readAt.equals(str(shop.one("SELECT readAt FROM messages WHERE id=?",firstId),"readAt"))&&
            request("admin/state",seller).get("unreadMessages").getAsInt()==1,"idempotent receipt preserves later unread");
        request("admin/message",seller,"id",claim,"body","已收到");
        request("admin/decision",seller,"id",claim,"stage","已拒绝","body","请补充图片");
        var buyerState=request("state",buyer);
        verify(buyerState.get("unreadMessages").getAsInt()==2,"buyer counts seller and system messages");
        verify(shop.one("SELECT COUNT(*) total FROM messages WHERE claimId=? AND actor='买家' AND readAt IS NOT NULL",claim).get("total").getAsInt()==1,
            "only the intended buyer message has a receipt");
        long through=shop.one("SELECT MAX(id) id FROM messages WHERE claimId=?",claim).get("id").getAsLong();
        request("message/read",buyer,"id",claim,"throughId",through);
        verify(request("state",buyer).get("unreadMessages").getAsInt()==0,"closed conversations can be read");

        shop.run("ALTER TABLE messages DROP COLUMN readAt");
        shop.run("PRAGMA user_version=3");
        shop.db.commit();
        shop.db.close();
        shop=new Shop(file);
        verify(shop.one("PRAGMA user_version").get("user_version").getAsInt()==4&&request("state",buyer).get("unreadMessages").getAsInt()==2&&
            shop.one("SELECT COUNT(*) total FROM messages WHERE claimId=?",claim).get("total").getAsInt()==4,"v3 migration preserves message history");
    }
}
