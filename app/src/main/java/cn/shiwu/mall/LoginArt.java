package cn.shiwu.mall;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.view.View;

// Shopping-themed adaptation of CareerCompass. See assets/CareerCompass-LICENSE.txt.
final class LoginArt extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int cell;
    private static final int INK = 0xff19253b;
    private float pose, blink;
    private ValueAnimator motion, blinking;

    LoginArt(Ui ui) {
        super(ui);
        cell = ui.dp(26);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void respond(boolean focused, boolean revealed) {
        if (motion != null) motion.cancel();
        float target = revealed ? -1f : focused ? 1f : 0f;
        motion = ValueAnimator.ofFloat(pose, target);
        motion.setDuration(320);
        motion.addUpdateListener(a -> { pose = (float)a.getAnimatedValue(); invalidate(); });
        motion.start();
    }

    private final Runnable wink = new Runnable() {
        public void run() {
            if (!isShown() || getWindowVisibility()!=VISIBLE || !ValueAnimator.areAnimatorsEnabled()) return;
            blinking = ValueAnimator.ofFloat(0,1,0);
            blinking.setDuration(260);
            blinking.addUpdateListener(a -> { blink = (float)a.getAnimatedValue(); invalidate(); });
            blinking.start();
            postDelayed(this,4600);
        }
    };
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        removeCallbacks(wink);
        if (visibility==VISIBLE) postDelayed(wink,3500);
    }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(wink);
        if (motion!=null) motion.cancel();
        if (blinking!=null) blinking.cancel();
        super.onDetachedFromWindow();
    }

    private void eyes(Canvas c,float x,float y,boolean light) {
        float lean=Math.max(0,pose), away=Math.max(0,-pose);
        x+=7-20*away-7*lean;
        y+=9*pose;
        for(int i=0;i<2;i++,x+=44) {
            paint.setColor(INK);
            if (away>.6f || blink>.65f) {
                c.drawRoundRect(x-10,y-2,x+10,y+2,2,2,paint);
            } else {
                if(light) {
                    paint.setColor(Color.WHITE);
                    c.drawCircle(x,y,12,paint);
                    paint.setColor(INK);
                }
                c.drawCircle(x+3*(1-lean),y+4*lean,6,paint);
            }
        }
    }
    private void star(Canvas c,int x,int y,float r,int color) {
        paint.setColor(color);
        path.reset();path.moveTo(x,y-r);path.quadTo(x,y,x+r*.8f,y);path.quadTo(x,y,x,y+r);
        path.quadTo(x,y,x-r*.8f,y);path.quadTo(x,y,x,y-r);
        c.drawPath(path,paint);
    }

    @Override protected void onDraw(Canvas c) {
        paint.setColor(0x60ffffff);paint.setStrokeWidth(1);
        for(int x=0;x<getWidth();x+=cell)c.drawLine(x,0,x,getHeight(),paint);
        for(int y=0;y<getHeight();y+=cell)c.drawLine(0,y,getWidth(),y,paint);
        float scale=Math.min(getWidth()/550f,(getHeight()-cell*1.36f)/420f);
        c.translate((getWidth()-scale*540)/2,getHeight()-420*scale);
        c.scale(scale,scale);
        star(c,57,152,26,0xff6486f7);star(c,434,95,34,0xffff985c);
        paint.setColor(0xff7695f5);c.drawCircle(478,57,7,paint);
        paint.setColor(0x222949ae);c.drawOval(12,376,528,404,paint);
        c.save();
        c.translate(0,390); c.skew(-.13f*pose,0); c.scale(1,1+.06f*Math.max(pose,0)); c.translate(0,-390);
        paint.setColor(0xff6652f5);c.drawRoundRect(111,44,288,390,14,14,paint);
        paint.setColor(0xffadacff);
        path.reset();path.moveTo(133,44);path.lineTo(167,44);path.lineTo(167,90);
        path.lineTo(150,79);path.lineTo(133,90);path.close();c.drawPath(path,paint);
        eyes(c,192,118,true);c.restore();
        c.save();
        c.translate(0,390);c.skew(-.07f*pose,0);c.translate(0,-390);
        paint.setColor(0xff222c43);c.drawRoundRect(277,130,396,390,12,12,paint);
        eyes(c,313,176,true);c.restore();
        paint.setColor(0xffff9660);
        c.drawArc(42,213,274,445,180,180,true,paint);c.drawRect(42,328,274,390,paint);
        eyes(c,146,295,false);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(5);
        path.reset();path.moveTo(155,326);path.quadTo(169,342,183,326);c.drawPath(path,paint);
        paint.setColor(0xffedab30);paint.setStrokeWidth(12);
        path.reset();path.moveTo(385,253);path.lineTo(385,232);path.arcTo(385,194,461,270,180,180,false);
        path.lineTo(461,253);c.drawPath(path,paint);
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xffffda53);
        path.reset();path.moveTo(344,390);path.lineTo(353,255);path.quadTo(354,245,363,245);
        path.lineTo(483,245);path.quadTo(492,245,493,255);path.lineTo(502,390);path.close();c.drawPath(path,paint);
        eyes(c,395,292,false);
        c.drawRoundRect(384,320,449,325,2,2,paint);
    }
}
