package cn.shiwu.mall;

import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.*;
import static cn.shiwu.mall.Api.*;

final class Catalog {
    static final String ALL="全部好物";
    static final String CACHE="publicCatalog."+BuildConfig.API;
    static final String[] PRICE_LABELS={"不限价格","低于 50 元","50 至不足 100 元","100 至不足 300 元","300 元及以上"};
    private static final long[] PRICE_LIMITS={0,5000,10000,30000,Long.MAX_VALUE};
    static final long NO_LIMIT=-1;

    record PriceRange(int preset,long min,long max){
        static final PriceRange ANY=new PriceRange(0,NO_LIMIT,NO_LIMIT);

        static long parseAmount(String input){
            String value=input.trim();
            if(value.isEmpty())return NO_LIMIT;
            if(!value.matches("(?:[0-9]{1,7}(?:\\.[0-9]{0,2})?|\\.[0-9]{1,2})"))
                throw new IllegalArgumentException("请输入有效金额，最多两位小数");
            return new java.math.BigDecimal(value).movePointRight(2).longValueExact();
        }

        boolean active(){return preset!=0||min!=NO_LIMIT||max!=NO_LIMIT;}

        boolean contains(long price){
            if(preset>0)return price>=PRICE_LIMITS[preset-1]&&price<PRICE_LIMITS[preset];
            return (min==NO_LIMIT||price>=min)&&(max==NO_LIMIT||price<=max);
        }

        String label(){
            if(preset>0)return PRICE_LABELS[preset];
            if(min==NO_LIMIT)return max==NO_LIMIT?PRICE_LABELS[0]:"≤ "+Ui.money(max);
            if(max==NO_LIMIT)return "≥ "+Ui.money(min);
            return Ui.money(min)+" – "+Ui.money(max);
        }
    }

    record Filters(String category,String store,PriceRange price){
        static final Filters NONE=new Filters(ALL,"",PriceRange.ANY);

        int count(){return (ALL.equals(category)?0:1)+(store.isEmpty()?0:1)+(price.active()?1:0);}
    }

    static List<String> categories(JSONObject state){
        List<String> categories=new ArrayList<>();
        categories.add(ALL);
        for(var item:list(state,"categories"))categories.add(item.optString("name"));
        return categories;
    }

    static String storeName(JSONObject product){return product.optString("store","拾物自营");}

    static String storeKey(JSONObject product){return product.optString("sellerId","self");}

    static Map<String,String> stores(JSONObject state){
        var shops=new LinkedHashMap<String,JSONObject>();
        for(var product:list(state,"catalog"))shops.putIfAbsent(storeKey(product),product);
        var counts=new HashMap<String,Integer>();
        for(var product:shops.values())counts.merge(storeName(product),1,Integer::sum);
        var options=new LinkedHashMap<String,String>();
        shops.forEach((key,product)->{
            String name=storeName(product);
            options.put(key,counts.get(name)==1?name:name+" · "+product.optString("storeUid","平台"));
        });
        return options;
    }

    static String restoreStore(Map<String,String> stores,String saved){
        if(stores.containsKey(saved))return saved;
        for(var entry:stores.entrySet())if(entry.getValue().equals(saved))return entry.getKey();
        return "";
    }

    static List<JSONObject> filter(JSONObject state,Filters chosen,String query,int sort){
        String keyword=query.trim().toLowerCase(Locale.ROOT);
        List<JSONObject> result=list(state,"catalog");
        result.removeIf(p->(!ALL.equals(chosen.category())&&!chosen.category().equals(p.optString("category")))
                ||(!chosen.store().isEmpty()&&!chosen.store().equals(storeKey(p)))
                ||!chosen.price().contains(p.optLong("price"))
                ||!(p.optString("name")+" "+p.optString("subtitle")+" "+p.optString("category")+" "+storeName(p)+" "+p.optString("material"))
                  .toLowerCase(Locale.ROOT).contains(keyword));
        if(sort==3)Collections.reverse(result);
        Comparator<JSONObject> byPrice=Comparator.comparingLong(p->p.optLong("price"));
        if(sort==1||sort==2)result.sort(sort==1?byPrice:byPrice.reversed());
        return result;
    }

    // Cache only the public projection. The cart, tokens and recipient never enter this record.
    static void remember(SharedPreferences prefs, JSONObject data){
        if(!data.has("catalog"))return;
        String snapshot=obj("categories",data.optJSONArray("categories"),"catalog",data.optJSONArray("catalog")).toString();
        if(snapshot.length()>2_000_000){prefs.edit().remove(CACHE).apply();return;}
        if(!snapshot.equals(prefs.getString(CACHE,null)))prefs.edit().putString(CACHE,snapshot).apply();
    }
    static JSONObject cached(SharedPreferences prefs){
        JSONObject stored=parse(prefs.getString(CACHE,"{}"));
        return stored.has("catalog")?stored:null;
    }
}
