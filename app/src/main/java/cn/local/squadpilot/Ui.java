package cn.local.squadpilot;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.WindowManager;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.function.Consumer;

final class Ui {
    static final int INK=0xff24282c, RED=0xffd74727, SUB=0xff676c70, PAPER=0xfff6f4ef,
            WHITE=0xffffffff, LINE=0xffedeae4, M=-1, W=-2;
    static final String GAME="com.tencent.KiHan", SHOW="overlay", TASK="task", MARK="mark", GOLD="gold";
    static final String WEALTH="wealth", WEALTH_GOLD="wealth_gold";
    static final String REALM="realm", TRIAL="trial", DUEL="duel";
    static final String DUEL_NOTE="AI 对战 1 局，先关闭只匹配玩家";
    static final String COST="每次 100 金币，最多 2 次，共 200 金币";
    static final String ATTACK_COST="只用 1 次，金额以战斗提示为准，不点一键完成";
    // Authorization to spend cannot survive a process restart.
    private static volatile boolean goldConfirmed,wealthGoldConfirmed;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("pilot",Context.MODE_PRIVATE);}
    static boolean enabled(Context c,String key){
        SharedPreferences p=prefs(c);
        if(GOLD.equals(key))return goldConfirmed&&p.getBoolean(GOLD,false)&&enabled(c,TASK);
        if(WEALTH_GOLD.equals(key))return wealthGoldConfirmed&&p.getBoolean(WEALTH_GOLD,false)&&enabled(c,WEALTH);
        return p.getBoolean(key,!REALM.equals(key)&&!TRIAL.equals(key)&&!WEALTH.equals(key)&&!DUEL.equals(key));
    }
    static boolean hasSelectedTask(Context c){return enabled(c,REALM)||enabled(c,TRIAL)||enabled(c,TASK)||enabled(c,WEALTH)||enabled(c,DUEL);}
    static String taskName(String key){return REALM.equals(key)?"秘境挑战":TRIAL.equals(key)?"生存挑战":DUEL.equals(key)?"决斗场":WEALTH.equals(key)?"丰饶之间":"小队突袭";}
    static String taskSummary(String key){
        return REALM.equals(key)?"三人准备后出战 1 局，近身优先放技能，只领免费翻牌奖励":TRIAL.equals(key)?"有次数先重置，再用扫荡券一键扫荡":DUEL.equals(key)?DUEL_NOTE:WEALTH.equals(key)?"挑战 1 次，自动连点技能和普攻":"按剩余次数完成，最多 2 次";
    }
    static java.util.ArrayList<String> selected(Context c){
        java.util.ArrayList<String> keys=new java.util.ArrayList<>();
        for(String key:new String[]{TASK,WEALTH,REALM,TRIAL,DUEL})if(enabled(c,key))keys.add(key);
        return keys;
    }
    static String summary(java.util.List<String> keys){
        if(keys.isEmpty())return "请先勾选任务";
        if(keys.size()==1)return taskSummary(keys.get(0));
        java.util.List<String> names=new java.util.ArrayList<>();
        for(String key:keys)names.add(taskName(key));
        return String.join(" → ",names);
    }
    static String spendingNote(Context c){
        boolean raid=enabled(c,GOLD),wealth=enabled(c,WEALTH_GOLD);
        if(raid&&wealth)return "突袭最多 200 金币，丰饶金币攻击最多 1 次";
        if(raid)return "突袭每次 100 金币，最多 200 金币";
        if(wealth)return "丰饶金币攻击最多 1 次";
        return "";
    }
    static void clearSpending(Context c){
        goldConfirmed=wealthGoldConfirmed=false;
        prefs(c).edit().putBoolean(GOLD,false).putBoolean(WEALTH_GOLD,false).apply();
    }
    private static void toggleOption(Context c,String key){
        boolean next=!enabled(c,key);
        SharedPreferences.Editor changes=prefs(c).edit().putBoolean(key,next);
        // These tasks end outside the village.
        if(next&&(REALM.equals(key)||TRIAL.equals(key)||DUEL.equals(key))){
            for(String other:new String[]{REALM,TRIAL,DUEL})if(!other.equals(key))changes.putBoolean(other,false);
        }
        if(GOLD.equals(key))goldConfirmed=next;
        if(WEALTH_GOLD.equals(key))wealthGoldConfirmed=next;
        if(TASK.equals(key)){
            goldConfirmed=false;
            changes.putBoolean(GOLD,false);
        }
        if(WEALTH.equals(key)){
            wealthGoldConfirmed=false;
            changes.putBoolean(WEALTH_GOLD,false);
        }
        changes.apply();
    }
    static Rect screenBounds(WindowManager wm){
        if(Build.VERSION.SDK_INT>=30)return wm.getCurrentWindowMetrics().getBounds();
        Point size=new Point();wm.getDefaultDisplay().getRealSize(size);
        return new Rect(0,0,size.x,size.y);
    }
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable bg(Context c,int color,int radius){
        GradientDrawable b=new GradientDrawable(); b.setColor(color); b.setCornerRadius(dp(c,radius));return b;
    }
    static void button(View v,int color,int radius){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24101010),bg(v.getContext(),color,radius),null));
        v.setClickable(true); v.setFocusable(true);
    }
    static void pad(View v,int h,int y){int x=dp(v.getContext(),h),t=dp(v.getContext(),y);v.setPadding(x,t,x,t);}
    static LinearLayout group(Context c,boolean vertical){
        LinearLayout g=new LinearLayout(c);
        g.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!vertical)g.setGravity(Gravity.CENTER_VERTICAL);
        return g;
    }
    static TextView label(Context c,String s,float size,int color,boolean bold){
        TextView t=new TextView(c);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setIncludeFontPadding(false); t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    static void add(LinearLayout p,View v,int w,int h,int marginTop){
        Context c=p.getContext();LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(w>0?dp(c,w):w,h>0?dp(c,h):h);
        l.topMargin=dp(c,marginTop);p.addView(v,l);
    }
    static void flexible(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(0,W,1));}
    static void gap(LinearLayout p,int w){add(p,new Space(p.getContext()),w,1,0);}
    static void divider(LinearLayout p,int left){
        Context c=p.getContext();View bar=new View(c);bar.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(M,Math.max(1,dp(c,.5f)));
        lp.leftMargin=dp(c,left);lp.rightMargin=dp(c,14);p.addView(bar,lp);
    }
    static ColorStateList colors(){
        return new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{RED,0xff9b9e9c});
    }

    private static CheckBox indicator(Context c){
        CheckBox box=new CheckBox(c);
        box.setButtonTintList(colors());box.setClickable(false);box.setFocusable(false);
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return box;
    }

    /** The activity and game overlay share the same independent task selectors. */
    static final class Options extends LinearLayout {
        private final String[] keys={TASK,WEALTH,REALM,TRIAL,DUEL};
        private final CheckBox[] checks=new CheckBox[keys.length];
        private final LinearLayout[] tasks=new LinearLayout[keys.length];
        Options(Context c,boolean compact,Runnable onChange,Consumer<String> onSettings){
            super(c);setOrientation(VERTICAL);setBackground(bg(c,WHITE,16));
            for(int i=0;i<keys.length;i++){
                if(i>0)divider(this,compact?10:52);
                addTask(c,i,compact,onChange,onSettings);
            }
            refresh();
        }
        private boolean isRefined(String key){
            return REALM.equals(key)||DUEL.equals(key);
        }
        private void addTask(Context c,int index,boolean compact,Runnable onChange,Consumer<String> onSettings){
            String key=keys[index],name=taskName(key);
            LinearLayout row=group(c,false);pad(row,compact?7:12,compact?4:11);
            LinearLayout task=group(c,false);tasks[index]=task;
            button(task,0,12);flexible(row,task);
            task.setMinimumHeight(dp(c,compact?38:46));
            CheckBox selected=indicator(c);checks[index]=selected;
            add(task,selected,compact?28:32,compact?28:32,0);
            gap(task,compact?3:8);
            LinearLayout text=group(c,true);
            LinearLayout heading=group(c,false);
            add(heading,label(c,name,compact?14:17,INK,true),W,W,0);
            if(isRefined(key)){
                gap(heading,6);
                TextView badge=label(c,"已完善",compact?9:11,0xff286c59,true);
                badge.setBackground(bg(c,0xffdbece4,10));
                pad(badge,5,2);
                add(heading,badge,W,W,0);
            }
            add(text,heading,M,W,0);
            if(!compact){
                add(text,label(c,taskSummary(key),12,SUB,false),M,W,4);
            }
            flexible(task,text);
            task.setOnClickListener(v->{toggleOption(c,key);refresh();onChange.run();});
            TextView settings=label(c,"设置  ›",compact?12:14,0xffb0391d,true);
            settings.setContentDescription("打开"+name+"设置");
            settings.setGravity(Gravity.CENTER);
            button(settings,0xfffcece4,10);
            settings.setOnClickListener(v->onSettings.accept(key));
            if(!REALM.equals(key)&&!TRIAL.equals(key))add(row,settings,compact?52:66,compact?34:38,0);
            add(this,row,M,W,0);
        }
        void refresh(){
            for(int i=0;i<keys.length;i++){
                boolean on=enabled(getContext(),keys[i]);
                checks[i].setChecked(on);
                String status=isRefined(keys[i])?"，已完善":"";
                tasks[i].setContentDescription(taskName(keys[i])+status+"，"+(on?"已勾选":"未勾选"));
            }
        }
    }

    static final class Details extends LinearLayout {
        private final Runnable onChange;
        private final boolean compact,wealth;
        private final String taskKey,goldKey;
        private final CheckBox mark,gold;
        private final LinearLayout goldRow,markRow;
        private final TextView goldLabel,goldNote,warning;
        private long firstTap;
        private static final long CONFIRM_MS=8000;
        private final Runnable expire=this::cancelGoldConfirmation;
        Details(Context c,String key,boolean compact,Runnable onChange){
            super(c);this.compact=compact;this.onChange=onChange;
            taskKey=key;wealth=WEALTH.equals(key);goldKey=wealth?WEALTH_GOLD:DUEL.equals(key)?null:GOLD;
            setOrientation(VERTICAL);setBackground(bg(c,WHITE,14));
            if(wealth||DUEL.equals(key)){
                TextView summary=label(c,taskSummary(key),compact?12:13,SUB,false);
                pad(summary,compact?12:16,8);add(this,summary,M,W,0);
                divider(this,12);
            }
            markRow=group(c,false);button(markRow,0,12);pad(markRow,compact?9:12,compact?7:13);
            mark=indicator(c);add(markRow,mark,30,30,0);gap(markRow,5);
            LinearLayout positions=group(c,true);flexible(markRow,positions);
            add(positions,label(c,"显示定位框",compact?14:16,INK,true),M,W,0);
            add(positions,label(c,"所有任务共用，短暂标记入口",compact?11:12,SUB,false),M,W,4);
            markRow.setOnClickListener(v->{clearPending();toggleOption(c,MARK);refresh();onChange.run();});
            add(this,markRow,M,W,0);
            divider(this,compact?12:46);
            if(DUEL.equals(key)){
                goldRow=null;gold=null;goldLabel=null;goldNote=null;warning=null;
                TextView note=label(c,"从主城或游戏高级设置页启动。确认关闭「决斗场只匹配玩家」后开 1 局单人模式，仍可能遇到真人，结束后保持关闭。\n\n本机 AI 按角色学习出手距离和连招时机。缺替身时优先用普通技能攒点，禁用自动奥义。通灵用于防对手替身或技能空档，每局最多 3 次，练习不限。\n\n只勾选决斗场，进入练习场后，在悬浮窗的决斗场设置点「持续练习」。不限时，点停止结束，不匹配。手机仅保留最近 8 次练习的动作和战况数据，不录屏。",compact?11:13,SUB,false);
                pad(note,14,10);note.setLineSpacing(dp(c,2),1);add(this,note,M,W,0);
                refresh();return;
            }
            goldRow=group(c,false);button(goldRow,0,12);pad(goldRow,compact?9:12,compact?8:13);
            gold=indicator(c);add(goldRow,gold,30,30,0);gap(goldRow,5);
            LinearLayout price=group(c,true);flexible(goldRow,price);
            goldLabel=label(c,"",compact?14:16,INK,true);
            add(price,goldLabel,M,W,0);
            goldNote=label(c,wealth?ATTACK_COST:compact?"每次 100 金币，最多花费 200 金币":COST,compact?11:12,SUB,false);
            goldNote.setLineSpacing(dp(c,2),1);add(price,goldNote,M,W,4);
            goldRow.setOnClickListener(v->selectGold());add(this,goldRow,M,W,0);
            warning=label(c,"",compact?11:12,0xff9c4227,false);
            warning.setLineSpacing(dp(c,2),1);warning.setGravity(Gravity.CENTER);
            pad(warning,8,7);warning.setBackground(bg(c,0xfffcf0e7,9));
            LayoutParams lp=new LayoutParams(M,W);
            lp.setMargins(dp(c,10),0,dp(c,10),dp(c,6));addView(warning,lp);
            refresh();
        }
        boolean confirmingGold(){return firstTap!=0;}
        private void clearPending(){firstTap=0;removeCallbacks(expire);}
        void cancelGoldConfirmation(){
            if(!confirmingGold())return;
            clearPending();refresh();onChange.run();
        }
        @Override protected void onDetachedFromWindow(){
            clearPending();super.onDetachedFromWindow();
        }
        private void selectGold(){
            Context c=getContext();
            if(!enabled(c,taskKey))return;
            if(!enabled(c,goldKey)){
                long now=SystemClock.elapsedRealtime();
                if(!confirmingGold()||now-firstTap>=CONFIRM_MS){
                    clearPending();firstTap=now;postDelayed(expire,CONFIRM_MS);
                    refresh();onChange.run();return;
                }
                if(now-firstTap<600)return;
            }
            clearPending();toggleOption(c,goldKey);refresh();onChange.run();
        }
        void refresh(){
            Context c=getContext();
            boolean show=enabled(c,MARK);
            mark.setChecked(show);
            markRow.setContentDescription("显示定位框，"+(show?"已勾选":"未勾选"));
            if(goldKey==null)return;
            boolean canPay=enabled(c,taskKey),pay=enabled(c,goldKey);
            if(!canPay||pay)clearPending();
            gold.setChecked(pay);
            goldRow.setEnabled(canPay);goldRow.setAlpha(canPay?1:.55f);
            String title=confirmingGold()?"再次点按确认扣币":wealth?"允许战斗中使用金币攻击":"花金币开启四倍奖励";
            goldLabel.setText(title);
            goldLabel.setTextColor(confirmingGold()||pay?0xffb33c20:INK);
            goldRow.setContentDescription(title+"，"+goldNote.getText()+(pay?"，已勾选":"，未勾选"));
            String summary=wealth?(pay?"本次允许金币攻击 1 次":"仅挑战，不使用金币攻击"):
                    (pay?"匹配时使用四倍，扫荡仅走免费":"未开启四倍，匹配时选择免费出战");
            warning.setText(!canPay?"请先勾选"+taskName(taskKey):confirmingGold()?
                    "请在 8 秒内再点一次金币选项确认":summary);
        }
    }
}
