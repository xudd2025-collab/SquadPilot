package cn.local.squadpilot;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import static android.view.WindowManager.LayoutParams.*;
import static cn.local.squadpilot.Ui.*;

final class FloatingPanel {
    private final Context c;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private final LinearLayout card,head,body,progress;
    private final TextView info,run,practice,collapse,title,stage;
    private final Options options;
    private final Details raidDetails,wealthDetails,duelDetails;
    private String settingsKey;
    private View marker;
    private boolean mini,attached,busy,hidden;
    private static final String READY="准备就绪";
    private String message=READY;
    private float downX,downY;
    private int startX,startY;
    private boolean moved;
    private final ScrollView optionScroll;
    private static final String X="float_x",Y="float_y",BUSY_X="progress_x",BUSY_Y="progress_y";
    private static final int FLAGS=FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL|FLAG_LAYOUT_IN_SCREEN;
    FloatingPanel(Context context,Runnable onRun,Runnable onCancel,Runnable onPractice){
        c=context;
        wm=c.getSystemService(WindowManager.class);
        lp=params(W,W,FLAGS);
        lp.setTitle("火影助手任务窗");
        card=group(c,true);card.setBackground(bg(c,WHITE,15));card.setClipToOutline(true);
        head=group(c,false);head.setBackgroundColor(INK);pad(head,8,0);
        ImageView logo=new ImageView(c);logo.setImageResource(R.drawable.mark);
        add(head,logo,25,25,0);
        title=label(c,"  任务助手",14,WHITE,true);flexible(head,title);
        collapse=label(c,"−",22,WHITE,true);collapse.setGravity(Gravity.CENTER);
        collapse.setContentDescription("收起悬浮窗");
        add(head,collapse,32,36,0);
        add(card,head,M,36,0);
        body=group(c,true);
        Runnable edited=()->{message=READY;refresh();};
        options=new Options(c,true,edited,this::settingsPage);
        raidDetails=new Details(c,TASK,true,edited);
        wealthDetails=new Details(c,WEALTH,true,edited);
        duelDetails=new Details(c,DUEL,true,edited);
        LinearLayout pages=group(c,true);
        add(pages,options,M,W,0);
        add(pages,raidDetails,M,W,0);add(pages,wealthDetails,M,W,0);
        add(pages,duelDetails,M,W,0);
        optionScroll=new ScrollView(c);
        optionScroll.addView(pages,new ScrollView.LayoutParams(M,W));
        add(body,optionScroll,M,W,2);
        info=label(c,"",11,SUB,false);pad(info,11,3);info.setMaxLines(3);info.setGravity(Gravity.CENTER);
        info.setEllipsize(TextUtils.TruncateAt.END);
        add(body,info,M,W,0);
        LinearLayout bar=group(c,false);pad(bar,9,6);
        run=label(c,"开始",14,WHITE,true);run.setGravity(Gravity.CENTER);
        run.setOnClickListener(v->{
            if(settingsKey!=null)settingsPage(null);
            else if(!busy&&enabled(c,DUEL)&&selected(c).size()==1)settingsPage(DUEL);
            else if(!busy&&hasSelectedTask(c))onRun.run();
        });
        practice=label(c,"持续练习",13,INK,true);practice.setGravity(Gravity.CENTER);
        button(practice,0xfffbece5,10);
        practice.setOnClickListener(v->{
            if(busy||!DUEL.equals(settingsKey))return;
            settingsPage(null);onPractice.run();
        });
        LinearLayout.LayoutParams practiceSize=new LinearLayout.LayoutParams(dp(c,104),dp(c,35));
        practiceSize.rightMargin=dp(c,7);
        bar.addView(practice,practiceSize);
        bar.addView(run,new LinearLayout.LayoutParams(0,dp(c,35),1f));add(body,bar,M,W,0);
        add(card,body,M,W,0);
        progress=group(c,false);progress.setBackgroundColor(INK);pad(progress,6,4);
        ImageView stamp=new ImageView(c);stamp.setImageResource(R.drawable.mark);
        add(progress,stamp,19,19,0);gap(progress,6);
        stage=label(c,"",12,WHITE,true);stage.setMaxLines(2);
        stage.setEllipsize(TextUtils.TruncateAt.END);
        flexible(progress,stage);gap(progress,5);
        TextView stop=label(c,"停止",13,WHITE,true);
        stop.setGravity(Gravity.CENTER);button(stop,RED,10);
        stop.setOnClickListener(v->{if(busy)onCancel.run();});
        add(progress,stop,48,34,0);
        progress.setOnTouchListener(this::drag);
        add(card,progress,M,W,0);
        head.setContentDescription("拖动移动，点按收起或展开");
        head.setOnClickListener(v->{
            if(settingsKey!=null){settingsPage(null);return;}
            mini=!mini;refresh();
        });
        head.setOnTouchListener(this::drag);
        refresh();
    }
    private void settingsPage(String key){
        settingsKey=key;
        raidDetails.cancelGoldConfirmation();
        wealthDetails.cancelGoldConfirmation();
        optionScroll.scrollTo(0,0);
        refresh();
    }
    private WindowManager.LayoutParams params(int w,int h,int flags){
        WindowManager.LayoutParams l=new WindowManager.LayoutParams(w,h,TYPE_ACCESSIBILITY_OVERLAY,flags,PixelFormat.TRANSLUCENT);
        l.gravity=Gravity.LEFT|Gravity.TOP;
        if(Build.VERSION.SDK_INT>=30)l.layoutInDisplayCutoutMode=LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if(Build.VERSION.SDK_INT>=28)l.layoutInDisplayCutoutMode=LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return l;
    }
    private Rect bounds(){return screenBounds(wm);}
    private boolean drag(View v,MotionEvent e) {
        float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                downX=e.getRawX();downY=e.getRawY();startX=lp.x;startY=lp.y;moved=false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if(!moved && Math.hypot(dx,dy)<ViewConfiguration.get(c).getScaledTouchSlop())return true;
                moved=true;lp.x=startX+Math.round(dx);lp.y=startY+Math.round(dy);place();return true;
            case MotionEvent.ACTION_UP:
                if(!moved)v.performClick();
                else {
                    Rect screen=bounds();
                    prefs(c).edit().putFloat(busy?BUSY_X:X,(float)lp.x/Math.max(1,screen.width()-lp.width))
                            .putFloat(busy?BUSY_Y:Y,(float)lp.y/Math.max(1,screen.height()-card.getMeasuredHeight())).apply();
                }
                return true;
            default:return true;
        }
    }
    private void place(){
        if(!attached)return;
        Rect screen=bounds();
        int edge=dp(c,5);
        lp.x=Math.max(edge,Math.min(lp.x,screen.width()-lp.width-edge));
        lp.y=Math.max(edge,Math.min(lp.y,screen.height()-card.getMeasuredHeight()-edge));
        wm.updateViewLayout(card,lp);
    }
    void show(){
        if(attached){refresh();return;}
        refresh();wm.addView(card,lp);attached=true;
        restorePosition();
    }
    private void restorePosition(){
        Rect screen=bounds();
        // Keep the compact strip away from the upper-left combat controls.
        lp.x=Math.round((screen.width()-lp.width)*prefs(c).getFloat(busy?BUSY_X:X,busy?.91f:.055f));
        lp.y=Math.round((screen.height()-card.getMeasuredHeight())*prefs(c).getFloat(busy?BUSY_Y:Y,busy?.035f:.42f));
        place();
    }
    void refresh(){refresh(false);}
    private void refresh(boolean restore){
        Rect screen=bounds();
        int maxWidth=screen.width()-dp(c,12);
        boolean settingsOpen=settingsKey!=null;
        lp.width=Math.min(maxWidth,dp(c,busy?210:mini?41:settingsOpen?231:191));
        title.setText(settingsOpen?"  "+taskName(settingsKey)+"设置":"  任务助手");
        collapse.setText(settingsOpen?"‹":"−");
        collapse.setContentDescription(settingsOpen?"返回":"收起悬浮窗");
        options.setVisibility(settingsOpen?View.GONE:View.VISIBLE);
        raidDetails.setVisibility(TASK.equals(settingsKey)?View.VISIBLE:View.GONE);
        wealthDetails.setVisibility(WEALTH.equals(settingsKey)?View.VISIBLE:View.GONE);
        duelDetails.setVisibility(DUEL.equals(settingsKey)?View.VISIBLE:View.GONE);
        info.setVisibility(settingsOpen?View.GONE:View.VISIBLE);
        progress.setVisibility(busy?View.VISIBLE:View.GONE);
        head.setVisibility(busy?View.GONE:View.VISIBLE);
        body.setVisibility(busy||mini?View.GONE:View.VISIBLE);
        collapse.setVisibility(mini?View.GONE:View.VISIBLE);
        title.setVisibility(mini?View.GONE:View.VISIBLE);
        if(busy){
            stage.setText(message);
            stage.setContentDescription(message+"，可拖动调整位置");
        }else if(!mini){
            options.refresh();
            if(settingsOpen)(DUEL.equals(settingsKey)?duelDetails:WEALTH.equals(settingsKey)?wealthDetails:raidDetails).refresh();
            String spending=spendingNote(c);
            java.util.List<String> keys=selected(c);
            practice.setVisibility(DUEL.equals(settingsKey)&&keys.size()==1&&keys.contains(DUEL)?View.VISIBLE:View.GONE);
            run.setText(settingsOpen?"完成":keys.size()==1&&keys.contains(DUEL)?"练习设置":spending.isEmpty()?"开始":"开始 · 含金币操作");
            run.setEnabled(settingsOpen||!keys.isEmpty());
            button(run,run.isEnabled()?RED:0xffaaa8a3,10);
            run.setClickable(run.isEnabled());
            info.setMaxLines(3);
            info.setTextColor(spending.isEmpty()?SUB:0xffaf3a1b);
            info.setText(keys.isEmpty()?"请先勾选任务":!spending.isEmpty()?spending:
                    READY.equals(message)?summary(keys):message);
            optionScroll.getLayoutParams().height=W;
            card.forceLayout();body.forceLayout();optionScroll.forceLayout();
            card.measure(View.MeasureSpec.makeMeasureSpec(lp.width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            int allowed=Math.min(dp(c,306),screen.height()-dp(c,14));
            int overflow=card.getMeasuredHeight()-allowed;
            if(overflow>0)optionScroll.getLayoutParams().height=Math.max(dp(c,24),optionScroll.getMeasuredHeight()-overflow);
            optionScroll.requestLayout();
        }
        card.measure(View.MeasureSpec.makeMeasureSpec(lp.width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        if(restore)restorePosition();else place();
    }
    void setStatus(String text,boolean running){
        if(running==busy&&TextUtils.equals(message,text))return;
        boolean changed=busy!=running;
        busy=running;message=text;refresh(changed);
    }
    void minimize(){mini=true;refresh();}
    // Leave both health bars and the vertical key column above the fist unobstructed.
    void duelPosition(){
        if(!attached||!busy)return;
        Rect screen=bounds();
        lp.x=(screen.width()-lp.width)/2;
        lp.y=Math.round(screen.height()*.135f);
        place();
    }
    void mapPosition(){
        if(!attached||!busy)return;
        if(lp.y+card.getHeight()<bounds().height()*.17f)return;
        lp.x=dp(c,8);
        lp.y=dp(c,6);
        place();
    }
    void roomPosition(){
        if(!attached||!busy)return;
        Rect screen=bounds();
        if(lp.y+card.getHeight()<screen.height()*.66f)return;
        lp.x=dp(c,8);
        lp.y=Math.round(screen.height()*.12f);
        place();
    }
    void combatPosition(){
        if(!attached||!busy)return;
        Rect screen=bounds();
        lp.x=screen.width()-lp.width-dp(c,8);
        lp.y=Math.round(screen.height()*.35f);
        place();
    }
    boolean covers(int x,int y){
        return attached&&!hidden&&x>=lp.x&&x<=lp.x+card.getWidth()&&y>=lp.y&&y<=lp.y+card.getHeight();
    }
    void hideForCapture(boolean hide){
        if(hide==hidden)return;
        hidden=hide;
        lp.alpha=hide?0f:1f;lp.flags=hide?FLAGS|FLAG_NOT_TOUCHABLE:FLAGS;
        if(attached)wm.updateViewLayout(card,lp);
    }
    void close(){
        clearMark();
        if(attached){wm.removeViewImmediate(card);attached=false;}
        hideForCapture(false);
        busy=false;settingsKey=null;message=READY;
    }
    void clearMark(){
        if(marker!=null){marker.removeCallbacks(unmark);wm.removeViewImmediate(marker);marker=null;}
    }
    private final Runnable unmark=this::clearMark;
    void mark(Rect box,int width,int height){
        clearMark();
        marker=new View(c){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF a=new RectF();
            @Override protected void onDraw(Canvas canvas){
                float sx=getWidth()/(float)width,sy=getHeight()/(float)height;
                a.set(box.left*sx,box.top*sy,box.right*sx,box.bottom*sy);
                a.inset(-dp(c,6),-dp(c,4));float r=dp(c,6);
                p.setStyle(Paint.Style.STROKE);p.setColor(0xc51d2127);p.setStrokeWidth(dp(c,4));
                canvas.drawRoundRect(a,r,r,p);p.setColor(0xff49ffd3);p.setStrokeWidth(dp(c,2));
                canvas.drawRoundRect(a,r,r,p);
            }
        };
        WindowManager.LayoutParams ml=params(M,M,FLAGS|FLAG_NOT_TOUCHABLE);
        wm.addView(marker,ml);marker.postDelayed(unmark,2600);
    }
}
