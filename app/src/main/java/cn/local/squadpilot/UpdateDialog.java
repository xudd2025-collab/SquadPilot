package cn.local.squadpilot;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.Window;
import android.widget.*;
import static cn.local.squadpilot.Ui.*;

final class UpdateDialog {
    static Dialog create(Activity app,String current,String version,String notes,String size,Runnable download){
        boolean update=download!=null;
        Dialog dialog=new Dialog(app);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card=group(app,true);
        card.setBackground(bg(app,WHITE,22));
        LinearLayout header=group(app,true);
        pad(header,20,16);
        add(header,label(app,update?"发现新版本 "+version:"本版更新内容",21,INK,true),M,W,0);
        add(header,label(app,"当前版本 "+current,13,SUB,false),M,W,5);
        add(card,header,M,W,0);
        divider(card,16);

        ScrollView scroll=new ScrollView(app);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(app,12));
        LinearLayout body=group(app,true);
        pad(body,20,8);
        var sections=ReleaseNotes.parse(notes);
        if(sections.isEmpty())add(body,label(app,"暂无更新说明",14,SUB,false),M,W,8);
        for(var entry:sections.entrySet()){
            var section=entry.getKey();
            int accent=switch(section){
                case NEW -> 0xffb23c1c;
                case IMPROVED -> 0xff11695b;
                case FIXED -> 0xff355ca1;
            };
            TextView heading=label(app,section.title,14,accent,true);
            heading.setBackground(bg(app,0x12000000|(accent&0xffffff),8));
            pad(heading,10,5);
            add(body,heading,W,W,body.getChildCount()==0?6:18);
            for(var item:entry.getValue()){
                var text=new SpannableStringBuilder(item.title());
                if(text.length()>0){
                    text.setSpan(new StyleSpan(Typeface.BOLD),0,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if(!item.detail().isEmpty())text.append("  ");
                }
                text.append(item.detail());
                LinearLayout row=group(app,false);
                row.setGravity(Gravity.TOP);
                add(row,label(app,"•",15,accent,true),14,W,0);
                TextView line=label(app,"",14,INK,false);
                line.setText(text);
                line.setLineSpacing(dp(app,3),1);
                flexible(row,line);
                add(body,row,M,W,9);
            }
        }
        if(update){
            TextView info=label(app,size+"\n优先尝试增量更新，校验通过后由你确认安装。",12,SUB,false);
            info.setBackground(bg(app,PAPER,10));
            info.setLineSpacing(dp(app,3),1);
            pad(info,12,10);
            add(body,info,M,W,16);
        }
        scroll.addView(body);
        card.addView(scroll,new LinearLayout.LayoutParams(M,W,1));
        divider(card,16);
        LinearLayout actions=group(app,false);
        pad(actions,16,12);
        if(update){
            TextView later=action(app,"取消",INK,PAPER);
            later.setOnClickListener(v->dialog.cancel());
            flexible(actions,later);
            gap(actions,12);
        }
        TextView ok=action(app,update?"现在更新":"知道了",WHITE,RED);
        ok.setOnClickListener(v->{
            dialog.dismiss();
            if(update)download.run();
        });
        flexible(actions,ok);
        add(card,actions,M,W,0);
        dialog.setContentView(card);
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.getDecorView().setPadding(0,dp(app,16),0,dp(app,16));
            window.setDimAmount(.42f);
            window.setLayout(Math.min(dp(app,420),app.getResources().getDisplayMetrics().widthPixels-dp(app,36)),W);
        }
        return dialog;
    }

    private static TextView action(Activity app,String title,int color,int background){
        TextView action=label(app,title,16,color,true);
        action.setGravity(Gravity.CENTER);
        action.setMinimumHeight(dp(app,48));
        button(action,background,13);
        return action;
    }
}
