package cn.shiwu.mall;

import android.os.*;
import android.view.*;
import android.widget.*;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.time.*;
import java.time.format.DateTimeFormatter;
import static cn.shiwu.mall.Api.*;

public class MainActivity extends ShoppingUi {
    final Handler handler=new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    boolean busy, checking;
    android.app.AlertDialog accessDialog;
    boolean readPending;
    String lastReadReceipt="";
    int generation;
    String query="",orderFilter="全部";
    EditText searchField;
    int sort,heroIndex;
    Catalog.Filters catalogFilters=Catalog.Filters.NONE;
    static final String[] SORTS={"默认排序","价格从低到高","价格从高到低","最新发布"};
    static final String[] ORDER_STATES={"全部","已提交","已发货","已完成","已取消"};
    static final String RETURNS="退/换货";
    final Runnable sync=new Runnable(){
        public void run(){
            if(!busy && !checking && state!=null && !inForm())poll();
            handler.postDelayed(this,8000);
        }
    };
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        prefs=getSharedPreferences("shiwu",MODE_PRIVATE);
        if(saved!=null){
            claimId=saved.getString("claim","");chatOrderId=saved.getString("chatOrder","");serviceItem=parse(saved.getString("line","{}"));
            inboxQuery=saved.getString("inboxQuery","");inboxY=saved.getInt("inboxY");
            var price=new Catalog.PriceRange(saved.getInt("range"),
                saved.getLong("minPrice",Catalog.NO_LIMIT),saved.getLong("maxPrice",Catalog.NO_LIMIT));
            catalogFilters=new Catalog.Filters(saved.getString("cat",Catalog.ALL),saved.getString("store",""),price);
            picking=saved.getBoolean("picking");addressId=saved.getString("editing","");selectedId=saved.getString("selected","");
            heroIndex=saved.getInt("heroIndex");
            pendingDeferred=saved.getBoolean("pendingDeferred");
            query=saved.getString("query","");sort=saved.getInt("sort");
            orderFilter=saved.getString("filter","全部");account=saved.getString("account","");
            homeY=saved.getInt("homeY");ordersY=saved.getInt("ordersY");
            page=saved.getString("page");target=saved.getString("target");origin=saved.getString("origin");
            if("售后记录".equals(page))page="消息";
            if("售后沟通".equals(page)&&chatOrderId.isEmpty())chatOrderId=saved.getString("oid","");
            pid=saved.getString("pid");oid=saved.getString("oid");quantity=saved.getInt("qty");
        }
        if(page.equals("商城") && (state=Catalog.cached(prefs))!=null){
            offline=true;
            render(false);
            progress.setVisibility(View.GONE);
            poll();
        }else refresh();
    }
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);
        b.putString("claim",claimId);b.putString("chatOrder",chatOrderId);b.putString("line",serviceItem.toString());
        b.putString("inboxQuery",inboxQuery);
        b.putInt("inboxY",page.equals("消息")&&scroll!=null?scroll.getScrollY():inboxY);
        b.putInt("range",catalogFilters.price().preset());b.putString("store",catalogFilters.store());
        b.putLong("minPrice",catalogFilters.price().min());b.putLong("maxPrice",catalogFilters.price().max());
        b.putInt("heroIndex",heroIndex);
        b.putBoolean("picking",picking);b.putString("editing",addressId);b.putString("selected",selectedId);
        b.putBoolean("pendingDeferred",pendingDeferred);
        b.putString("query",searchField==null?query:searchField.getText().toString());b.putInt("sort",sort);
        b.putString("filter",orderFilter);b.putString("account",account);
        b.putInt("homeY",page.equals("商城")&&scroll!=null?scroll.getScrollY():homeY);
        b.putInt("ordersY",page.equals("订单")&&scroll!=null?scroll.getScrollY():ordersY);
        b.putString("page",page);b.putString("target",target);b.putString("origin",origin);
        b.putString("pid",pid);b.putString("oid",oid);b.putInt("qty",quantity);b.putString("cat",catalogFilters.category());
    }
    @Override protected void onResume(){super.onResume();if(map!=null)map.resumeMap();handler.postDelayed(sync,8000);}
    @Override protected void onPause(){stopFix();if(map!=null)map.pauseMap();handler.removeCallbacks(sync);super.onPause();}
    @Override protected void onDestroy(){stopFix();io.shutdown();super.onDestroy();}
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused&&state!=null&&log!=null&&page.equals("售后沟通")&&!busy)refreshChat();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){return busy||super.dispatchTouchEvent(e);}
    void call(String path,JSONObject request,Consumer<JSONObject> done){
        if(busy)return;
        generation++;busy=true;progress.setVisibility(View.VISIBLE);
        String token=prefs.getString("token","");
        io.execute(()->{
            try{
                JSONObject response=send(path,token,request);
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    busy=false;progress.setVisibility(View.GONE);
                    done.accept(response);
                });
            }catch(Exception ex){
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    busy=false;progress.setVisibility(View.GONE);
                    if(ex instanceof AccessRequired){requestAccess();return;}
                    if(ex instanceof SecurityException){
                        if(sheet!=null)sheet.dismiss();
                        prefs.edit().remove("token").apply();
                        inboxQuery="";inboxY=0;
                        state=null;root.removeAllViews();page="商城";toast(ex.getMessage());refresh();return;
                    }
                    boolean rejected=ex instanceof IllegalArgumentException;
                    String msg=rejected?ex.getMessage():"连接失败，请检查拾物服务后重试";
                    if(rejected && path.equals("checkout")){prefs.edit().remove(key("pending")).apply();
                        if(root.findViewWithTag("retry")!=null){toast(msg);go("购物车");refresh();return;}
                    }
                    if(state==null && (state=Catalog.cached(prefs))!=null){
                        page="商城";offline=true;render(false);
                    } else if(state==null){
                        root.removeAllViews();content(false,pad);
                        empty(msg,"重新读取",()->refresh());
                    } else if(feedback!=null){

                        feedback.setText(msg);
                        if(path.equals("checkout")&&!rejected)showPending();
                    } else {toast(msg);if(rejected)refresh();}
                });
            }
        });
    }

    private void requestAccess(){
        if(accessDialog!=null && accessDialog.isShowing())return;
        var code=new EditText(this);
        code.setSingleLine(true);
        code.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        code.setHint("真机测试访问码");
        var form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24),dp(8),dp(24),0);
        form.addView(code);
        accessDialog=new android.app.AlertDialog.Builder(this).setTitle("拾物商城访问验证")
            .setView(form).setNegativeButton("稍后",(dialog,which)->{
                if(state==null){root.removeAllViews();content(false,pad);empty("需要访问验证","输入访问码",this::requestAccess);}
            }).setPositiveButton("验证",null).setCancelable(false).create();
        accessDialog.show();
        var verify=accessDialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
        verify.setOnClickListener(v->{
            String value=code.getText().toString().strip();
            if(value.isEmpty()){code.setError("请输入访问码");return;}
            verify.setEnabled(false);
            io.execute(()->{
                String error=null;
                try{send("access","",obj("code",value));}
                catch(IllegalArgumentException ex){error=ex.getMessage();}
                catch(Exception ex){error="连接失败，请稍后重试";}
                String message=error;
                runOnUiThread(()->{
                    if(isDestroyed()||!accessDialog.isShowing())return;
                    verify.setEnabled(true);
                    if(message!=null){code.setError(message);return;}
                    accessDialog.dismiss();
                    refresh();
                });
            });
        });
    }
    boolean inForm(){return sheet!=null || (searchField!=null && searchField.hasFocus()) || Arrays.asList("登录","注册","确认","个人资料","地址簿","申请售后").contains(page);}

    @Override void markRead(String conversationId,long throughId){
        if(throughId<=0||readPending||!hasWindowFocus()||!page.equals("售后沟通"))return;
        String token=prefs.getString("token","");
        if(token.isEmpty())return;
        String receipt=token+"/"+conversationId+"/"+throughId;
        if(receipt.equals(lastReadReceipt))return;
        readPending=true;
        io.execute(()->{
            boolean saved=false;
            try{saved=send("message/read",token,obj("id",conversationId,"throughId",throughId)).optBoolean("ok");}
            catch(Exception ignored){/* Retry on the next foreground refresh. */}
            boolean acknowledged=saved;
            runOnUiThread(()->{
                readPending=false;
                if(!acknowledged||isDestroyed()||!token.equals(prefs.getString("token","")))return;
                lastReadReceipt=receipt;
                if(!busy&&!checking&&hasWindowFocus()&&!inForm())poll();
            });
        });
    }

    // A background read must never lock touch input or replace an in-progress mutation.
    void poll(){
        final int started=generation;
        String token=prefs.getString("token","");
        checking=true;
        io.execute(()->{
            try{
                JSONObject next=send("state",token,obj());
                runOnUiThread(()->{
                    if(isDestroyed()||started!=generation||busy||inForm())return;
                    if(page.equals("售后沟通")){state=next;refreshChat();return;}
                    if(offline||!next.toString().equals(state.toString())){
                        offline=false;state=next;Catalog.remember(prefs,next);
                        if(!pendingDeferred && hasPending())showPending();
                        else render(true);
                    }
                });
            }catch(SecurityException | AccessRequired expired){
                runOnUiThread(()->{if(!isDestroyed() && started==generation && !busy)refresh();});
            }catch(Exception ignored){
                runOnUiThread(()->{
                    if(!isDestroyed()&&started==generation&&!offline&&!inForm()&&
                        (page.equals("商城")||page.equals("详情"))){offline=true;render(true);}
                });
            }finally{runOnUiThread(()->checking=false);}
        });
    }
    void refresh(){
        call("state",obj(),next->{

            state=next;offline=false;Catalog.remember(prefs,next);
            if(user()==null && Arrays.asList("确认","购物车","订单","订单详情","成功","地址簿","个人资料","申请售后","售后沟通","消息").contains(page))page="商城";
            if(!pendingDeferred && hasPending()){
                showPending();return;
            }
            render(false);
        });
    }
    JSONObject user(){return state.optJSONObject("user");}
    boolean hasPending(){return user()!=null && prefs.contains(key("pending"));}
    String key(String field){return user().optString("id")+"."+field;}
    List<JSONObject> data(String key){return list(state,key);}
    JSONObject find(String key,String id){
        for(JSONObject item:data(key))if(item.optString("id").equals(id))return item;
        return null;
    }
    void go(String next){
        if(offline&&!next.equals("商城")&&!next.equals("详情")){
            toast("当前为离线浏览，请重新连接后再操作");return;
        }
        if(page.equals("订单"))ordersY=scroll.getScrollY();
        if(page.equals("消息")&&scroll!=null)inboxY=scroll.getScrollY();
        if(next.equals("订单")&&!page.equals("订单详情")){orderFilter="全部";ordersY=0;}
        if(page.equals("商城") && scroll!=null)homeY=scroll.getScrollY();
        if(next.equals("商城") && !page.equals("详情"))homeY=0;
        if(user()==null && Arrays.asList("购物车","消息","订单","确认","地址簿").contains(next)){
            target=next;origin=page;next="登录";
        }
        page=next;render(false);
    }
    void back(){
        if(busy)return;
        switch(page){
            case "商城" -> {if(!query.isEmpty()||sort!=0||catalogFilters.count()>0)resetCatalog();else finish();}
            case "确认" -> {
                pendingDeferred=hasPending();
                go("购物车");refresh();
            }
            case "客服" -> go("我的");
            case "地址簿" -> go(picking?"确认":"我的");
            case "账号设置" -> go("我的");
            case "个人资料" -> go("我的");
            case "申请售后" -> go("订单详情");
            case "售后沟通" -> go("消息");
            case "消息" -> {if(!inboxQuery.isEmpty())filterInbox("");else go("商城");}
            case "注册" -> go("登录");
            case "登录" -> go(origin);
            case "订单" -> go("我的");
            case "订单详情" -> go("订单");
            default -> go("商城");
        }
    }
    @Override public void onBackPressed(){back();}
    void render(boolean retain){
        int y=retain && scroll!=null?scroll.getScrollY():switch(page){
            case "商城" -> homeY;
            case "订单" -> ordersY;
            case "消息" -> inboxY;
            default -> 0;
        };
        hideKeyboard();root.removeAllViews();feedback=null;searchField=null;
        if(offline){
            var banner=add(root,inset(round(row(),0xfffff4dd,0),pad,0));
            flex(banner,text("离线浏览 · 价格以联网后为准",12,0xff835a15,false));
            add(banner,link("重新连接",this::refresh),74,44,0);
        }
        switch(page){
            case "商城" -> home();
            case "地址簿" -> addresses();
            case "个人资料" -> editProfile();
            case "账号设置" -> accountSettings();
            case "申请售后" -> applyForm();
            case "售后沟通" -> chatPage();
            case "消息" -> {messagePage();nav();}
            case "客服" -> support();
            case "详情" -> detail();
            case "登录","注册" -> auth();
            case "购物车" -> cart();
            case "确认" -> checkout();
            case "成功" -> success();
            case "我的" -> profile();
            case "订单" -> orders();
            case "订单详情" -> order();
        }
        if(page.equals("售后沟通"))return;
        var current=scroll;current.post(()->current.scrollTo(0,y));
    }
    int cartCount(){int n=0;for(var p:data("cart"))n+=p.optInt("quantity");return n;}
    View bag(){
        FrameLayout wrap=new FrameLayout(this);
        wrap.addView(icon("购物车",INK));
        if(cartCount()>0){
            var t=round(center(text(""+cartCount(),10,WHITE,true)),BLUE,12);
            wrap.addView(t,new FrameLayout.LayoutParams(dp(19),dp(18),Gravity.TOP|Gravity.END));
        }
        return tap(wrap,()->go("购物车"));
    }
    void bar(String label,boolean showBag){
        var l=add(root,inset(row(),12,5));
        add(l,tap(icon("返回",INK),this::back),44,44,0);
        flex(l,center(title(label)));
        add(l,showBag?bag():new View(this),44,44,0);
    }
    void nav(){
        line(root);var r=add(root,inset(row(),10,6));
        for(String name:Arrays.asList("商城","购物车","消息","我的")){
            boolean active=page.equals(name);
            int color=active?BLUE:MUTED;
            var t=flex(r,tap(inset(col(),0,2),()->go(name)));
            t.setSelected(active);t.setGravity(Gravity.CENTER_HORIZONTAL);
            var navIcon=round(icon(name,color),active?TINT:WHITE,18);
            int unread=name.equals("消息")?state.optInt("unreadMessages"):0;
            if(unread>0){
                var stack=add(t,new FrameLayout(this),60,32,0);
                stack.addView(navIcon,new FrameLayout.LayoutParams(FULL,FULL));
                var count=unreadBadge(unread);
                count.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                stack.addView(count,new FrameLayout.LayoutParams(AUTO,dp(19),Gravity.TOP|Gravity.END));
                t.setContentDescription("消息，"+unread+" 条未读");
            }else add(t,navIcon,60,32,0);
            gap(t,3);add(t,center(text(name+(name.equals("购物车")&&cartCount()>0?" "+cartCount():""),12,color,active)));
        }
    }
    void empty(String msg,String action,Runnable next){
        gap(body,42);var box=card(body);box.setGravity(Gravity.CENTER_HORIZONTAL);
        add(box,round(icon(page.equals("商城")?"搜索":page.equals("购物车")?"购物车":"订单",BLUE),TINT,16),54,54,0);
        gap(box,16);add(box,center(title(msg)));gap(box,20);add(box,button(action,true,next));
    }
    void resetCatalog(){
        query="";sort=0;catalogFilters=Catalog.Filters.NONE;homeY=0;render(false);
    }
    void applySearch(){
        query=searchField.getText().toString().trim();homeY=0;render(false);
    }
    void searchBar(){
        var field=add(body,panel(row()));
        add(field,tap(icon("搜索",MUTED),this::applySearch),42,46,0);
        searchField=flex(field,new EditText(this));
        searchField.setSingleLine();searchField.setBackground(null);searchField.setTextColor(INK);
        searchField.setTextSize(14);searchField.setHint("搜索商品名称、分类或简述");searchField.setHintTextColor(MUTED);
        searchField.setText(query);searchField.setSelection(query.length());
        searchField.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        searchField.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchField.setOnEditorActionListener((v,id,event)->{applySearch();return true;});
        if(!query.isEmpty())add(field,link("清空",()->{query="";homeY=0;render(false);}),46,46,0);
        add(field,round(link("搜索",this::applySearch),TINT,12),56,44,0);gap(field,3);
    }
    void home(){
        content(true,pad);
        var categories=Catalog.categories(state);
        var stores=Catalog.stores(state);
        catalogFilters=new Catalog.Filters(
            categories.contains(catalogFilters.category())?catalogFilters.category():Catalog.ALL,
            Catalog.restoreStore(stores,catalogFilters.store()),
            catalogFilters.price());
        var top=add(body,row());
        var mark=add(top,center(text("拾",22,WHITE,true)),40,42,0);
        mark.setBackground(accent(12));gap(top,10);
        var logo=flex(top,col());
        add(logo,text("拾物",21,INK,true));gap(logo,2);add(logo,hint("日常好物集合"));
        add(top,panel(bag()),46,46,0);gap(body,14);
        searchBar();gap(body,14);
        if(query.isEmpty()&&sort==0&&catalogFilters.count()==0)hero();
        catalogResults(categories,stores);nav();
    }
    void hero(){
        var goods=data("catalog");
        if(goods.isEmpty())return;
        var picks=new ArrayList<JSONObject>();
        var cats=new HashSet<String>();
        for(var item:goods)if(cats.add(item.optString("category")))picks.add(item);
        for(var item:goods)if(picks.size()<4&&!picks.contains(item))picks.add(item);
        heroIndex%=picks.size();
        var p=picks.get(heroIndex);
        var banner=add(body,round(new FrameLayout(this),SOFT,20),FULL,188,0);
        banner.addView(round(picture(p.optString("image")),SOFT,0),new FrameLayout.LayoutParams(dp(208),-1,Gravity.END));
        var intro=inset(col(),18,14);
        intro.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff101d3b,0xe9223c72,0x00223c72}));
        banner.addView(intro);
        add(intro,badge("本期精选  ·  "+p.optString("category"),WHITE,0x30ffffff),AUTO,AUTO,0).setSingleLine();
        gap(intro,4);
        var name=add(intro,text(p.optString("name"),19,WHITE,true),175,50,0);
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(intro,text(money(p.optLong("price")),19,WHITE,true));gap(intro,8);
        add(intro,badge("查看商品   →",INK,WHITE),AUTO,AUTO,0);
        tap(banner,()->{pid=p.optString("id");quantity=1;go("详情");});
        var pager=add(body,row());
        flex(pager,hint(p.optString("subtitle"))).setSingleLine();
        if(picks.size()>1)add(pager,link((heroIndex+1)+" / "+picks.size()+"    换一个",()->{heroIndex++;render(false);}),108,44,0);
    }
    void selectSort(){
        new android.app.AlertDialog.Builder(this).setTitle("排序方式").setSingleChoiceItems(SORTS,sort,(d,i)->{
            d.dismiss();sort=i;homeY=0;render(false);
        }).setNegativeButton("取消",null).show();
    }
    void openCatalogFilters(List<String> categories,Map<String,String> stores){
        if(sheet!=null)return;
        hideKeyboard();
        new CatalogFilterSheet(this,catalogFilters,categories,stores).show(filters->{
            catalogFilters=filters;
            query=searchField.getText().toString().trim();
            homeY=0;
            render(false);
        });
    }
    void catalogResults(List<String> categories,Map<String,String> stores){
        var strip=add(body,new HorizontalScrollView(this));strip.setHorizontalScrollBarEnabled(false);
        var chips=inset(round(row(),WHITE,24),4,4);strip.addView(chips);
        for(String name:categories){
            boolean chosen=catalogFilters.category().equals(name);
            var chip=pill(name,chosen,()->{
                catalogFilters=new Catalog.Filters(name,catalogFilters.store(),catalogFilters.price());
                homeY=0;render(false);
            });
            add(chips,chip,AUTO,44,0);
            if(chosen)strip.post(()->strip.scrollTo(Math.max(0,chip.getRight()-strip.getWidth()),0));
        }
        gap(body,7);
        var controls=add(body,inset(round(row(),WHITE,14),10,3));
        add(controls,link(sort==0?"排序 ⌄":sort==1?"价格 ↑":sort==2?"价格 ↓":"最新发布",this::selectSort),80,48,0);
        var active=new ArrayList<String>();
        if(!catalogFilters.store().isEmpty())active.add(stores.get(catalogFilters.store()));
        if(catalogFilters.price().active())active.add(catalogFilters.price().label());
        var summary=flex(controls,hint(String.join(" · ",active)));
        summary.setSingleLine();summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        int count=catalogFilters.count();
        var filter=add(controls,button(count==0?"全部筛选":"全部筛选 ("+count+")",false,
            ()->openCatalogFilters(categories,stores)),AUTO,48,0);
        if(count>0)filter.setBackground(shape(TINT,10,LINE));
        var products=Catalog.filter(state,catalogFilters,query,sort);
        gap(body,6);var heading=add(body,row());
        add(heading,title((query.isEmpty()?"精选好物":"搜索结果")+"  "+products.size()),0,44,1);
        if(sort!=0||count>0||!query.isEmpty())
            add(heading,link("重置筛选",this::resetCatalog),76,44,0);
        if(products.isEmpty())empty("没有匹配的商品","清除筛选，查看全部",this::resetCatalog);
        int side=(getResources().getConfiguration().screenWidthDp-2*pad-16)/2;
        for(int i=0;i<products.size();i+=2){
            gap(body,10);var pair=add(body,row());pair.setGravity(Gravity.TOP);
            for(int j=i;j<i+2;j++){
                if(j>i)gap(pair,16);
                var tile=flex(pair,col());
                if(j>=products.size())continue;
                var p=products.get(j);
                panel(tile);add(tile,round(picture(p.optString("image")),SOFT,0),FULL,side,0);
                var copy=add(tile,inset(col(),10,12));
                var name=add(copy,text(p.optString("name"),14,INK,true));name.setMaxLines(2);
                gap(copy,4);add(copy,hint(p.optString("subtitle"))).setSingleLine();
                gap(copy,8);var price=add(copy,row());flex(price,text(money(p.optLong("price")),16,BLUE,true));
                add(price,round(icon("前往",BLUE),TINT,14),26,26,0);
                tap(tile,()->{pid=p.optString("id");quantity=1;go("详情");});
            }
        }
    }
    void detail(){
        bar("商品详情",true);content(true,14);
        var p=find("catalog",pid);
        if(p==null){empty("商品已下架","返回商城",()->go("商城"));return;}
        add(body,round(picture(p.optString("image")),SOFT,18),FULL,288,0);gap(body,12);
        var copy=card(body);
        var meta=add(copy,row());add(meta,badge(p.optString("category"),BLUE,TINT),AUTO,AUTO,0);gap(meta,10);
        flex(meta,hint(p.optString("store","拾物自营")));gap(copy,10);
        add(copy,text(p.optString("name"),22,INK,true));gap(copy,7);add(copy,hint(p.optString("subtitle")));gap(copy,16);
        add(copy,text(money(p.optLong("price"))+(list(p,"specs").isEmpty()?"":" 起"),28,BLUE,true));gap(copy,18);
        if(!list(p,"specs").isEmpty()){
            add(copy,button("选择规格  ·  共 "+list(p,"specs").size()+" 种    〉",false,()->{
                if(offline){toast("请先联网");return;}
                chooseSpec(p);
            }));
        }else{
            var q=add(copy,row());flex(q,hint("购买数量"));add(q,stepper(quantity,n->{quantity=n;render(true);}),AUTO,AUTO,0);
        }
        gap(body,12);var details=card(body);sectionTitle(details,"包裹","商品介绍");gap(details,10);
        add(details,text(p.optString("description"),14,MUTED,false)).setLineSpacing(dp(6),1);
        gap(details,16);add(details,hint(p.optString("material")));
        var foot=footer();add(foot,bag(),48,48,0);gap(foot,14);
        flex(foot,button("＋  加入购物车",true,()->{
            if(offline){toast("请联网后再加入购物车");return;}
            if(!list(p,"specs").isEmpty()){chooseSpec(p);return;}
            if(user()==null){target="详情";origin="详情";go("登录");return;}
            changeCart(obj("op","add","id",pid,"quantity",quantity));
        }));
    }
    void auth(){
        boolean reg=page.equals("注册");
        content(false,0);body.setPadding(0,0,0,0);
        var screen=getResources().getConfiguration();
        int height=Math.max(122,Math.min(reg?178:230,screen.screenHeightDp*(reg?21:27)/100));
        var hero=add(body,new FrameLayout(this),FULL,height,0);
        var art=new LoginArt(this);
        art.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffeff6ff,0xffd5e3ff,0xffdcdcff}));
        hero.addView(art);
        var top=inset(row(),8,4);
        hero.addView(top,new FrameLayout.LayoutParams(FULL,AUTO));
        add(top,tap(icon("返回",INK),this::back),48,48,0);
        add(top,new View(this),0,1,1);
        add(top,round(center(text("拾",17,WHITE,true)),BLUE,8),30,30,0);
        gap(top,7);add(top,title("拾物"),AUTO,AUTO,0);gap(top,12);
        var form=add(body,inset(col(),Math.max(pad,(screen.screenWidthDp-420)/2),20));
        add(form,center(text(reg?"创建拾物账号":"欢迎回来",27,INK,true)));gap(form,8);
        add(form,center(hint(reg?"注册后就能把喜欢的好物加入购物车":"登录拾物，继续选购你的日常好物")));
        gap(form,6);
        feedback=text("",13,RED,false);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var fields=new ArrayList<EditText>();
        Runnable pose=()->art.respond(fields.stream().anyMatch(View::hasFocus),
            fields.stream().skip(1).anyMatch(e->e.getTransformationMethod()==null));
        var name=field(form,"用户名",reg?"4–20 位字母、数字或下划线":"请输入用户名",account,1,20,v->{account=v;feedback.setText("");},pose);
        var pass=field(form,"密码",reg?"请输入 8–64 位密码":"请输入密码","",129,64,v->feedback.setText(""),pose);
        var again=reg?field(form,"确认密码","请再次输入密码","",129,64,v->feedback.setText(""),pose):null;
        fields.add(name);fields.add(pass);if(reg)fields.add(again);
        name.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        pass.setAutofillHints(reg?"newPassword":View.AUTOFILL_HINT_PASSWORD);
        if(reg)again.setAutofillHints("newPassword");
        add(form,feedback);gap(form,8);
        var submit=add(form,button(reg?"创建账号  →":"登录  →",true,()->{
            var username=name.getText().toString().trim();
            var password=pass.getText().toString();
            if(invalid(name,!username.matches("[A-Za-z0-9_]{4,20}"),"请输入 4–20 位字母、数字或下划线")
                || invalid(pass,password.length()<8,"密码为 8–64 位")
                || (reg && invalid(again,!password.equals(again.getText().toString()),"两次密码不一致")))return;
            hideKeyboard();
            call(reg?"register":"login",obj("username",username,"password",password),result->{
                if(reg){toast("注册成功，请登录");go("登录");return;}
                prefs.edit().putString("token",result.optString("token")).apply();result.remove("token");
                state=result;Catalog.remember(prefs,result);
                if(prefs.contains(key("pending")))showPending();
                else {
                    if(target.equals("订单"))openOrders(orderFilter);else go(target);
                    if(page.equals("详情")&&pid.equals(specProductId)){
                        var product=find("catalog",pid);
                        if(product!=null&&!list(product,"specs").isEmpty())chooseSpec(product);
                    }
                }
            });
        }));
        submit.setMinHeight(dp(52));submit.setTextSize(16);
        for(int i=0;i<fields.size();i++){
            EditText next=i+1<fields.size()?fields.get(i+1):null;
            int actionId=next==null?android.view.inputmethod.EditorInfo.IME_ACTION_DONE:android.view.inputmethod.EditorInfo.IME_ACTION_NEXT;
            fields.get(i).setImeOptions(actionId);
            fields.get(i).setOnEditorActionListener((v,action,event)->{
                if(action!=actionId)return false;
                if(next!=null)next.requestFocus();else submit.performClick();
                return true;
            });
        }
        gap(form,10);add(form,link(reg?"已有账号？  去登录":"第一次来拾物？  创建账号",()->go(reg?"登录":"注册")));
        if(!reg){
            gap(form,14);var demo=add(form,inset(round(row(),SOFT,12),12,4));
            if(!BuildConfig.PUBLIC_ACCESS)flex(demo,hint("演示账号  lin_demo / demo2026"));
            if(!BuildConfig.PUBLIC_ACCESS)add(demo,link("填入",()->{name.setText("lin_demo");pass.setText("demo2026");}),48,44,0);
        }
    }
    void changeCart(JSONObject b){
        call("cart",b,result->{state=result;render(true);if("add".equals(b.optString("op")))toast("已加入购物车");});
    }
    List<JSONObject> chosen(){
        var result=data("cart");result.removeIf(i->!i.optBoolean("active")||!i.optBoolean("checked"));return result;
    }
    int count(List<JSONObject> items){int n=0;for(var p:items)n+=p.optInt("quantity");return n;}
    long sum(List<JSONObject> items){long n=0;for(var p:items)n+=p.optLong("subtotal");return n;}
    FrameLayout checkmark(boolean on,Runnable act){
        var t=new FrameLayout(this);
        var mark=center(text(on?"✓":"",14,WHITE,true));
        mark.setBackground(shape(on?BLUE:WHITE,12,on?BLUE:0xffbac8dc));
        t.addView(mark,new FrameLayout.LayoutParams(dp(21),dp(21),Gravity.CENTER));
        t.setContentDescription(on?"已选中":"未选中");return tap(t,act);
    }
    void cart(){
        bar("购物车",false);content(true,14);
        if(hasPending()){
            var banner=add(body,inset(round(row(),0xfffff4dd,12),12,6));
            flex(banner,text("上次提交的结果待确认",13,0xff835a15,true));
            add(banner,link("去核对  〉",this::showPending),82,44,0);
            gap(body,16);
        }
        if(data("cart").isEmpty()){empty("购物车还是空的","去逛商城",()->go("商城"));nav();return;}
        var heading=add(body,row());flex(heading,title("购物清单"));
        add(heading,badge("共 "+cartCount()+" 件",BLUE,TINT),AUTO,AUTO,0);gap(body,12);int valid=0;
        for(var p:data("cart")){
            String key=p.optString("id"),spec=p.optString("spec");boolean active=p.optBoolean("active"),on=p.optBoolean("checked");
            if(active)valid++;
            var r=add(body,inset(panel(row()),0,12));
            if(active)add(r,checkmark(on,()->changeCart(obj("op","check","id",key,"spec",spec,"checked",!on))),44,48,0);
            else gap(r,44);
            add(r,picture(p.optString("image")),76,96,0);gap(r,12);
            var info=flex(r,col());var head=add(info,row());flex(head,text(p.optString("name"),15,INK,true));
            var remove=add(head,link("移除",()->confirm("从购物车移除这件商品？",()->changeCart(obj("op","remove","id",key,"spec",spec)))),48,44,0);
            remove.setTextColor(RED);
            if(!spec.isEmpty())add(info,text(spec,13,INK,true));
            if(active){
                add(info,hint(p.optString("store","拾物自营"))).setSingleLine();gap(info,7);
                add(info,text(money(p.optLong("price")),16,BLUE,true));gap(info,8);
                add(info,stepper(p.optInt("quantity"),n->changeCart(obj("op","set","id",key,"spec",spec,"quantity",n))),AUTO,44,0);
            }else add(info,text("商品或规格已失效，请移除后重选",13,RED,false));
            gap(body,12);
        }
        var items=chosen();boolean all=valid>0&&items.size()==valid;
        var foot=footer();Runnable toggle=()->changeCart(obj("op","all","checked",!all));
        add(foot,checkmark(all,toggle),40,44,0);add(foot,tap(hint("全选"),toggle),40,44,0);
        var info=flex(foot,col());add(info,hint("合计"));add(info,text(money(sum(items)),16,BLUE,true));
        add(foot,button("去结算 ("+count(items)+")",true,()->{
            if(hasPending()){showPending();return;}
            if(items.isEmpty()){toast("请选择在售商品");return;}
            selectedId="";go("确认");
        }),AUTO,48,0);nav();
    }
    EditText recipient(LinearLayout box,String k,String label,String prompt,int type,int limit){
        var storage=key(k);
        return field(box,label,prompt,prefs.getString(storage,""),type,limit,v->prefs.edit().putString(storage,v).apply());
    }
    void checkout(){
        bar("确认订单",false);content(true,16);
        if(prefs.contains(key("pending"))){showPending();return;}
        var items=chosen();
        if(items.isEmpty()){empty("请重新核对购物车","返回购物车",this::back);return;}
        var address=card(body);var header=add(address,row());add(header,icon("地址",BLUE),24,28,0);gap(header,8);flex(header,title("收货信息"));
        add(header,link("地址簿  〉",()->{picking=true;go("地址簿");}),86,44,0);
        var chosenAddress=find("addresses",selectedId);
        if(chosenAddress==null&&!data("addresses").isEmpty())chosenAddress=data("addresses").get(0);
        if(chosenAddress!=null){
            selectedId=chosenAddress.optString("id");
            add(address,badge(chosenAddress.optBoolean("preferred")?"已使用默认地址":"本次收货地址",BLUE,TINT),AUTO,AUTO,0);gap(address,10);
            add(address,title(chosenAddress.optString("name")+"    "+chosenAddress.optString("phone")));gap(address,10);
            add(address,hint(chosenAddress.optString("address")));
        }else add(address,hint("可直接填写，或进入地址簿保存常用地址。"));
        var manual=add(address,col());
        if(chosenAddress!=null)manual.setVisibility(View.GONE);
        var name=recipient(manual,"name","收货人","请输入姓名",1,30);
        var phone=recipient(manual,"phone","联系电话","至少 6 位数字",3,20);
        var place=recipient(manual,"address","收货地址","请填写详细地址",131073,200);
        place.setMinLines(2);
        final JSONObject shipTo=chosenAddress;
        Map<String,List<JSONObject>> stores=new LinkedHashMap<>();
        for(var i:items)stores.computeIfAbsent(i.optString("store","拾物自营"),k->new ArrayList<>()).add(i);
        if(stores.size()>1){gap(body,14);add(body,hint("本次将按店铺生成 "+stores.size()+" 笔订单，分别发货。"));}
        for(var entry:stores.entrySet()){
            gap(body,14);var group=card(body);sectionTitle(group,"包裹",entry.getKey());summary(group,entry.getValue());
        }
        gap(body,14);bill(card(body),items);
        var foot=footer();var total=flex(foot,col());add(total,hint("合计 "+count(items)+" 件商品"));add(total,text(money(sum(items)),18,BLUE,true));
        add(foot,button("提交订单",true,()->{
            String who=name.getText().toString().trim(),tel=phone.getText().toString().trim(),where=place.getText().toString().trim();
            if(shipTo!=null){who=shipTo.optString("name");tel=shipTo.optString("phone");where=shipTo.optString("address");}
            if(invalid(name,who.isEmpty(),"请填写收货人姓名")||
                invalid(phone,!tel.matches("[0-9+ -]{6,20}")||tel.replaceAll("[^0-9]","").length()<6,"电话至少包含 6 位数字")||
                invalid(place,where.isEmpty(),"请填写详细地址"))return;
            var lines=new JSONArray();
            for(var i:items)lines.put(obj("id",i.optString("id"),"spec",i.optString("spec"),"price",i.optLong("price"),"quantity",i.optInt("quantity")));
            var b=obj("name",who,"phone",tel,"address",where,"items",lines,"requestId",UUID.randomUUID().toString());
            String pending=prefs.getString(key("pending"),null);
            if(pending!=null)b=parse(pending);
            if(!prefs.edit().putString(key("pending"),b.toString()).commit()){toast("无法保存提交标识");return;}
            submit(b);
        }),130,48,0);
        feedback=add(root,center(text("",13,RED,false)));
    }
    void showPending(){
        pendingDeferred=false;
        page="确认";hideKeyboard();root.removeAllViews();searchField=null;
        var pending=parse(prefs.getString(key("pending"),"{}"));
        bar("核对提交结果",false);content(true,pad);
        var panel=card(body);add(panel,title("上次提交的结果待确认"));gap(panel,12);
        add(panel,hint("先查询是否已生成订单，查询不会再次下单。"));gap(panel,12);
        pair(panel,"收货人",pending.optString("name"),false);
        pair(panel,"收货地址",pending.optString("address"),false);
        var items=list(pending,"items");long total=0;
        for(var i:items)total+=i.optLong("price")*i.optInt("quantity");
        pair(panel,"原订单金额",money(total),true);
        gap(body,18);feedback=add(body,text("",13,RED,false));gap(body,10);
        var lookup=add(body,button("查询提交结果",true,()->{
            call("checkout/status",obj("requestId",pending.optString("requestId")),response->{
                if(response.optBoolean("found")){savedOrder(response);return;}
                showPending();
                feedback.setText("暂未查到订单。可再次查询，或按原商品和收货信息重试。");
                gap(body,12);
                add(body,button("按原信息重试提交",false,()->confirm("确认再次提交原订单？系统会复用原提交编号。",()->submit(pending))));
            });
        }));
        lookup.setTag("retry");
    }
    void submit(JSONObject request){
        hideKeyboard();call("checkout",request,this::savedOrder);
    }
    void savedOrder(JSONObject result){
        state=result;oid=result.optString("orderId");
        var edit=prefs.edit();
        for(var k:Arrays.asList("name","phone","address","pending"))edit.remove(key(k));
        edit.apply();orderFilter="全部";ordersY=0;go("成功");
    }
    void summary(LinearLayout p,List<JSONObject> items){
        for(var item:items){
            gap(p,16);var r=add(p,row());add(r,picture(item.optString("image")),62,70,0);
            gap(r,12);var copy=flex(r,col());
            add(copy,text(item.optString("name"),14,INK,true));gap(copy,4);
            add(copy,hint(item.optString("spec").isEmpty()?item.optString("subtitle"):item.optString("spec")));gap(copy,5);
            var price=add(copy,row());flex(price,text(money(item.optLong("price")),14,INK,true));
            add(price,hint("× "+item.optInt("quantity")),AUTO,AUTO,0);
        }
    }
    void pair(LinearLayout p,String title,String value,boolean highlight){
        var row=add(p,inset(row(),0,8));add(row,hint(title),80,AUTO,0);
        var v=flex(row,text(value,highlight?17:13,highlight?BLUE:INK,highlight));v.setGravity(Gravity.END);
    }
    void bill(LinearLayout p,List<JSONObject> items){
        pair(p,"商品件数",count(items)+" 件",false);pair(p,"商品金额",money(sum(items)),false);
        pair(p,"运费","包邮   ¥0.00",false);gap(p,6);line(p);gap(p,6);pair(p,"订单合计",money(sum(items)),true);
    }
    void support(){
        bar("AI 客服",false);content(true,16);
        var intro=add(body,inset(round(col(),TINT,16),20,24));
        add(intro,text("AI 客服  ·  待开发",21,BLUE,true));gap(intro,12);
        add(intro,hint("以下功能尚未开放，当前页面不会发送消息或读取订单。"));
        String[][] plan={{"商品咨询","了解商品特点、材质与价格，比较不同商品。"},
            {"订单查询","查询本人订单状态、发货进度与物流单号。"},
            {"使用帮助","了解如何设置默认地址、下单、取消或确认签收。"}};
        for(var feature:plan){
            gap(body,14);var card=card(body);
            sectionTitle(card,feature[0].equals("商品咨询")?"包裹":feature[0].equals("订单查询")?"订单":"客服",feature[0]);
            gap(card,8);add(card,hint(feature[1]));
        }
        gap(body,22);add(body,button("返回我的",false,this::back));
    }
    void profile(){
        content(true,0);
        body.setPadding(0,0,0,dp(16));
        int width=getResources().getConfiguration().screenWidthDp;
        float fontScale=getResources().getConfiguration().fontScale;
        int side=Math.max(pad,(width-560)/2);
        int available=width-2*side;
        int topActionWidth=Math.max(47,Math.round(48*fontScale));
        boolean stackHeader=available-3*topActionWidth<176;

        var header=add(body,inset(round(col(),TINT,0),side,14));
        var top=add(header,row());
        var identity=stackHeader?add(top,row()):flex(top,row());
        profileIdentity(identity);
        var tools=stackHeader?add(header,row()):top;
        if(stackHeader)gap(header,2);
        add(tools,profileAction(R.drawable.profile_map_pin,"地址",0,false,()->{picking=false;go("地址簿");}),
            stackHeader?0:topActionWidth,AUTO,stackHeader?1:0);
        add(tools,profileAction(R.drawable.profile_headset,"客服",0,false,()->go("客服")),
            stackHeader?0:topActionWidth,AUTO,stackHeader?1:0);
        add(tools,profileAction(R.drawable.profile_settings,"设置",0,false,()->go("账号设置")),
            stackHeader?0:topActionWidth,AUTO,stackHeader?1:0);
        gap(body,12);
        var overview=add(header,profileCard(14,12));
        if(user()==null){
            var prompt=add(overview,row());
            flex(prompt,hint("登录后可查看订单和购物车"));
            gap(prompt,8);
            add(prompt,button("登录 / 注册",true,this::signInFromProfile),AUTO,AUTO,0);
        }else{
            long orderAmount=0;
            for(var order:data("orders"))
                if(!"已取消".equals(order.optString("status")))orderAmount+=order.optLong("total");
            add(overview,text("有效订单金额",13,MUTED,false));
            gap(overview,4);
            add(overview,text(money(orderAmount),27,BLUE,true));
            gap(overview,12);line(overview);gap(overview,8);
            var totals=add(overview,row());
            addProfileMetric(totals,"累计订单",numberOf("全部"),()->openOrders("全部"));
            add(totals,new View(this),1,28,0).setBackgroundColor(LINE);
            addProfileMetric(totals,"购物车商品",cartCount(),()->go("购物车"));
        }

        var sections=add(body,inset(col(),side,0));
        var shortcuts=add(sections,profileCard(4,7));
        var services=add(shortcuts,row());
        flex(services,profileAction(R.drawable.profile_package,"查物流",0,false,()->openOrders("已发货")));
        flex(services,profileAction(R.drawable.profile_shopping_cart,"购物车",0,false,()->go("购物车")));
        flex(services,profileAction(R.drawable.profile_message_circle,"售后消息",state.optInt("unreadMessages"),true,()->go("消息")));
        flex(services,profileAction(R.drawable.profile_store,"商家工作台",0,false,
            ()->startActivity(new android.content.Intent(this,WorkspaceActivity.class))));
        gap(sections,12);
        profileOrderCard(sections,available,fontScale);
        nav();
    }
    LinearLayout profileCard(int horizontal,int vertical){
        var card=inset(col(),horizontal,vertical);
        card.setBackground(shape(WHITE,15,LINE));
        return card;
    }
    void profileIdentity(LinearLayout identity){
        var u=user();
        String name=u==null?"你好，访客":u.optString("nickname",u.optString("username"));
        var frame=add(identity,new FrameLayout(this),56,56,0);
        frame.setBackground(shape(WHITE,30,LINE));
        frame.addView(avatar(u==null?"":u.optString("avatar"),u==null?"我":name),
            new FrameLayout.LayoutParams(dp(50),dp(50),Gravity.CENTER));
        gap(identity,8);
        var labels=flex(identity,col());
        var titleRow=add(labels,row());
        var displayName=flex(titleRow,text(name,21,INK,true));
        displayName.setMaxLines(1);displayName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(titleRow,vectorIcon(R.drawable.profile_chevron_right,MUTED),14,16,0);
        gap(labels,4);
        add(labels,text(u==null?"登录 / 注册":"UID "+u.optString("uid"),12,MUTED,false));
        identity.setMinimumHeight(dp(64));
        tap(identity,u==null?this::signInFromProfile:()->go("个人资料"));
    }
    void signInFromProfile(){
        target="我的";origin=page;go("登录");
    }
    LinearLayout profileAction(int image,String label,int count,boolean unread,Runnable action){
        var item=inset(col(),2,6);
        item.setMinimumHeight(dp(56));item.setGravity(Gravity.CENTER_HORIZONTAL);
        var glyph=add(item,new FrameLayout(this),48,28,0);
        glyph.addView(vectorIcon(image,INK),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));
        if(count>0){
            var badge=unread?unreadBadge(count):inset(round(center(text(count>99?"99+":Integer.toString(count),10,BLUE,true)),TINT,12),4,0);
            badge.setMinWidth(dp(17));badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            glyph.addView(badge,new FrameLayout.LayoutParams(AUTO,dp(17),Gravity.TOP|Gravity.END));
            item.setContentDescription(label+"，"+count+(unread?" 条未读":" 笔"));
        }
        gap(item,4);add(item,center(text(label,12,INK,false)));
        return tap(item,action);
    }
    void addProfileMetric(LinearLayout parent,String label,int count,Runnable action){
        var cell=flex(parent,tap(inset(col(),4,4),action));
        cell.setMinimumHeight(dp(44));
        add(cell,center(text(Integer.toString(count),18,INK,true)));
        gap(cell,3);add(cell,center(hint(label)));
    }
    void profileOrderCard(LinearLayout sections,int available,float fontScale){
        var orders=add(sections,profileCard(8,8));
        var heading=add(orders,inset(row(),6,0));
        flex(heading,title("我的订单"));
        add(heading,link("全部订单  ›",()->openOrders("全部")),AUTO,44,0);
        var statuses=add(orders,row());
        String[] filters={"已提交","已发货","已完成","已取消",RETURNS};
        String[] labels={"待发货","待收货","已完成","已取消",RETURNS};
        int[] icons={R.drawable.profile_package,R.drawable.profile_truck,R.drawable.profile_circle_check,
            R.drawable.profile_ban,R.drawable.profile_rotate_ccw};
        boolean wrap=available-16<5*Math.max(51,Math.round(52*fontScale));
        for(int i=0;i<filters.length;i++){
            if(wrap&&i==3)statuses=add(orders,row());
            String filter=filters[i];
            flex(statuses,profileAction(icons[i],labels[i],numberOf(filter),false,()->openOrders(filter)));
        }
    }
    void accountSettings(){
        bar("账号设置",false);content(true,pad);
        if(user()==null){
            add(body,button("登录 / 注册",true,this::signInFromProfile));
            return;
        }
        var panel=add(body,profileCard(14,12));
        var edit=add(panel,tap(row(),()->go("个人资料")));
        edit.setMinimumHeight(dp(48));
        add(edit,vectorIcon(R.drawable.profile_user_round,BLUE),22,22,0);gap(edit,10);
        flex(edit,title("个人资料"));
        add(edit,vectorIcon(R.drawable.profile_chevron_right,MUTED),16,16,0);
        gap(body,14);
        add(body,button("退出登录",false,()->confirm("确定退出当前账号？",()->call("logout",obj(),r->{
            prefs.edit().remove("token").apply();account="";inboxQuery="";inboxY=0;state=null;root.removeAllViews();page="商城";refresh();
        }))));
    }
    String date(JSONObject o){
        return Instant.parse(o.optString("createdAt")).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"));
    }
    int statusColor(String status){
        switch(status){
            case "已取消":return MUTED;
            case "已提交":return 0xff996113;
            case "已发货":return BLUE;
            default:return GREEN;
        }
    }
    void openOrders(String filter){
        if(user()==null){go("订单");orderFilter=filter;return;}
        orderFilter=filter;ordersY=0;page="订单";render(false);
    }
    int numberOf(String filter){
        int count=0;
        for(var o:data("orders"))if(orderMatches(o,filter))count++;
        return count;
    }
    boolean orderMatches(JSONObject order,String filter){
        if(RETURNS.equals(filter))return canRequestReturn(order)||!list(order,"claims").isEmpty();
        return filter.equals("全部")||filter.equals(order.optString("status"));
    }
    void orders(){
        bar("全部订单",false);
        var filters=add(root,inset(row(),8,4));
        var tabs=new ArrayList<>(Arrays.asList(ORDER_STATES));tabs.add(RETURNS);
        for(String name:tabs){
            boolean active=orderFilter.equals(name);
            var chip=pill(name.equals("已提交")?"待发货":name,active,()->openOrders(name));
            add(filters,inset(chip,1,0),0,44,1);
        }
        content(true,16);
        if(!data("orders").isEmpty()&&numberOf(orderFilter)==0)empty(RETURNS.equals(orderFilter)?"没有可申请或已申请退换货的订单":"这个状态下还没有订单","查看全部订单",()->openOrders("全部"));
        if(data("orders").isEmpty())empty("还没有订单","去逛商城",()->go("商城"));
        for(var o:data("orders")){
            if(!orderMatches(o,orderFilter))continue;
            var c=card(body);tap(c,()->{oid=o.optString("id");go("订单详情");});
            add(c,title(o.optString("store","拾物自营")));gap(c,8);var head=add(c,row());flex(head,hint(date(o)));
            String stage=o.optString("status");int tone=statusColor(stage);
            add(head,badge(stage.equals("已提交")?"待发货":stage,tone,(tone&0xffffff)|0x15000000),AUTO,AUTO,0);gap(c,12);line(c);
            var items=list(o,"items");summary(c,items);gap(c,14);line(c);gap(c,10);var foot=add(c,row());
            flex(foot,text("共 "+count(items)+" 件  合计 "+money(o.optLong("total")),14,INK,true));
            if("已提交".equals(o.optString("status")))add(c,link("申请取消",()->cancelOrder(o.optString("id"))));
            add(foot,link("查看详情  〉",()->{oid=o.optString("id");go("订单详情");}),86,44,0);
            if(RETURNS.equals(orderFilter))serviceActions(o,c);
            gap(body,14);
        }
    }
    void cancelOrder(String id){
        confirm("申请后订单将立即取消，无需商家审批。确认取消这笔订单？",()->{
            call("cancel",obj("id",id),result->{state=result;render(true);toast("订单已取消");});
        });
    }
    void receipt(JSONObject o){
        var c=card(body);pair(c,"订单编号",oid,false);pair(c,"提交时间",date(o),false);pair(c,"订单状态",o.optString("status"),false);
        if(page.equals("成功"))pair(c,"订单合计",money(o.optLong("total")),true);
    }
    void success(){
        bar("提交结果",false);content(true,pad);
        var o=find("orders",oid);
        if(o==null){empty("订单不可用","返回商城",()->go("商城"));return;}
        gap(body,36);var mark=add(body,row());mark.setGravity(Gravity.CENTER);
        add(mark,round(center(text("✓",38,GREEN,true)),0xffe5f5ed,42),80,80,0);
        gap(body,24);add(body,center(text("订单提交成功",24,INK,true)));gap(body,10);
        add(body,center(hint("好物已记下，感谢你的选择。")));gap(body,26);
        var parts=new ArrayList<JSONObject>();
        for(var item:data("orders"))if(oid.equals(item.optString("batchId")))parts.add(item);
        if(parts.size()>1){
            long total=0;for(var item:parts)total+=item.optLong("total");
            gap(body,16);add(body,title("共 "+parts.size()+" 笔店铺订单，合计 "+money(total)));
            for(var item:parts)add(body,link(item.optString("store")+"    "+money(item.optLong("total"))+"  〉",()->{
                oid=item.optString("id");go("订单详情");
            }));
            add(body,button("全部订单",true,()->openOrders("全部")));return;
        }
        receipt(o);gap(body,24);add(body,button("查看订单",true,()->go("订单详情")));gap(body,12);add(body,button("继续购物",false,()->go("商城")));
    }
    void order(){
        bar("订单详情",false);content(true,16);
        var o=find("orders",oid);
        if(o==null){empty("订单不可用","返回订单列表",this::back);return;}
        String stage=o.optString("status");
        int tint=statusColor(stage);
        var status=add(body,inset(round(col(),TINT,12),18,20));
        status.setBackground(shape(stage.equals("已提交")?0xfffff4dd:stage.equals("已完成")?0xffe5f5ed:stage.equals("已取消")?0xffe6eaf0:TINT,12,0));
        var headline=add(status,row());add(headline,icon(stage,tint),28,30,0);gap(headline,8);
        flex(headline,text(stage.equals("已提交")?"等待商家发货":"订单"+stage,19,tint,true));gap(status,6);add(status,hint(o.optString("store","拾物自营")));
        if(o.has("shipment")){
            var ship=o.optJSONObject("shipment");gap(status,8);
            var shipment=add(status,row());
            flex(shipment,hint(ship.optString("company")+"  "+ship.optString("tracking"))).setTextIsSelectable(true);
            add(shipment,link("复制单号",()->{
                getSystemService(android.content.ClipboardManager.class).setPrimaryClip(
                    android.content.ClipData.newPlainText("物流单号",ship.optString("tracking")));
                toast("物流单号已复制");
            }),76,44,0);
        }
        if(stage.equals("已提交")){
            var action=footer();flex(action,hint("发货前可直接取消"));String id=oid;
            add(action,button("申请取消",false,()->cancelOrder(id)),122,48,0);
        }
        if(stage.equals("已发货")){
            var controls=footer();flex(controls,hint("收到商品后再确认"));
            final String receiving=oid;
            add(controls,button("确认签收",true,()->confirm("确认已收到商品？确认后订单将完成。",()->{
                call("receive",obj("id",receiving),result->{state=result;render(false);toast("已签收，订单已完成");});
            })),128,48,0);
        }
        if(canRequestReturn(o)||!list(o,"claims").isEmpty())serviceActions(o,body);
        if(o.has("cancelReason"))add(status,hint("取消原因  "+o.optString("cancelReason")));
        var events=list(o,"history");
        if(!events.isEmpty()){
            gap(body,14);var timeline=card(body);sectionTitle(timeline,"订单","订单进度");gap(timeline,8);
            Collections.reverse(events);
            for(var e:events){
                String v=e.optString("status");
                var event=add(timeline,inset(row(),0,7));
                add(event,round(new View(this),statusColor(v),6),9,9,0);gap(event,10);
                flex(event,text("买家签收".equals(e.optString("actor"))?"已签收 · 已完成":v,14,INK,true));
                add(event,hint(date(obj("createdAt",e.optString("at")))),AUTO,AUTO,0);
            }
        }
        gap(body,14);var address=card(body);var rec=o.optJSONObject("recipient");
        sectionTitle(address,"地址","收货信息");gap(address,12);add(address,hint(rec.optString("name")+"    "+rec.optString("phone")));
        gap(address,8);add(address,hint(rec.optString("address")));
        gap(body,14);var items=list(o,"items");var c=card(body);sectionTitle(c,"包裹","商品清单");summary(c,items);
        gap(body,14);bill(card(body),items);gap(body,14);receipt(o);
    }
}
