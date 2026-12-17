package cn.shiwu.mall;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.io.*;
import java.util.*;

// Approximate points, never administrative boundaries. Source: GeoNames, CC BY 4.0.
final class Places extends View {
    static final class Point {
        final double lat,lon;
        final String name;
        Point(String line){
            String[] v=line.split("\\t");lat=Double.parseDouble(v[0]);lon=Double.parseDouble(v[1]);name=v[2];
        }
    }
    static volatile List<Point> places=Collections.emptyList();
    static synchronized void load(Context context){
        if(!places.isEmpty())return;
        var result=new ArrayList<Point>();
        try(var reader=new BufferedReader(new InputStreamReader(context.getAssets().open("places.tsv"),"UTF-8"))){
            String line;
            while((line=reader.readLine())!=null)result.add(new Point(line));
            places=result;
        }catch(IOException ignored){}
    }
    final GeoMap map;
    final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    Places(GeoMap map){super(map.ui);this.map=map;}
    double distance(Point p){
        return 111*Math.hypot(p.lat-map.lat,(p.lon-map.lon)*Math.cos(Math.toRadians(map.lat)));
    }
    List<Point> matches(String term){
        var results=new ArrayList<Point>();
        for(Point p:places)if(term==null?distance(p)<30:p.name.replace(" ","").contains(term.replace(" ","")))results.add(p);
        results.sort(Comparator.comparingDouble(p->term==null?distance(p):p.name.length()));
        return results.subList(0,Math.min(results.size(),8));
    }
    double kmPerDp(){return map.zoom==4?4.5:.13;}
    @Override protected void onDraw(Canvas c){
        float unit=getResources().getDisplayMetrics().density;
        c.scale(unit,unit);
        float w=getWidth()/unit,h=getHeight()/unit;
        c.drawColor(0xffeaf4f6);
        ink.setColor(0xffd5e8ed);ink.setStrokeWidth(.6f);
        for(int i=-6;i<=6;i++){
            c.drawLine(w/2+i*40,0,w/2+i*40,h,ink);
            c.drawLine(0,h/2+i*40,w,h/2+i*40,ink);
        }
        var used=new ArrayList<RectF>();used.add(new RectF(w/2-14,h/2-28,w/2+14,h/2+8));
        ink.setTextSize(12);
        for(Point p:places){
            float y=h/2+(float)((map.lat-p.lat)*111/kmPerDp());
            if(y<52||y>h-26)continue;
            float x=w/2+(float)((p.lon-map.lon)*111*Math.cos(Math.toRadians(map.lat))/kmPerDp());
            if(x<8||x>w-20)continue;
            String label=p.name.substring(p.name.lastIndexOf(' ')+1);
            if(map.zoom==4&&!label.endsWith("市"))continue;
            RectF area=new RectF(x-7,y-13,x+ink.measureText(label)+13,y+10);
            if(area.right>w)continue;
            boolean hit=false;
            for(RectF r:used)if(RectF.intersects(area,r)){hit=true;break;}
            if(hit)continue;
            used.add(area);ink.setColor(0xff1e958e);c.drawCircle(x,y,3,ink);
            ink.setColor(0xff315c70);c.drawText(label,x+7,y+4,ink);
        }
        ink.setTextSize(10);ink.setColor(0xff406070);c.drawText("离线地名示意 · GeoNames",10,14,ink);
    }
}
