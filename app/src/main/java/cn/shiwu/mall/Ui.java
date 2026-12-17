package cn.shiwu.mall;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.text.*;
import java.util.Locale;
import java.util.function.*;

abstract class Ui extends Activity {
    // BoardUI light theme, PillTab, Chip and stat tiles. See assets/BoardUI-LICENSE.txt.
    static final int BLUE=0xff245acb,INK=0xff1c2538,MUTED=0xff596579,SOFT=0xfff5f6f9,
        GREEN=0xff06755e,LINE=0xffe5e9f0,WHITE=Color.WHITE,RED=0xffb52e43,TINT=0xffeaf1ff;
    static final int FULL=-1,AUTO=-2;
    int pad;
    Typeface regular,bold;
    LinearLayout root,body;
    ScrollView scroll;
    ProgressBar progress;
    FrameLayout window;
    int dp(float v){return Math.round(getResources().getDisplayMetrics().density*v);}
    int size(int n){return n<0?n:dp(n);}
    static String money(long n){return String.format(Locale.CHINA,"¥%d.%02d",n/100,n%100);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        pad=getResources().getConfiguration().screenWidthDp<370?14:18;
        regular=Typeface.createFromAsset(getAssets(),"dm-sans.ttf");
        bold=Typeface.create(regular,Typeface.BOLD);
        window=new FrameLayout(this);
        root=col();window.addView(root);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        window.addView(progress,new FrameLayout.LayoutParams(FULL,dp(4)));
        if(Build.VERSION.SDK_INT>=35)window.setOnApplyWindowInsetsListener((v,i)->{
            Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(b.left,b.top,b.right,b.bottom);return WindowInsets.CONSUMED;
        });
        setContentView(window);
    }
    LinearLayout col(){var l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){var l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    <T extends View>T add(LinearLayout p,T v,int w,int h,float weight){
        p.addView(v,new LinearLayout.LayoutParams(size(w),size(h),weight));return v;
    }
    <T extends View>T add(LinearLayout p,T v){return add(p,v,FULL,AUTO,0);}
    <T extends View>T flex(LinearLayout p,T v){return add(p,v,0,AUTO,1);}
    void gap(LinearLayout p,int n){add(p,new View(this),n,n,0);}
    void line(LinearLayout p){add(p,new View(this),FULL,1,0).setBackgroundColor(LINE);}
    <T extends View>T inset(T v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));return v;}
    GradientDrawable shape(int color,int radius,int stroke){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));
        if(stroke!=0)g.setStroke(dp(1),stroke);return g;
    }
    GradientDrawable gradient(int top,int bottom,int radius){
        var fill=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});
        fill.setCornerRadius(dp(radius));return fill;
    }
    GradientDrawable accent(int radius){return gradient(0xff427eff,0xff295fe0,radius);}
    <T extends View>T panel(T v){
        v.setBackground(shape(WHITE,16,LINE));v.setClipToOutline(true);
        v.setElevation(dp(.6f));return v;
    }
    TextView badge(String message,int color,int surface){
        return inset(round(center(text(message,12,color,true)),surface,24),10,5);
    }
    TextView pill(String label,boolean active,Runnable action){
        var t=inset(center(text(label,13,active?BLUE:MUTED,active)),12,0);
        t.setSelected(active);
        return tap(round(t,active?TINT:WHITE,24),action);
    }
    void sectionTitle(LinearLayout parent,String glyph,String label){
        var header=add(parent,row());add(header,icon(glyph,BLUE),24,28,0);gap(header,8);
        flex(header,title(label));
    }
    <T extends View>T round(T v,int color,int radius){
        v.setBackground(shape(color,radius,0));v.setClipToOutline(true);return v;
    }
    TextView text(String label,int sp,int color,boolean strong){
        var t=new TextView(this);t.setText(label);t.setTextSize(sp);t.setTextColor(color);
        t.setTypeface(strong?bold:regular);t.setIncludeFontPadding(false);t.setGravity(Gravity.CENTER_VERTICAL);
        t.setLineSpacing(dp(2),1.04f);return t;
    }
    TextView center(TextView t){t.setGravity(Gravity.CENTER);return t;}
    TextView title(String label){return text(label,17,INK,true);}
    TextView hint(String label){return text(label,13,MUTED,false);}
    <T extends View>T tap(T v,Runnable action){
        v.setFocusable(true);v.setOnClickListener(x->action.run());
        v.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x193569e8),null,shape(WHITE,8,0)));
        return v;
    }
    TextView button(String label,boolean primary,Runnable action){
        var t=center(text(label,14,primary?WHITE:INK,true));
        var background=new StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled},shape(primary?0xff7b9bdb:SOFT,14,LINE));
        background.addState(new int[]{android.R.attr.state_focused},shape(primary?BLUE:WHITE,14,primary?INK:BLUE));
        background.addState(new int[]{},shape(primary?BLUE:WHITE,14,primary?0:LINE));
        t.setBackground(background);t.setMinHeight(dp(48));
        t.setClipToOutline(true);
        inset(t,12,6);tap(t,action);
        t.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(primary?0x28ffffff:0x193569e8),null,shape(WHITE,14,0)));
        return t;
    }
    TextView link(String label,Runnable action){
        var v=center(text(label,13,BLUE,true));v.setMinHeight(dp(44));return tap(v,action);
    }
    LinearLayout card(LinearLayout p){
        return add(p,inset(panel(col()),16,16));
    }
    void content(boolean soft,int margin){
        scroll=add(root,new ScrollView(this),FULL,0,1);
        scroll.setBackgroundColor(soft?SOFT:WHITE);scroll.setVerticalScrollBarEnabled(false);
        body=inset(col(),margin,14);scroll.addView(body);
    }
    LinearLayout footer(){line(root);return add(root,inset(row(),pad,10));}
    void confirm(String msg,Runnable ok){
        new AlertDialog.Builder(this).setMessage(msg).setNegativeButton("取消",null)
            .setPositiveButton("确认",(d,w)->ok.run()).show();
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    void hideKeyboard(){getSystemService(InputMethodManager.class).hideSoftInputFromWindow(window.getWindowToken(),0);}
    ImageView vectorIcon(int image,int color){
        var view=new ImageView(this);
        view.setImageResource(image);view.setColorFilter(color);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
    ImageView picture(String key){
        ImageView i=round(new ImageView(this),SOFT,12);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if(key.startsWith("data:")){
            byte[] bytes=android.util.Base64.decode(key.substring(key.indexOf(',')+1),android.util.Base64.DEFAULT);
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            opts.inSampleSize=Math.max(1,Math.max(opts.outWidth,opts.outHeight)/960);opts.inJustDecodeBounds=false;
            i.setImageBitmap(BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts));
        }else i.setImageResource(getResources().getIdentifier(key,"drawable",getPackageName()));
        return i;
    }
    View icon(String kind,int color){
        var v=new View(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                float unit=dp(22)/24f;
                c.translate(getWidth()/2f-dp(11),getHeight()/2f-dp(11));c.scale(unit,unit);
                p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);
                p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
                Path path=new Path();
                switch(kind){
                    case "消息":
                        path.moveTo(4,4);path.lineTo(20,4);path.quadTo(22,4,22,6);path.lineTo(22,16);
                        path.quadTo(22,18,20,18);path.lineTo(10,18);path.lineTo(5,22);path.lineTo(5,18);
                        path.quadTo(2,18,2,16);path.lineTo(2,6);path.quadTo(2,4,4,4);path.close();
                        c.drawLine(7,10,17,10,p);c.drawLine(7,14,13,14,p);break;
                    case "退/换货":
                        c.drawArc(4,4,20,20,205,285,false,p);
                        path.moveTo(2,7);path.lineTo(4,12);path.lineTo(8,9);break;
                    case "分析":
                        path.moveTo(3,3);path.lineTo(3,21);path.lineTo(21,21);
                        c.drawLine(8,15,8,11,p);c.drawLine(13,15,13,6,p);c.drawLine(18,15,18,9,p);break;
                    case "包裹":case "已提交":
                        path.moveTo(3,7);path.lineTo(12,2);path.lineTo(21,7);path.lineTo(21,17);
                        path.lineTo(12,22);path.lineTo(3,17);path.close();path.moveTo(3,7);
                        path.lineTo(12,12);path.lineTo(21,7);c.drawLine(12,12,12,22,p);c.drawLine(8,4,17,9,p);break;
                    case "已发货":
                        c.drawRect(2,5,15,16,p);path.moveTo(15,9);path.lineTo(19,9);path.lineTo(22,13);
                        path.lineTo(22,16);path.lineTo(15,16);c.drawCircle(6,18,2,p);c.drawCircle(18,18,2,p);break;
                    case "已完成":case "已取消":
                        c.drawCircle(12,12,9,p);
                        if(kind.equals("已完成")){path.moveTo(8,12);path.lineTo(11,15);path.lineTo(16,9);}
                        else{c.drawLine(9,9,15,15,p);c.drawLine(9,15,15,9,p);}break;
                    case "前往":
                        path.moveTo(9,6);path.lineTo(15,12);path.lineTo(9,18);break;
                    case "地址":
                        c.drawCircle(12,9,3,p);path.moveTo(12,22);path.cubicTo(-14,-4,38,-4,12,22);break;
                    case "客服":
                        c.drawArc(3,3,21,21,180,180,false,p);c.drawRoundRect(2,11,6,18,2,2,p);
                        c.drawRoundRect(18,11,22,18,2,2,p);path.moveTo(20,18);path.lineTo(17,21);path.lineTo(12,21);break;
                    case "搜索":
                        c.drawCircle(10,10,7,p);c.drawLine(15,15,21,21,p);break;
                    case "商城":
                        path.moveTo(2,11);path.lineTo(12,2);path.lineTo(22,11);path.moveTo(5,9);
                        path.lineTo(5,21);path.lineTo(10,21);path.lineTo(10,15);path.lineTo(14,15);
                        path.lineTo(14,21);path.lineTo(19,21);path.lineTo(19,9);break;
                    case "我的":
                        c.drawCircle(12,7,4,p);c.drawArc(3,14,21,28,180,180,false,p);c.drawLine(3,21,21,21,p);break;
                    case "返回":
                        path.moveTo(10,5);path.lineTo(3,12);path.lineTo(10,19);path.moveTo(3,12);path.lineTo(21,12);break;
                    case "订单":
                        c.drawRoundRect(4,3,20,21,2,2,p);c.drawLine(8,9,16,9,p);c.drawLine(8,14,14,14,p);break;
                    default:
                        c.drawRoundRect(3,7,21,21,2,2,p);c.drawArc(8,2,16,12,180,180,false,p);
                }
                c.drawPath(path,p);
            }
        };
        v.setContentDescription(kind);return v;
    }
    LinearLayout stepper(int n,IntConsumer update){
        var group=round(row(),SOFT,9);
        add(group,link("−",()->change(n-1,update)),44,44,0);
        var count=center(text(""+n,14,INK,true));
        add(group,tap(count,()->{
            var input=new EditText(this);input.setInputType(InputType.TYPE_CLASS_NUMBER);
            input.setText(""+n);input.selectAll();
            var dialog=new AlertDialog.Builder(this).setTitle("购买数量（1–99）").setView(input)
                .setNegativeButton("取消",null).setPositiveButton("确定",null).show();
            dialog.getButton(-1).setOnClickListener(v->{
                String value=input.getText().toString();
                if(!value.matches("[1-9][0-9]?")){input.setError("请输入 1 至 99 的整数");return;}
                dialog.dismiss();update.accept(Integer.parseInt(value));
            });
        }),36,44,0);
        add(group,link("＋",()->change(n+1,update)),44,44,0);
        return group;
    }
    void change(int n,IntConsumer update){if(n<1||n>99)toast("数量范围为 1 至 99");else update.accept(n);}
    EditText field(LinearLayout p,String label,String placeholder,String value,int type,int max,Consumer<String> watcher){
        return field(p,label,placeholder,value,type,max,watcher,null);
    }
    EditText field(LinearLayout p,String label,String placeholder,String value,int type,int max,Consumer<String> watcher,Runnable authPose){
        gap(p,18);var caption=add(p,text(authPose==null?label+" *":label,authPose==null?13:14,INK,true));gap(p,8);
        var wrap=add(p,round(row(),WHITE,10));
        wrap.setBackground(shape(WHITE,10,0xffd5dce8));
        EditText e=flex(wrap,new EditText(this));e.setBackground(null);e.setHint(placeholder);
        e.setTextColor(INK);e.setHintTextColor(MUTED);e.setTextSize(14);e.setMinHeight(dp(50));
        e.setInputType(type);e.setTypeface(regular);e.setText(value);inset(e,13,12);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        e.setId(View.generateViewId());caption.setLabelFor(e.getId());e.setSaveEnabled(false);
        if(authPose!=null){
            // setSingleLine replaces the password transformation. Only apply it to the username.
            if(type!=129)e.setSingleLine(true);
            e.setTextSize(15);
        }
        e.setOnFocusChangeListener((v,focused)->{
            wrap.setBackground(shape(WHITE,10,focused?BLUE:0xffd5dce8));
            if(authPose!=null)authPose.run();
        });
        if(type==129){
            e.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
            var show=add(wrap,link("显示",()->{}),54,48,0);
            show.setContentDescription("显示"+label);
            show.setOnClickListener(v->{
                boolean visible=e.getTransformationMethod()==null;
                int cursor=e.getSelectionStart();
                e.setTransformationMethod(visible?android.text.method.PasswordTransformationMethod.getInstance():null);
                show.setText(visible?"显示":"隐藏");e.setSelection(cursor<0?e.length():cursor);
                show.setContentDescription(show.getText()+label);
                if(authPose!=null)authPose.run();
            });
        }
        e.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){e.setError(null);if(watcher!=null)watcher.accept(s.toString());}
        });
        return e;
    }
    boolean invalid(EditText e,boolean fail,String why){
        if(fail){e.requestFocus();e.setError(why);}return fail;
    }
}
