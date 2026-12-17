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

abstract class ShoppingUi extends Ui {
    abstract void bar(String title,boolean bag);
    abstract void pair(LinearLayout row,String title,String value,boolean highlight);
    abstract void back();
    abstract void go(String next);
    abstract void render(boolean retain);
    abstract JSONObject user();
    abstract JSONObject find(String key,String id);
    abstract List<JSONObject> data(String key);
    abstract void changeCart(JSONObject b);
    abstract void call(String path,JSONObject request,Consumer<JSONObject> done);
    abstract void markRead(String conversationId,long throughId);
    abstract void empty(String msg,String action,Runnable next);
    abstract String date(JSONObject o);
    final ExecutorService io=Executors.newSingleThreadExecutor();
    JSONObject state;
    String page="商城",target="我的",origin="商城",pid="",oid="",account="";
    int quantity=1,homeY,ordersY;
    boolean offline, pendingDeferred;
    String addressId="",selectedId="";
    boolean picking;
    TextView feedback;
    android.app.Dialog sheet;
    GeoMap map;
    void stopFix(){if(map!=null)map.stop();}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grant){
        super.onRequestPermissionsResult(code,permissions,grant);
        if(code==78&&map!=null)map.locate(false);
    }
    void showSheet(LinearLayout box,int height){
        showSheet(box,height,false);
    }
    void showSheet(LinearLayout box,int height,boolean fitKeyboard){
        if(sheet!=null)return;
        int theme=fitKeyboard?android.R.style.Theme_Material_Light_NoActionBar:android.R.style.Theme_Material_Light_Dialog_NoActionBar;
        sheet=new android.app.Dialog(this,theme);
        var dialog=sheet;
        round(box,WHITE,18);
        var win=dialog.getWindow();
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        win.setGravity(Gravity.BOTTOM);
        int keyboardMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        if(fitKeyboard)keyboardMode|=WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN;
        win.setSoftInputMode(keyboardMode);
        dialog.setOnDismissListener(d->{
            if(sheet==dialog){stopFix();map=null;sheet=null;feedback=null;}
        });
        if(fitKeyboard){
            var overlay=new FrameLayout(this);
            overlay.setOnClickListener(v->dialog.dismiss());
            box.setClickable(true);
            overlay.addView(box,new FrameLayout.LayoutParams(FULL,0,Gravity.BOTTOM));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setDimAmount(.55f);
            if(Build.VERSION.SDK_INT>=30){
                win.setDecorFitsSystemWindows(false);
                win.setStatusBarColor(android.graphics.Color.TRANSPARENT);
                win.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
                overlay.setOnApplyWindowInsetsListener((v,insets)->{
                    var safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                    overlay.setPadding(safe.left,safe.top,safe.right,safe.bottom);
                    limitSheetHeight(overlay,box,height);
                    return WindowInsets.CONSUMED;
                });
            }
            overlay.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB)->limitSheetHeight(overlay,box,height));
            dialog.setContentView(overlay);
        }else{
            dialog.setContentView(box);
            dialog.setCanceledOnTouchOutside(true);
        }
        dialog.show();
        win.setLayout(FULL,fitKeyboard?FULL:Math.min(dp(height),(int)(window.getHeight()*.9)));
    }
    private void limitSheetHeight(FrameLayout overlay,LinearLayout box,int maxHeight){
        int available=Math.max(0,overlay.getHeight()-overlay.getPaddingTop()-overlay.getPaddingBottom());
        int height=Math.min(dp(maxHeight),(int)(available*.9));
        var layout=box.getLayoutParams();
        if(layout.height==height)return;
        layout.height=height;
        box.setLayoutParams(layout);
    }
    String specProductId="",selectedSpec="";
    String specImage(JSONObject product,JSONObject option){
        return option.optString("image","").isEmpty()?product.optString("image"):option.optString("image");
    }
    void chooseSpec(JSONObject product){
        var options=list(product,"specs");
        if(options.isEmpty()||sheet!=null)return;
        String productId=product.optString("id");
        if(!productId.equals(specProductId)){specProductId=productId;selectedSpec="";}
        var box=inset(col(),16,12);
        var header=add(box,row());
        add(header,icon("地址",INK),22,32,0);gap(header,8);
        var dest=data("addresses");
        var delivery=flex(header,text(dest.isEmpty()?"结算时填写收货地址":dest.get(0).optString("address"),14,INK,true));
        delivery.setMaxLines(2);
        add(header,button("关闭",false,()->sheet.dismiss()),58,48,0);
        line(box);gap(box,12);
        var hero=add(box,row());
        var thumbnail=add(hero,new FrameLayout(this),88,88,0);gap(hero,14);
        var info=flex(hero,col());var price=add(info,text("",23,BLUE,true));
        var chosen=add(info,hint(""));gap(info,4);
        var counter=add(info,row());
        gap(box,16);add(box,title("商品规格  ("+options.size()+")"));gap(box,12);
        var scroll=add(box,new ScrollView(this),FULL,0,1);
        var grid=col();scroll.addView(grid);
        var tiles=new ArrayList<LinearLayout>();
        var action=add(box,button("",true,()->{
            if(selectedSpec.isEmpty()){toast("请选择商品规格");return;}
            sheet.dismiss();
            if(user()==null){target="详情";origin="详情";go("登录");return;}
            changeCart(obj("op","add","id",productId,"spec",selectedSpec,"quantity",quantity));
        }));
        Runnable repaint=new Runnable(){public void run(){
            JSONObject chosenOption=null;
            for(var option:options)if(option.optString("name").equals(selectedSpec)){chosenOption=option;break;}
            if(chosenOption==null)selectedSpec="";
            price.setText(chosenOption==null?money(product.optLong("price"))+" 起":money(chosenOption.optLong("price")));
            chosen.setText(chosenOption==null?"请选择规格":selectedSpec);
            String image=chosenOption==null?product.optString("image"):specImage(product,chosenOption);
            if(!image.equals(thumbnail.getTag())){
                thumbnail.removeAllViews();thumbnail.addView(picture(image));thumbnail.setTag(image);
            }
            boolean ready=chosenOption!=null;
            action.setEnabled(ready);
            action.setAlpha(ready?1f:0.55f);
            action.setText(!ready?"请选择规格":user()==null?"登录后继续":"加入购物车    "+money(chosenOption.optLong("price")*quantity));
            counter.removeAllViews();add(counter,stepper(quantity,n->{quantity=n;run();}),AUTO,44,0);
            for(int i=0;i<tiles.size();i++){
                boolean active=options.get(i).optString("name").equals(selectedSpec);var tile=tiles.get(i);
                tile.setSelected(active);tile.setBackground(shape(active?TINT:SOFT,10,active?BLUE:0));
            }
        }};
        for(int i=0;i<options.size();i+=3){
            var r=add(grid,row());r.setGravity(Gravity.TOP);
            for(int j=i;j<i+3;j++){
                if(j>i)gap(r,8);
                if(j>=options.size()){flex(r,new View(this));continue;}
                var v=options.get(j);
                var tile=flex(r,tap(inset(col(),5,6),()->{selectedSpec=v.optString("name");repaint.run();}));
                tiles.add(tile);
                add(tile,picture(specImage(product,v)),FULL,86,0);
                gap(tile,6);add(tile,text(v.optString("name"),13,INK,true));
                add(tile,text(money(v.optLong("price")),13,BLUE,true));
            }
            gap(grid,10);
        }
        repaint.run();showSheet(box,options.size()>3?620:460);
    }

    String avatarDraft;
    EditText nickname;
    LinearLayout avatarArea;
    View avatar(String src,String name){
        if(!src.isEmpty())return round(picture(src),SOFT,60);
        return round(center(text(name.isEmpty()?"我":name.substring(0,name.offsetByCodePoints(0,1)),21,WHITE,true)),BLUE,60);
    }
    void paintAvatar(){
        avatarArea.removeAllViews();add(avatarArea,avatar(avatarDraft,user().optString("nickname")),88,88,0);
    }
    void editProfile(){
        bar("个人资料",false);content(true,16);
        var c=card(body);avatarDraft=user().optString("avatar");
        avatarArea=add(c,row());avatarArea.setGravity(Gravity.CENTER);paintAvatar();
        add(c,link("从相册选择头像",()->{
            var pick=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).setType("image/*");
            try{startActivityForResult(pick,79);}catch(Exception e){toast("设备没有可用的照片选择器");}
        }));
        add(c,link("恢复文字头像",()->{avatarDraft="";paintAvatar();}));
        line(c);pair(c,"UID",user().optString("uid"),true);pair(c,"登录账号",user().optString("username"),false);
        nickname=field(c,"昵称","最多 24 字",user().optString("nickname"),1,24,null);
        gap(c,10);add(c,hint("昵称可重复。更改昵称不会影响登录账号和 UID。"));
        feedback=add(c,text("",13,RED,false));
        flex(footer(),button("保存资料",true,()->{
            String nick=value(nickname);
            if(invalid(nickname,nick.isEmpty(),"请填写昵称"))return;
            call("profile",obj("nickname",nick,"avatar",avatarDraft),result->{state=result;go("我的");});
        }));
    }
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(request!=79||result!=RESULT_OK||data==null||data.getData()==null)return;
        var uri=data.getData();
        io.execute(()->{
            try{
                var opts=new android.graphics.BitmapFactory.Options();opts.inJustDecodeBounds=true;
                try(var in=getContentResolver().openInputStream(uri)){android.graphics.BitmapFactory.decodeStream(in,null,opts);}
                opts.inJustDecodeBounds=false;opts.inSampleSize=1;
                while(Math.max(opts.outHeight,opts.outWidth)/opts.inSampleSize>1024)opts.inSampleSize*=2;
                try(var in=getContentResolver().openInputStream(uri)){
                    var bitmap=android.graphics.BitmapFactory.decodeStream(in,null,opts);
                    var square=android.media.ThumbnailUtils.extractThumbnail(bitmap,256,256);
                    var bytes=new java.io.ByteArrayOutputStream();
                    square.compress(android.graphics.Bitmap.CompressFormat.JPEG,88,bytes);
                    String src="data:image/jpeg;base64,"+android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP);
                    runOnUiThread(()->{if(!isDestroyed()&&page.equals("个人资料")){avatarDraft=src;paintAvatar();}});
                }
            }catch(Exception e){runOnUiThread(()->toast("照片读取失败，请换一张图片"));}
        });
    }
    String value(EditText field){return field.getText().toString().trim();}
    boolean managing;
    void addresses(){
        var top=add(root,inset(row(),6,6));
        add(top,tap(icon("返回",INK),this::back),38,44,0);flex(top,title("收货地址"));
        var search=add(top,icon("搜索",INK),38,44,0);
        search.setContentDescription("搜索地址");
        add(top,link(managing?"完成":"管理",()->{managing=!managing;render(false);}),46,44,0).setTextColor(INK);
        add(top,button("新增地址",true,()->addressSheet(obj())),80,48,0);
        content(false,16);
        var queryBox=add(body,new EditText(this));queryBox.setVisibility(View.GONE);
        queryBox.setHint("搜索收货人、电话、地址或标签");queryBox.setTextSize(14);queryBox.setSingleLine();
        var entries=add(body,col());
        tap(search,()->{
            boolean on=queryBox.getVisibility()==View.VISIBLE;
            queryBox.setText("");queryBox.setVisibility(on?View.GONE:View.VISIBLE);
            if(on)hideKeyboard();else queryBox.requestFocus();
        });
        queryBox.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable t){}
            public void onTextChanged(CharSequence t,int a,int b,int c){fillAddresses(entries,t.toString().trim());}
        });
        fillAddresses(entries,"");feedback=add(body,text("",13,RED,false));
    }
    void fillAddresses(LinearLayout entries,String q){
        entries.removeAllViews();
        for(var a:data("addresses")){
            String key=a.optString("id"),region=a.optString("region"),detail=a.optString("address"),tag=a.optString("tag");
            if(!(detail+tag+a.optString("name")+a.optString("phone")).contains(q))continue;
            if(region.isEmpty()&&detail.indexOf(' ')>0)region=detail.substring(0,detail.indexOf(' '));
            if(!region.isEmpty()&&detail.startsWith(region+" "))detail=detail.substring(region.length()).trim();
            var c=add(entries,inset(col(),0,14));var main=add(c,row());var copy=flex(main,col());
            if(!region.isEmpty()){add(copy,hint(region));gap(copy,7);}
            add(copy,text(detail,17,INK,true));gap(copy,10);
            var meta=add(copy,row());flex(meta,text(a.optString("name")+"  "+a.optString("phone"),14,INK,false));
            boolean preferred=a.optBoolean("preferred");
            if(preferred)add(meta,badge("默认",BLUE,TINT),AUTO,AUTO,0);
            if(!tag.isEmpty()){gap(meta,4);add(meta,badge(tag,BLUE,TINT),AUTO,AUTO,0).setMaxWidth(dp(80));}
            add(main,link("编辑",()->addressSheet(a)),46,48,0).setTextColor(MUTED);
            tap(copy,()->{if(picking){selectedId=key;go("确认");}else addressSheet(a);});
            if(managing||picking){
                gap(c,8);var actions=add(c,row());
                if(picking)flex(actions,link("使用此地址",()->{selectedId=key;go("确认");}));
                if(managing){
                    if(!preferred)flex(actions,link("设为默认",()->changeAddress(obj("op","default","id",key))));
                    flex(actions,link("删除",()->confirm("删除此地址？",()->changeAddress(obj("op","delete","id",key))))).setTextColor(RED);
                }
            }
            line(entries);
        }
        if(entries.getChildCount()==0){
            gap(entries,56);add(entries,center(title(q.isEmpty()?"还没有收货地址":"没有匹配的地址")));
            if(q.isEmpty())add(entries,link("＋ 新增收货地址",()->addressSheet(obj())));
        }
    }
    void changeAddress(JSONObject req){
        call("address",req,result->{
            if(sheet!=null)sheet.dismiss();
            state=result;
            if(req.optBoolean("preferred")||"default".equals(req.optString("op"))||"delete".equals(req.optString("op"))&&selectedId.equals(req.optString("id")))selectedId="";
            if(picking&&req.optString("op").equals("save")){
                selectedId=result.optString("addressId");go("确认");
            }else go("地址簿");
        });
    }
    EditText flat(LinearLayout parent,String prompt,String initial,int max){
        var e=add(parent,new EditText(this),FULL,52,0);e.setHint(prompt);e.setText(initial);e.setSingleLine();
        e.setTextSize(15);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setBackground(null);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});line(parent);return e;
    }
    void addressSheet(JSONObject a){
        var box=col();var sc=add(box,new ScrollView(this),FULL,0,1);var inner=col();sc.addView(inner);
        var area=add(inner,new FrameLayout(this),FULL,180,0);
        var form=add(inner,inset(col(),16,10));
        var tools=add(form,inset(round(row(),SOFT,12),8,0));
        var search=flex(tools,new EditText(this));search.setHint("搜索地点，快速填写");search.setTextSize(14);search.setSingleLine();search.setBackground(null);
        add(tools,link("搜索",()->map.search(value(search))),48,48,0);
        add(tools,link("定位",()->map.locate(true)),48,48,0);
        var place=add(form,row());var region=flat(place,"* 所在地区",a.optString("region"),80);
        place.removeViewAt(1);region.setLayoutParams(new LinearLayout.LayoutParams(0,dp(52),1));
        var check=add(place,new CheckBox(this),AUTO,48,0);check.setText("默认地址");check.setTextColor(MUTED);
        check.setChecked(a.optBoolean("preferred")||data("addresses").isEmpty());check.setEnabled(!check.isChecked());line(form);
        String address=a.optString("address"),prefix=value(region)+" ";
        var detail=flat(form,"* 详细地址与门牌号",address.startsWith(prefix)?address.substring(prefix.length()):address,160);
        var name=flat(form,"* 收货人姓名",a.optString("name"),30);
        var phone=flat(form,"* 手机号码",a.optString("phone"),20);phone.setInputType(3);
        gap(form,14);add(form,title("地址标签"));gap(form,10);
        var rail=add(form,new HorizontalScrollView(this));var labels=row();rail.addView(labels);
        var tag=flat(form,"自定义标签（选填）",a.optString("tag"),12);
        for(String label:Arrays.asList("家","公司","学校","父母","朋友","自定义")){
            var chip=add(labels,round(inset(link(label,()->{
                if(label.equals("自定义")){tag.setVisibility(View.VISIBLE);tag.setText("");tag.requestFocus();}
                else{tag.setText(value(tag).equals(label)?"":label);tag.setVisibility(View.GONE);}
                updateTags(labels,value(tag));
            }),10,0),SOFT,8),AUTO,42,0);chip.setTextColor(INK);gap(labels,6);
        }
        if(Arrays.asList("","家","公司","学校","父母","朋友").contains(value(tag)))tag.setVisibility(View.GONE);
        updateTags(labels,value(tag));
        map=new GeoMap(this,region,detail);area.addView(map);
        var close=button("关闭",false,()->sheet.dismiss());area.addView(close,new FrameLayout.LayoutParams(dp(54),dp(48),Gravity.TOP|Gravity.RIGHT));
        var foot=add(box,inset(col(),16,10));feedback=add(foot,text("",13,RED,false));
        add(foot,button("保存地址",true,()->{
            String where=(value(region)+" "+value(detail)).trim(),tel=value(phone);
            if(invalid(region,value(region).isEmpty()&&!a.has("id"),"请填写省市区")||invalid(detail,value(detail).isEmpty()||where.length()>200,"请填写详细地址，合计不超过 200 字")||
               invalid(name,value(name).isEmpty(),"请填写收货人")||invalid(phone,!tel.matches("[0-9+ -]{6,20}")||tel.replaceAll("[^0-9]","").length()<6,"请检查电话"))return;
            changeAddress(obj("op","save","id",a.optString("id"),"name",value(name),"phone",tel,"region",value(region),"address",where,"tag",value(tag),"preferred",check.isChecked()));
        }));
        showSheet(box,700);
    }
    void updateTags(LinearLayout labels,String selected){
        for(int i=0;i<labels.getChildCount();i+=2){var t=(TextView)labels.getChildAt(i);boolean on=t.getText().toString().equals(selected);
            t.setBackground(shape(on?TINT:SOFT,8,on?BLUE:0));t.setTextColor(on?BLUE:INK);}
    }
    String claimId="";
    JSONObject serviceItem=obj();
    String chatOrderId="";
    LinearLayout log,composer;
    String lastMessages;
    long lastChatMessageId;
    String inboxQuery="";
    int inboxY;
    record Conversation(JSONObject order,JSONObject claim,Instant updated,String store,String product,String preview){}
    String itemTitle(JSONObject i){
        return i.optString("name")+(i.optString("spec").isEmpty()?"":" · "+i.optString("spec"))+" × "+i.optInt("quantity");
    }
    boolean sameLine(JSONObject i,JSONObject c){
        return i.optString("productId").equals(c.optString("productId"))&&i.optString("spec").equals(c.optString("spec"));
    }
    boolean canRequestReturn(JSONObject order){
        String stage=order.optString("status");
        return stage.equals("已发货")||stage.equals("已完成");
    }
    void serviceActions(JSONObject order,LinearLayout parent){
        gap(parent,12);
        var block=parent==body?card(parent):add(parent,col());
        sectionTitle(block,"退/换货","退/换货");gap(block,8);
        for(var item:list(order,"items")){
            var r=add(block,row());flex(r,text(itemTitle(item),13,INK,false));
            JSONObject current=null;
            for(var c:list(order,"claims"))if(sameLine(item,c)){current=c;break;}
            if(current!=null){
                var claim=current;
                add(r,link(claim.optString("stage")+"  〉",()->returnProgress(claim)),74,48,0);
            }
            if(canRequestReturn(order)&&(current==null||current.optString("stage").equals("已拒绝"))){
                add(r,link(current==null?"申请退/换货":"重新申请",()->{
                    oid=order.optString("id");
                    serviceItem=obj("productId",item.optString("productId"),"spec",item.optString("spec"),"name",item.optString("name"),"quantity",item.optInt("quantity"));
                    go("申请售后");
                }),84,48,0);
            }
        }
    }
    void returnProgress(JSONObject claim){
        var details=new StringBuilder(claim.optString("kind")+" · "+claim.optString("stage")+"\n"+claim.optString("reason"));
        if(!claim.optString("note").isEmpty())details.append("\n").append(claim.optString("note"));
        for(var message:list(claim,"messages"))
            if("系统".equals(message.optString("actor")))details.append("\n").append(message.optString("body"));
        new android.app.AlertDialog.Builder(this).setTitle("退/换货进度")
            .setMessage(details).setPositiveButton("关闭",null).show();
    }
    void messagePage(){
        var conversations=inboxConversations();
        int unread=state.optInt("unreadMessages");
        var header=add(root,inset(row(),pad,4));header.setBackgroundColor(WHITE);
        var label=text("",24,INK,true);
        var heading=new android.text.SpannableString(unread==0?"消息":"消息 ("+unread+")");
        if(unread>0)heading.setSpan(new android.text.style.RelativeSizeSpan(.65f),2,heading.length(),0);
        label.setText(heading);label.setSingleLine();
        add(header,label,AUTO,AUTO,0);gap(header,8);
        var actions=flex(header,row());
        if(unread>0){
            var clear=inset(round(row(),TINT,10),8,5);
            add(clear,vectorIcon(R.drawable.inbox_broom,BLUE),16,16,0);gap(clear,4);
            add(clear,inboxLine("清除未读",12,BLUE,true),AUTO,AUTO,0);
            var touch=add(actions,tap(new FrameLayout(this),()->confirm("将所有会话的未读消息标记为已读？",
                ()->clearInboxUnread(inboxConversations()))),AUTO,48,0);
            touch.addView(clear,new FrameLayout.LayoutParams(AUTO,AUTO,Gravity.CENTER));
        }
        add(header,tap(icon("搜索",INK),this::searchInbox),48,48,0).setContentDescription("搜索会话");
        line(root);
        content(false,0);body.setPadding(dp(pad),0,dp(pad),dp(10));

        String query=inboxQuery.toLowerCase(Locale.ROOT);
        if(!query.isEmpty()){
            var filter=add(body,row());
            flex(filter,inboxLine("搜索 · "+inboxQuery,13,MUTED,false));
            add(filter,link("清除搜索",()->filterInbox("")),AUTO,48,0);
            line(body);
        }
        var now=ZonedDateTime.now();
        boolean hasMatches=false;
        for(var conversation:conversations){
            if(!query.isEmpty()&&!matchesInbox(conversation,query))continue;
            if(hasMatches){
                var divider=add(body,col());divider.setPadding(dp(62),0,0,0);line(divider);
            }
            hasMatches=true;
            addInboxRow(conversation,now);
        }
        if(!hasMatches){
            gap(body,60);
            var empty=add(body,col());empty.setGravity(Gravity.CENTER_HORIZONTAL);
            add(empty,round(icon(query.isEmpty()?"消息":"搜索",BLUE),TINT,14),52,52,0);
            gap(empty,12);
            add(empty,center(title(query.isEmpty()?"暂无商家消息":"未找到相关会话")));
            if(query.isEmpty()){
                gap(empty,4);add(empty,link("查看订单",()->go("订单")),AUTO,48,0);
            }
        }
    }
    List<Conversation> inboxConversations(){
        var conversations=new ArrayList<Conversation>();
        for(var o:data("orders"))for(var c:list(o,"claims")){
            var messages=list(c,"messages");
            var latest=messages.isEmpty()?c:messages.get(messages.size()-1);
            String product="";
            for(var item:list(o,"items"))if(sameLine(item,c)){product=item.optString("name");break;}
            conversations.add(new Conversation(o,c,Instant.parse(latest.optString("createdAt")),
                o.optString("store","拾物自营"),product,
                messages.isEmpty()?c.optString("kind")+"申请已提交"+(product.isEmpty()?"":" · "+product):latest.optString("body")));
        }
        conversations.sort(Comparator.comparing(Conversation::updated).reversed());
        return conversations;
    }
    boolean matchesInbox(Conversation item,String query){
        if(item.store().toLowerCase(Locale.ROOT).contains(query)||item.product().toLowerCase(Locale.ROOT).contains(query)||
            item.preview().toLowerCase(Locale.ROOT).contains(query))return true;
        for(var message:list(item.claim(),"messages"))
            if(message.optString("body").toLowerCase(Locale.ROOT).contains(query))return true;
        return false;
    }
    void addInboxRow(Conversation conversation,ZonedDateTime now){
        var claim=conversation.claim();
        var cell=add(body,tap(inset(row(),0,12),()->{
            chatOrderId=conversation.order().optString("id");claimId=claim.optString("id");go("售后沟通");
        }));
        cell.setMinimumHeight(dp(76));
        add(cell,storeAvatar(conversation.order()),50,50,0);
        gap(cell,12);
        var details=flex(cell,col());
        var top=add(details,row());
        flex(top,inboxLine(conversation.store(),17,INK,true));
        gap(top,8);
        var updated=conversation.updated().atZone(now.getZone());
        String format=updated.toLocalDate().equals(now.toLocalDate())?"HH:mm":updated.getYear()==now.getYear()?"MM/dd":"yy/MM/dd";
        add(top,text(updated.format(DateTimeFormatter.ofPattern(format,Locale.ROOT)),11,MUTED,false),AUTO,AUTO,0);
        gap(details,6);
        var bottom=add(details,row());
        flex(bottom,inboxLine(conversation.preview(),14,MUTED,false));
        int unread=claim.optInt("unreadMessages");
        if(unread>0){
            gap(bottom,8);
            var count=unreadBadge(unread);
            count.setMinHeight(dp(19));
            add(bottom,count,AUTO,AUTO,0);
        }
    }
    View storeAvatar(JSONObject order){
        var avatars=state.optJSONObject("storeAvatars");
        String source=avatars==null?"":avatars.optString(order.optString("sellerId"));
        if(!source.isEmpty()){
            var image=picture(source);
            image.setContentDescription("店铺头像");
            return image;
        }
        var tile=round(new FrameLayout(this),TINT,12);
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(vectorIcon(R.drawable.profile_store,BLUE),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));
        return tile;
    }
    TextView inboxLine(String value,int size,int color,boolean strong){
        var line=text(value,size,color,strong);
        line.setSingleLine();line.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return line;
    }
    void searchInbox(){
        var fields=inset(col(),pad,0);
        var term=field(fields,"关键词","店铺、商品或消息",inboxQuery,android.text.InputType.TYPE_CLASS_TEXT,100,null);
        term.setSingleLine(true);term.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        var dialog=new android.app.AlertDialog.Builder(this).setTitle("搜索会话").setView(fields)
            .setNegativeButton("取消",null).setPositiveButton("搜索",(d,w)->filterInbox(value(term))).create();
        term.setOnEditorActionListener((view,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;
            dialog.dismiss();filterInbox(value(term));return true;
        });
        term.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
    }
    void filterInbox(String query){
        inboxQuery=query;inboxY=0;render(false);
    }
    long latestUnreadId(JSONObject claim){
        if(claim.optInt("unreadMessages")<=0)return 0;
        var messages=list(claim,"messages");
        for(int i=messages.size()-1;i>=0;i--){
            var message=messages.get(i);
            if(!"买家".equals(message.optString("actor"))&&!message.has("readAt"))return message.optLong("id");
        }
        return 0;
    }
    void clearInboxUnread(List<Conversation> conversations){
        var receipts=new ArrayList<JSONObject>();
        for(var conversation:conversations){
            var claim=conversation.claim();
            long id=latestUnreadId(claim);
            if(id>0)receipts.add(obj("id",claim.optString("id"),"throughId",id));
        }
        if(!receipts.isEmpty())submitInboxReceipts(receipts.iterator());
    }
    void submitInboxReceipts(Iterator<JSONObject> receipts){
        if(receipts.hasNext())call("message/read",receipts.next(),result->submitInboxReceipts(receipts));
        else call("state",obj(),result->{state=result;render(true);});
    }
    TextView unreadBadge(int unread){
        var count=center(text(unread>99?"99+":Integer.toString(unread),11,WHITE,true));
        count.setMinWidth(dp(19));
        count.setPadding(dp(4),0,dp(4),0);
        count.setContentDescription(unread+" 条未读");
        return round(count,RED,20);
    }
    void applyForm(){
        bar("申请退/换货",false);content(true,16);
        var c=card(body);add(c,title(itemTitle(serviceItem)));gap(c,10);
        add(c,hint("本次申请包含该规格的全部件数。"));gap(c,18);
        var types=add(c,new RadioGroup(this));types.setOrientation(LinearLayout.HORIZONTAL);
        for(String kind:Arrays.asList("退货","换货")){
            var t=new RadioButton(this);t.setId(View.generateViewId());t.setText(kind);t.setTextColor(INK);
            types.addView(t,new RadioGroup.LayoutParams(0,dp(48),1));if(kind.equals("退货"))t.setChecked(true);
        }
        gap(c,12);add(c,title("申请原因"));gap(c,8);
        var reasons=add(c,new RadioGroup(this));
        for(String reason:Arrays.asList("质量问题","商品破损","错发漏发","与描述不符","不需要了","其他")){
            var option=new RadioButton(this);option.setText(reason);option.setTextColor(INK);option.setId(View.generateViewId());
            reasons.addView(option,FULL,dp(42));
        }
        gap(c,10);
        var note=add(c,inset(round(new EditText(this),SOFT,12),12,12));
        note.setHint("补充说明，选择其他时必填（500 字以内）");note.setTextSize(14);note.setMinLines(3);note.setGravity(Gravity.TOP);
        note.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
        feedback=add(c,text("",13,RED,false));
        flex(footer(),button("提交申请",true,()->{
            RadioButton selected=reasons.findViewById(reasons.getCheckedRadioButtonId());
            if(selected==null){toast("请先选择申请原因");return;}
            RadioButton kind=types.findViewById(types.getCheckedRadioButtonId());
            String reason=selected.getText().toString();
            if(invalid(note,reason.equals("其他")&&value(note).isEmpty(),"请填写具体原因"))return;
            call("claim",obj("orderId",oid,"productId",serviceItem.optString("productId"),"spec",serviceItem.optString("spec"),
                "kind",kind.getText().toString(),"reason",reason,"note",value(note)),result->{
                state=result;go("订单详情");toast("申请已提交，可在消息中联系商家");
            });
        }));
    }
    void chatPage(){
        bar("商家会话",false);content(true,16);lastMessages="";lastChatMessageId=0;
        log=add(body,col());feedback=add(body,text("",13,RED,false));
        composer=footer();var input=flex(composer,inset(round(new EditText(this),SOFT,12),12,10));
        input.setHint("给商家留言");input.setTextSize(14);input.setMaxLines(4);input.setTextColor(INK);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
        gap(composer,10);add(composer,button("发送",true,()->{
            String msg=value(input);if(msg.isEmpty()){toast("请填写消息");return;}
            call("message",obj("id",claimId,"body",msg),result->{state=result;input.setText("");feedback.setText("");refreshChat();});
        }),72,46,0);
        refreshChat();
    }
    void refreshChat(){
        var o=find("orders",chatOrderId);
        JSONObject claim=null;
        if(o!=null)for(var c:list(o,"claims"))if(c.optString("id").equals(claimId))claim=c;
        if(claim==null){composer.setVisibility(View.GONE);feedback.setText("申请不可用");return;}
        var messages=list(claim,"messages");
        long unreadId=latestUnreadId(claim);
        if(unreadId>0)markRead(claimId,unreadId);
        var avatars=state.optJSONObject("storeAvatars");
        String shop= o.optString("store");
        String contentVersion=claim.toString()+shop+(avatars==null?"":avatars.optString(o.optString("sellerId")));
        if(lastMessages.equals(contentVersion))return;
        long newest=messages.isEmpty()?0:messages.get(messages.size()-1).optLong("id");
        var chatScroll=scroll;
        int previousScroll=chatScroll.getScrollY();
        boolean followTail=lastMessages.isEmpty()||
            (newest!=lastChatMessageId&&body.getBottom()<=previousScroll+chatScroll.getHeight()+dp(40));
        lastChatMessageId=newest;
        lastMessages=contentVersion;log.removeAllViews();
        var box=card(log);String stage=claim.optString("stage");
        var heading=add(box,row());
        add(heading,storeAvatar(o),44,44,0);gap(heading,10);
        var shopDetails=flex(heading,col());
        add(shopDetails,title(shop));gap(shopDetails,3);
        add(shopDetails,hint(claim.optString("kind")+" · "+stage));
        for(var i:list(o,"items"))if(sameLine(i,claim)){gap(box,8);add(box,text(itemTitle(i),14,INK,true));}
        gap(box,8);add(box,hint(claim.optString("reason")+"  "+claim.optString("note")));gap(box,6);add(box,hint(date(claim)));
        for(var m:messages){
            boolean self="买家".equals(m.optString("actor"));
            gap(log,14);var line=add(log,col());line.setGravity(self?Gravity.END:Gravity.START);
            add(line,hint(m.optString("actor")+" · "+date(m)),AUTO,AUTO,0);gap(line,5);
            var messageRow=add(line,row(),AUTO,AUTO,0);
            messageRow.setGravity(Gravity.BOTTOM);
            if(self){
                add(messageRow,text(m.has("readAt")?"已读":"未读",11,MUTED,false),AUTO,AUTO,0);
                gap(messageRow,7);
            }
            var bubble=add(messageRow,inset(round(text(m.optString("body"),15,self?WHITE:INK,false),self?BLUE:WHITE,14),14,11),AUTO,AUTO,0);
            bubble.setMaxWidth(dp(Math.min(270,getResources().getConfiguration().screenWidthDp-88)));
            bubble.setTextIsSelectable(true);
        }
        boolean closed=stage.equals("已拒绝")||stage.equals("已办结");
        composer.setVisibility(closed?View.GONE:View.VISIBLE);
        if(closed){gap(log,14);add(log,center(hint("本次售后已结束")));}
        chatScroll.post(()->chatScroll.scrollTo(0,followTail?body.getBottom():previousScroll));
    }
}
