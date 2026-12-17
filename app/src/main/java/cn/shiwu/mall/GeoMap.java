package cn.shiwu.mall;

import com.amap.api.location.*;
import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.location.*;
import android.net.http.HttpResponseCache;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

// One foreground fix at a time. The shop receives only the address the buyer confirms.
final class GeoMap extends FrameLayout implements LocationListener {
    private static final String LOG_TAG = "ShiwuLocation";
    private static final String MAP_LOG_TAG = "ShiwuMap";
    private static final String MAP_CONSENT = "amap_map_privacy_v1";
    final ShoppingUi ui;
    final EditText region,detail;
    final TextView status;
    final LocationManager manager;
    final FrameLayout tiles;
    final Places preview;
    final View credit, pin;
    final TextView enableMap;
    AddressMap onlineMap;
    boolean mapReady;
    final ExecutorService network=Executors.newFixedThreadPool(3);
    int request,frame;
    double lat=34.4,lon=108.9;
    int zoom=4;
    boolean waiting;
    final Runnable timeout=()->{stop();status("定位超时，请到开阔处重试或手填");};
    GeoMap(ShoppingUi ui,EditText region,EditText detail){
        super(ui);this.ui=ui;this.region=region;this.detail=detail;
        manager=ui.getSystemService(LocationManager.class);
        setBackgroundColor(0xffe5edf3);
        preview=new Places(this);addView(preview);
        network.execute(()->{Places.load(ui);preview.postInvalidate();});
        tiles=new FrameLayout(ui);addView(tiles);tiles.setAlpha(0);
        status=ui.round(ui.inset(ui.center(ui.text("地图预览 · 点定位或搜索地点",12,Ui.INK,false)),9,5),0xfaffffff,12);
        var params=new LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL|Gravity.TOP);params.topMargin=ui.dp(19);addView(status,params);
        status.setMaxWidth(ui.dp(222));status.setMaxLines(2);
        credit=ui.round(ui.inset(ui.text("© OpenStreetMap contributors",10,Ui.INK,false),5,3),0xeaffffff,4);
        addView(credit,new LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.LEFT));
        ui.tap(credit,()->{
            try{ui.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://www.openstreetmap.org/copyright")));}
            catch(Exception e){ui.toast("openstreetmap.org/copyright");}
        });
        pin=new View(ui){
            protected void onDraw(Canvas canvas){
                if(zoom==4)return;
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Ui.BLUE);
                float x=getWidth()/2f,y=getHeight()/2f;
                canvas.drawCircle(x,y,ui.dp(9),p);
                Path path=new Path();path.moveTo(x-ui.dp(8),y+ui.dp(4));path.lineTo(x,y+ui.dp(17));path.lineTo(x+ui.dp(8),y+ui.dp(4));path.close();
                canvas.drawPath(path,p);p.setColor(Color.WHITE);canvas.drawCircle(x,y,ui.dp(4),p);
            }
        };
        addView(pin,new LayoutParams(ui.dp(36),ui.dp(36),Gravity.CENTER));pin.setTranslationY(-ui.dp(17));
        var locate=ui.round(ui.link("◎",()->locate(true)),Ui.TINT,20);locate.setTextSize(23);locate.setContentDescription("定位到当前位置");
        var pos=new LayoutParams(ui.dp(40),ui.dp(40),Gravity.BOTTOM|Gravity.RIGHT);pos.rightMargin=pos.bottomMargin=ui.dp(8);addView(locate,pos);
        enableMap=ui.round(ui.inset(ui.link("启用高德地图",()->mapConsent(false)),12,0),Ui.TINT,14);
        var mapButtonPosition=new LayoutParams(-2,ui.dp(38),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        mapButtonPosition.bottomMargin=ui.dp(8);
        addView(enableMap,mapButtonPosition);
        enableMap.setVisibility(BuildConfig.HAS_AMAP?VISIBLE:GONE);
        tiles.setOnTouchListener((view,event)->{
            if(event.getActionMasked()==MotionEvent.ACTION_UP&&zoom>4&&preview.getVisibility()!=VISIBLE){
                double n=1<<zoom;
                double y=project(lat)+(event.getY()-getHeight()/2d)/ui.dp(224)/n;
                double x=lon+(event.getX()-getWidth()/2d)*360/ui.dp(224)/n;
                stop();reverse(Math.toDegrees(Math.atan(Math.sinh(Math.PI*(1-2*y)))),x);
            }
            return true;
        });
        post(()->{
            if(BuildConfig.HAS_AMAP&&mapConsentSaved())openOnlineMap();
            drawMap();
        });
    }
    void status(String text){status.setText(text);}
    boolean allowed(String p){return ui.checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    AMapLocationClient amap;
    boolean choseAmap;
    void locate(boolean ask){
        if(ask&&BuildConfig.HAS_AMAP){
            if(!mapConsentSaved()){mapConsent(true);return;}
            choseAmap=true;
            openOnlineMap();
        }
        begin(ask);
    }
    boolean mapConsentSaved(){
        return ui.getPreferences(android.content.Context.MODE_PRIVATE).getBoolean(MAP_CONSENT,false);
    }
    void mapConsent(boolean locate){
        if(mapConsentSaved()){openOnlineMap();return;}
        new android.app.AlertDialog.Builder(ui).setTitle("使用高德地图和定位")
            .setMessage("高德地图 SDK 使用网络与设备信息加载地图。点击定位并授予系统权限后，高德定位 SDK 使用位置、Wi-Fi 和基站信息查询附近地址。可查看高德隐私政策，也可手动填写。")
            .setPositiveButton(locate?"同意并定位":"同意并启用",(d,i)->{
                ui.getPreferences(android.content.Context.MODE_PRIVATE).edit().putBoolean(MAP_CONSENT,true).apply();
                openOnlineMap();
                if(locate){choseAmap=true;begin(true);}
            })
            .setNegativeButton(locate?"仅用系统":"暂不启用",(d,i)->{if(locate){choseAmap=false;begin(true);}})
            .setNeutralButton("高德隐私政策",(d,i)->{
                try{ui.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://lbs.amap.com/pages/privacy/")));}
                catch(Exception e){ui.toast("请访问 lbs.amap.com/pages/privacy/");}
            }).show();
    }
    void openOnlineMap(){
        if(!isAttachedToWindow()||onlineMap!=null)return;
        try{
            var renderer=new AddressMap(ui);
            onlineMap=renderer;
            renderer.view.setAlpha(0f);
            addView(renderer.view,2,new LayoutParams(-1,-1));
            renderer.listen(()->post(()->{
                if(onlineMap!=renderer||!isAttachedToWindow())return;
                mapReady=true;
                frame++;
                renderer.view.setAlpha(1f);
                preview.setVisibility(GONE);
                tiles.setVisibility(GONE);
                credit.setVisibility(GONE);
                pin.setVisibility(GONE);
                enableMap.setVisibility(GONE);
                if(request==0)status("高德地图 · 点击选点或定位");
                Log.i(MAP_LOG_TAG,"provider=amap result=loaded");
            }),point->{
                if(!mapReady||onlineMap!=renderer)return;
                var gps=renderer.toWgs84(point);
                stop();
                reverse(gps.latitude,gps.longitude);
            });
            renderer.move(lat,lon,zoom);
            renderer.resume();
            enableMap.setText("高德地图加载中…");
            postDelayed(()->{
                if(onlineMap==renderer&&!mapReady){
                    Log.w(MAP_LOG_TAG,"provider=amap result=timeout");
                    closeOnlineMap();
                    enableMap.setText("重试高德地图");
                }
            },18000);
        }catch(RuntimeException|LinkageError e){
            closeOnlineMap();
            enableMap.setText("重试高德地图");
            Log.w(MAP_LOG_TAG,"provider=amap result=unavailable type="+e.getClass().getSimpleName());
        }
    }
    void resumeMap(){if(onlineMap!=null)onlineMap.resume();}
    void pauseMap(){if(onlineMap!=null)onlineMap.pause();}
    void closeOnlineMap(){
        if(onlineMap==null)return;
        var renderer=onlineMap;
        onlineMap=null;
        mapReady=false;
        renderer.destroy();
    }
    void releaseAmap(){
        if(amap!=null){var client=amap;amap=null;client.stopLocation();client.onDestroy();}
    }
    void startAmap(){
        int ticket=request;
        status("高德正在定位…");
        try{
            var context=ui.getApplicationContext();
            AMapLocationClient.updatePrivacyShow(context,true,true);
            AMapLocationClient.updatePrivacyAgree(context,true);
            amap=new AMapLocationClient(context);
            var options=new AMapLocationClientOption();
            options.setLocationMode(AMapLocationClientOption.AMapLocationMode.Hight_Accuracy);
            options.setNeedAddress(true);options.setOnceLocation(true);
            options.setOffset(false);options.setHttpTimeOut(10000);
            amap.setLocationOption(options);
            amap.setLocationListener(loc->post(()->{
                if(request!=ticket||amap==null)return;
                stop();
                if(loc==null||loc.getErrorCode()!=0){
                    Log.w(LOG_TAG, "provider=amap result=error code=" + (loc==null?"no_result":loc.getErrorCode()));
                    ui.toast("高德定位暂不可用，已切换系统定位");systemFix();return;
                }
                boolean hasAddress = !android.text.TextUtils.isEmpty(loc.getAddress());
                Log.i(LOG_TAG, "provider=amap result=success address=" + hasAddress);
                lat=loc.getLatitude();lon=loc.getLongitude();
                if(onlineMap!=null&&"GCJ02".equalsIgnoreCase(loc.getCoordType())){
                    var gps=onlineMap.toWgs84(new com.amap.api.maps.model.LatLng(lat,lon));
                    lat=gps.latitude;lon=gps.longitude;
                }
                zoom=16;drawMap();
                if(!hasAddress){lookup(null);return;}
                Address a=new Address(Locale.CHINA);
                a.setAdminArea(loc.getProvince());a.setLocality(loc.getCity());a.setSubLocality(loc.getDistrict());
                a.setAddressLine(0,loc.getAddress());offer(a);
            }));
            amap.startLocation();
            postDelayed(()->{
                if(ticket!=request||amap==null)return;
                Log.w(LOG_TAG, "provider=amap result=timeout");
                stop();systemFix();
            },15000);
        }catch(Exception e){
            Log.w(LOG_TAG, "provider=amap result=unavailable type=" + e.getClass().getSimpleName());
            stop();systemFix();
        }
    }
    void begin(boolean ask){
        stop();
        String coarse=Manifest.permission.ACCESS_COARSE_LOCATION,fine=Manifest.permission.ACCESS_FINE_LOCATION;
        if(!allowed(coarse)&&!allowed(fine)){
            if(ask)ui.requestPermissions(new String[]{coarse,fine},78);
            else status("未授权定位，可搜索或手填");
            return;
        }
        if(choseAmap&&BuildConfig.HAS_AMAP){startAmap();return;}
        systemFix();
    }
    void systemFix(){
        String fine=Manifest.permission.ACCESS_FINE_LOCATION;
        for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER,"fused"}){
            try{
                if(!manager.isProviderEnabled(provider))continue;
                if(provider.equals("gps")&&!allowed(fine))continue;
                manager.requestLocationUpdates(provider,0,0,this,Looper.getMainLooper());waiting=true;
            }catch(SecurityException|IllegalArgumentException ignored){}
        }
        if(waiting){status("正在获取当前位置…");postDelayed(timeout,20000);}
        else status("请开启系统定位，或手动填写");
    }
    void stop(){
        request++;removeCallbacks(timeout);releaseAmap();
        if(waiting){manager.removeUpdates(this);waiting=false;}
    }
    public void onLocationChanged(Location l){
        if(!waiting)return;
        Log.i(LOG_TAG, "provider=system result=success");
        stop();reverse(l.getLatitude(),l.getLongitude());
    }
    public void onProviderDisabled(String p){}
    public void onProviderEnabled(String p){}
    public void onStatusChanged(String p,int state,Bundle b){}
    String coordinates(){return String.format(Locale.US,"%.5f, %.5f",lat,lon);}
    void reverse(double y,double x){
        lat=y;lon=x;zoom=16;drawMap();lookup(null);
    }
    void search(String term){
        if(term.isEmpty()){status("请先输入城市与地点");return;}
        stop();
        if(term.matches("-?[0-9.]+[,， ]+[-0-9.]+")){
            try{
                String[] pair=term.split("[,， ]+");double y=Double.parseDouble(pair[0]),x=Double.parseDouble(pair[1]);
                if(Math.abs(y)<=85&&Math.abs(x)<=180){reverse(y,x);return;}
            }catch(NumberFormatException ignored){}
        }
        lookup(term);
    }
    void lookup(String term){
        int ticket=++request;double y=lat,x=lon;
        String fallback=term==null?coordinates()+" · 请核对并手填":"未找到地点，请手填或输入纬度,经度";
        if(!Geocoder.isPresent()){offline(term,ticket,fallback);return;}
        postDelayed(()->offline(term,ticket,fallback),6500);
        status(term==null?"正在解析 "+coordinates():"正在搜索…");
        network.execute(()->{
            try{
                Geocoder coder=new Geocoder(ui,Locale.SIMPLIFIED_CHINESE);
                var hits=term==null?coder.getFromLocation(y,x,1):coder.getFromLocationName(term,5);
                if(hits!=null&&!hits.isEmpty()){
                    post(()->{
                        if(!isAttachedToWindow()||ticket!=request)return;
                        int menu=++request;
                        if(term==null){offer(hits.get(0));return;}
                        String[] names=new String[hits.size()];
                        for(int i=0;i<names.length;i++)names[i]=hits.get(i).getAddressLine(0);
                        new android.app.AlertDialog.Builder(ui).setTitle("选择地点").setItems(names,(d,i)->{
                            if(menu!=request)return;
                            var a=hits.get(i);
                            if(a.hasLatitude()&&a.hasLongitude()){lat=a.getLatitude();lon=a.getLongitude();zoom=16;drawMap();}
                            offer(a);
                        }).setNegativeButton("取消",null).show();
                    });return;
                }
            }catch(Exception ignored){}
            post(()->offline(term,ticket,fallback));
        });
    }
    void offline(String term,int ticket,String fallback){
        if(request!=ticket||!isAttachedToWindow())return;
        int menu=++request;
        status(fallback);
        var points=preview.matches(term);
        if(points.isEmpty())return;
        String[] options=new String[points.size()];
        for(int i=0;i<points.size();i++){
            var p=points.get(i);
            options[i]=p.name+(term==null?String.format(Locale.CHINA," · 距参考点 %.1f km",preview.distance(p)):"");
        }
        status(term==null?coordinates()+" · 请核对附近地区":"离线搜索 · 请选择地区");
        new android.app.AlertDialog.Builder(ui).setTitle(term==null?"附近地区（仅供参考）":"离线地名")
            .setItems(options,(d,i)->{
                if(menu!=request)return;
                var point=points.get(i);
                if(term!=null){lat=point.lat;lon=point.lon;zoom=16;drawMap();}
                region.setText(point.name);status("请核对地区并补充街道和门牌号");
            }).setNegativeButton("手动填写",null).show();
    }
    void offer(Address a){
        var parts=new LinkedHashSet<String>();
        for(String s:new String[]{a.getAdminArea(),a.getLocality(),a.getSubLocality()})if(s!=null&&!s.isEmpty())parts.add(s);
        String province=String.join("",parts),line=a.getAddressLine(0);
        if(line==null)line="";
        if(a.getCountryName()!=null&&line.startsWith(a.getCountryName()))line=line.substring(a.getCountryName().length());
        for(String s:parts)if(line.startsWith(s))line=line.substring(s.length());
        String street=line.trim();status(coordinates()+" · 请核对");
        if(province.isEmpty()&&street.isEmpty())return;
        new android.app.AlertDialog.Builder(ui).setTitle("使用此地址？").setMessage(province+" "+street+"\n请核对并补充门牌号。")
            .setPositiveButton("填入",(d,w)->{if(!province.isEmpty())region.setText(province);if(!street.isEmpty())detail.setText(street);})
            .setNegativeButton("取消",null).show();
    }
    double project(double lat){
        double r=Math.toRadians(Math.max(-85,Math.min(85,lat)));
        return (1-Math.log(Math.tan(r)+1/Math.cos(r))/Math.PI)/2;
    }
    void drawMap(){
        if(!isAttachedToWindow()||getWidth()==0)return;
        if(onlineMap!=null)onlineMap.move(lat,lon,zoom);
        if(mapReady)return;
        int id=++frame,n=1<<zoom,size=ui.dp(224);
        tiles.removeAllViews();pin.invalidate();
        tiles.setAlpha(0);preview.setVisibility(VISIBLE);preview.invalidate();
        int[] loaded={0};
        double left=(lon+180)/360*n-getWidth()/(2d*size),top=project(lat)*n-getHeight()/(2d*size);
        for(int x=(int)Math.floor(left);x<left+getWidth()/(double)size;x++)
            for(int y=(int)Math.floor(top);y<top+getHeight()/(double)size;y++){
                if(y<0||y>=n)continue;
                var tile=new ImageView(ui);tile.setScaleType(ImageView.ScaleType.FIT_XY);
                var params=new LayoutParams(size,size);params.leftMargin=(int)Math.round((x-left)*size);params.topMargin=(int)Math.round((y-top)*size);
                tiles.addView(tile,params);
                String path="https://tile.openstreetmap.org/"+zoom+"/"+Math.floorMod(x,n)+"/"+y+".png";
                network.execute(()->{
                    try{
                        synchronized(GeoMap.class){
                            if(HttpResponseCache.getInstalled()==null)HttpResponseCache.install(new File(ui.getCacheDir(),"map"),24L*1024*1024);
                        }
                        var c=(HttpURLConnection)new URL(path).openConnection();
                        c.setRequestProperty("User-Agent","ShiwuMall/1.5 (Android; cn.shiwu.mall)");
                        c.setConnectTimeout(5000);c.setReadTimeout(6500);
                        try(var stream=c.getInputStream()){
                            Bitmap image=BitmapFactory.decodeStream(stream);
                            post(()->{if(id==frame&&image!=null){
                                tile.setImageBitmap(image);
                                if(++loaded[0]==tiles.getChildCount()){preview.setVisibility(GONE);tiles.setAlpha(1);}
                            }});
                        }finally{c.disconnect();}
                    }catch(Exception unavailable){
                        post(()->{if(id==frame&&zoom==4&&!waiting&&request==0)status("底图加载失败，仍可定位或手填");});
                    }
                });
            }
    }
    @Override protected void onDetachedFromWindow(){
        stop();closeOnlineMap();frame++;network.shutdownNow();super.onDetachedFromWindow();
    }
}
