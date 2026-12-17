package cn.shiwu.mall;

import org.json.*;
import android.webkit.CookieManager;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Api {
    static final class AccessRequired extends IOException {}

    static JSONObject obj(Object... kv){
        JSONObject b=new JSONObject();
        try {for(int i=0;i<kv.length;i+=2)b.put((String)kv[i],kv[i+1]);}
        catch(JSONException e){throw new IllegalArgumentException(e);}
        return b;
    }

    static List<JSONObject> list(JSONObject data,String name){
        List<JSONObject> out=new ArrayList<>();
        JSONArray array=data.optJSONArray(name);
        if(array!=null)for(int i=0;i<array.length();i++)out.add(array.optJSONObject(i));
        return out;
    }

    static JSONObject parse(String json){
        try{return new JSONObject(json);}catch(JSONException e){return new JSONObject();}
    }

    static JSONObject send(String path,String token,JSONObject body) throws Exception {
        String url=BuildConfig.API+path;
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try {
            if(BuildConfig.PUBLIC_ACCESS){
                c.setInstanceFollowRedirects(false);
                String cookies=CookieManager.getInstance().getCookie(url);
                if(cookies!=null)c.setRequestProperty("Cookie",cookies);
            }
            c.setConnectTimeout(4500);
            c.setReadTimeout(10000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");
            if(!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
            try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}
            int code=c.getResponseCode();
            if(BuildConfig.PUBLIC_ACCESS && code==403 && !path.equals("access"))throw new AccessRequired();
            InputStream stream=code==200?c.getInputStream():c.getErrorStream();
            if(stream==null)throw new IOException();
            try(BufferedReader in=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){
                StringBuilder data=new StringBuilder();
                for(String s;(s=in.readLine())!=null;)data.append(s);
                JSONObject response=new JSONObject(data.toString());
                if(code==401)throw new SecurityException(response.optString("error"));
                if(code==400 || (path.equals("access") && (code==403 || code==429)))
                    throw new IllegalArgumentException(response.optString("error"));
                if(code!=200)throw new IOException();
                if(BuildConfig.PUBLIC_ACCESS && path.equals("access")){
                    var cookies=CookieManager.getInstance();
                    String cookie=c.getHeaderField("Set-Cookie");
                    if(cookie==null)throw new IOException();
                    cookies.setCookie(url,cookie);
                    cookies.flush();
                }
                return response;
            }
        } finally {c.disconnect();}
    }
}
