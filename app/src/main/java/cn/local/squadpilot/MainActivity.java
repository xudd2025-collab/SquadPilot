package cn.local.squadpilot;

import android.app.Activity;
import android.app.Dialog;
import android.content.*;
import android.graphics.Insets;
import android.os.*;
import android.media.projection.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import static cn.local.squadpilot.Ui.*;

public final class MainActivity extends Activity {
    private AppUpdates updates;
    private TextView status,action,hint,headline,mode,share,shareNote;
    private Switch floating;
    private Options options;
    private Dialog dialog;
    private Details details;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable watch=new Runnable(){
        @Override public void run(){refresh();handler.postDelayed(this,1200);}
    };
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
        }
        else {
            getWindow().setStatusBarColor(PAPER);
            getWindow().setNavigationBarColor(INK);
        }
        LinearLayout shell=group(this,true);
        shell.setBackgroundColor(PAPER);
        ScrollView root=new ScrollView(this);
        root.setFillViewport(true);
        shell.addView(root,new LinearLayout.LayoutParams(M,0,1));
        if(Build.VERSION.SDK_INT>=30)shell.setOnApplyWindowInsetsListener((v,in)->{
            Insets i=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            int x=Math.max(0,(v.getWidth()-i.left-i.right-dp(this,510))/2);
            v.setPadding(x+i.left,i.top,x+i.right,i.bottom);return in;
        });
        LinearLayout content=group(this,true);
        pad(content,18,16);root.addView(content,new ScrollView.LayoutParams(M,W));
        LinearLayout head=group(this,false);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.mark);
        add(head,icon,34,34,0);gap(head,9);
        flexible(head,label(this,getString(R.string.app_name),20,INK,true));
        status=label(this,"",12,SUB,true);pad(status,11,7);
        status.setOnClickListener(v->settings());head.addView(status);
        add(content,head,M,W,0);
        FrameLayout hero=new FrameLayout(this);
        hero.addView(new Landscape(this),new FrameLayout.LayoutParams(M,M));
        LinearLayout title=group(this,true);pad(title,20,0);title.setGravity(Gravity.CENTER_VERTICAL);
        TextView eyebrow=label(this,"日 常 任 务",11,0xff9e462e,true);
        headline=label(this,"",28,INK,true);
        add(title,eyebrow,W,W,0);add(title,headline,W,W,3);
        mode=label(this,"",12,0xff565351,false);add(title,mode,W,W,7);
        hero.addView(title,new FrameLayout.LayoutParams(M,M));
        add(content,hero,M,Math.max(135,Math.round(103*getResources().getConfiguration().fontScale)),16);
        add(content,label(this,"任务列表",16,INK,true),M,W,20);
        options=new Options(this,false,this::refresh,this::openDetails);
        add(content,options,M,W,10);
        add(content,label(this,"运行设置",16,INK,true),M,W,19);
        LinearLayout bar=group(this,false);
        button(bar,0,16);pad(bar,17,13);
        LinearLayout copy=group(this,true);
        add(copy,label(this,"游戏悬浮窗",16,INK,true),M,W,0);
        add(copy,label(this,"仅在火影忍者手游前台显示",12,SUB,false),M,W,4);
        flexible(bar,copy);
        floating=new Switch(this);
        floating.setContentDescription("游戏悬浮窗");
        floating.setThumbTintList(android.content.res.ColorStateList.valueOf(WHITE));
        floating.setTrackTintList(colors());
        floating.setChecked(enabled(this,SHOW));
        floating.setOnCheckedChangeListener((v,b)->{
            prefs(this).edit().putBoolean(SHOW,b).apply();refresh();
        });
        bar.addView(floating);bar.setOnClickListener(v->floating.toggle());
        LinearLayout settingsBox=group(this,true);settingsBox.setBackground(bg(this,WHITE,16));
        add(settingsBox,bar,M,W,0);divider(settingsBox,17);
        LinearLayout source=group(this,false);pad(source,17,13);
        LinearLayout names=group(this,true);
        add(names,label(this,"屏幕共享",16,INK,true),M,W,0);
        shareNote=label(this,"",12,SUB,false);add(names,shareNote,M,W,4);
        flexible(source,names);gap(source,6);
        share=label(this,"",13,RED,true);share.setGravity(Gravity.CENTER);
        button(share,0xfffcece4,10);pad(share,14,8);
        share.setOnClickListener(v->toggleShare());source.addView(share);
        add(settingsBox,source,M,W,0);
        divider(settingsBox,17);
        LinearLayout updateRow=group(this,false);pad(updateRow,17,13);
        LinearLayout version=group(this,true);
        add(version,label(this,"应用更新",16,INK,true),M,W,0);
        TextView check=label(this,"检查更新",13,RED,true);
        updates=new AppUpdates(this,check);
        add(version,label(this,"当前版本 "+updates.current,12,SUB,false),M,W,4);
        flexible(updateRow,version);
        button(check,0xfffcece4,10);pad(check,14,8);
        check.setOnClickListener(v->updates.check(true));updateRow.addView(check);
        add(settingsBox,updateRow,M,W,0);
        divider(settingsBox,17);
        LinearLayout notes=group(this,false);
        pad(notes,17,13);
        button(notes,0,16);
        flexible(notes,label(this,"本版更新内容",16,INK,true));
        notes.addView(label(this,"查看  ›",14,0xffb0391d,true));
        notes.setOnClickListener(v->updates.showCurrent());
        add(settingsBox,notes,M,W,0);
        add(content,settingsBox,M,W,10);
        action=label(this,"",16,WHITE,true);action.setGravity(Gravity.CENTER);
        button(action,RED,15);action.setOnClickListener(v->{
            if(!PilotService.connected){
                showAccessPrompt();
                return;
            }
            if(hasSelectedTask(this)&&Build.VERSION.SDK_INT<30&&!ShareService.active()){
                toggleShare();return;
            }
            if(!enabled(this,SHOW))floating.setChecked(true);
            Intent game=getPackageManager().getLaunchIntentForPackage(GAME);
            if(game==null){Toast.makeText(this,"未找到火影忍者手游",Toast.LENGTH_LONG).show();return;}
            game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try{startActivity(game);}catch(ActivityNotFoundException e){
                Toast.makeText(this,"请手动切换到游戏",Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout footer=group(this,true);pad(footer,18,9);
        add(footer,action,M,48,0);
        add(shell,footer,M,W,0);
        hint=label(this,"",12,SUB,false);hint.setGravity(Gravity.CENTER);hint.setLineSpacing(dp(this,2),1);
        add(content,hint,M,W,10);
        TextView permission=label(this,"管理无障碍服务",13,0xffa04029,true);
        permission.setGravity(Gravity.CENTER);button(permission,0,8);permission.setOnClickListener(v->settings());
        add(content,permission,M,42,6);
        setContentView(shell);
        if(Build.VERSION.SDK_INT>=30)shell.post(()->{
            WindowInsetsController controller=shell.getWindowInsetsController();
            int light=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(controller!=null)controller.setSystemBarsAppearance(light,light);
        });
        refresh();
    }
    private void openDetails(String key){
        if(dialog!=null)return;
        Dialog d=new Dialog(this);
        dialog=d;
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card=group(this,true);
        card.setBackground(bg(this,WHITE,20));
        pad(card,8,9);
        LinearLayout header=group(this,false);pad(header,10,7);
        flexible(header,label(this,taskName(key)+"设置",19,INK,true));
        TextView close=label(this,"×",22,SUB,false);
        close.setGravity(Gravity.CENTER);button(close,PAPER,18);close.setContentDescription("返回");
        close.setOnClickListener(v->d.dismiss());add(header,close,32,32,0);
        add(card,header,M,W,0);divider(card,12);
        details=new Details(this,key,false,this::refresh);
        add(card,details,M,W,0);
        LinearLayout footer=group(this,true);pad(footer,10,8);
        TextView done=label(this,"完成",16,WHITE,true);
        done.setGravity(Gravity.CENTER);button(done,RED,13);
        done.setOnClickListener(v->d.dismiss());add(footer,done,M,46,0);
        add(card,footer,M,W,0);
        ScrollView scroll=new ScrollView(this);scroll.addView(card);
        d.setContentView(scroll);
        d.setOnDismissListener(ignored->{dialog=null;details=null;refresh();});
        d.show();
        Window window=d.getWindow();
        if(window!=null){
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            window.setDimAmount(.42f);
            window.setLayout(Math.min(dp(this,400),getResources().getDisplayMetrics().widthPixels-dp(this,36)),W);
        }
    }
    private void toggleShare(){
        if(ShareService.active()){ShareService.stop(this);return;}
        try {
            MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
            Intent consent=Build.VERSION.SDK_INT>=34?
                    manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):
                    manager.createScreenCaptureIntent();
            startActivityForResult(consent,407);
        }catch(RuntimeException e){Toast.makeText(this,Build.VERSION.SDK_INT<30?
                "此设备无法开启屏幕共享，暂时不能识别画面":"此设备不支持屏幕共享，可继续用系统截图",Toast.LENGTH_LONG).show();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=407||result!=RESULT_OK||data==null)return;
        try {ShareService.start(this,result,data);}
        catch(RuntimeException e){Toast.makeText(this,Build.VERSION.SDK_INT<30?
                "未获屏幕共享授权，请重新开启共享":"系统未允许共享，可继续用系统截图",Toast.LENGTH_LONG).show();}
    }
    private Dialog accessPrompt;
    private void showAccessPrompt(){
        if(accessPrompt!=null)return;
        android.app.AlertDialog prompt=new android.app.AlertDialog.Builder(this)
                .setTitle("请开启无障碍服务")
                .setMessage("即将自动跳转到无障碍设置。请开启「火影任务助手」，再返回助手进入游戏。")
                .setNegativeButton("取消",null)
                .setPositiveButton("立即跳转",null)
                .create();
        accessPrompt=prompt;
        Runnable open=()->{
            if(!prompt.isShowing()||isFinishing()||isDestroyed())return;
            prompt.dismiss();
            if(!PilotService.connected)settings();
            else refresh();
        };
        prompt.setOnDismissListener(d->{
            handler.removeCallbacks(open);
            accessPrompt=null;
        });
        prompt.show();
        prompt.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->open.run());
        handler.postDelayed(open,2000);
    }
    private void settings(){
        try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
        catch(ActivityNotFoundException e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
    }
    private void refresh(){
        boolean live=PilotService.connected,show=enabled(this,SHOW);
        java.util.List<String> keys=selected(this);
        boolean selected=!keys.isEmpty();
        share.setText(ShareService.active()?"停止共享":"开启共享");
        shareNote.setText(ShareService.active()?"正在共享 · 本机处理，不保存":
                Build.VERSION.SDK_INT<30?"此系统需开启共享才能识别":"默认用系统截图，可切换取屏方式");
        floating.setChecked(show);options.refresh();
        status.setText(live?"●  已连接":"●  未连接");
        status.setTextColor(live?0xff26705a:0xff795c48);
        status.setBackground(bg(this,live?0xffdceee5:0xffede6db,22));
        String spending=spendingNote(this);
        if(details!=null)details.refresh();
        headline.setText(!selected?"选择任务":keys.size()>1?"已选 "+keys.size()+" 项":taskName(keys.get(0)));
        mode.setText(!selected?"可在进入游戏后选择任务":summary(keys));
        boolean needsShare=selected&&Build.VERSION.SDK_INT<30&&!ShareService.active();
        action.setText(!live?"进入游戏":needsShare?"开启屏幕共享":
                show?"进入游戏":"打开悬浮窗并进入游戏");
        hint.setTextColor(spending.isEmpty()?SUB:0xffaf3a1b);
        String prompt=!live?"请在系统无障碍设置中启用「火影任务助手」，再返回助手进入游戏":
                !selected?"进入游戏后，可在悬浮窗中勾选任务":
                needsShare?"请授权共享整个屏幕，再进入游戏":
                keys.contains(REALM)?"秘境挑战单独组队，和生存挑战、决斗场分开运行。会消耗挑战券":
                keys.contains(TRIAL)?"生存挑战和决斗场需分开运行。扫荡后请核对结果":
                keys.size()==1&&keys.contains(DUEL)?"进入练习场后，点悬浮窗的「练习设置」→「持续练习」":
                keys.contains(DUEL)?"多选时跳过决斗场。练习请只勾选决斗场":
                keys.size()>1?"在任务页面点「开始」时，优先执行当前任务":
                "进入游戏后，点悬浮窗中的「开始」执行任务";
        hint.setText(spending.isEmpty()?prompt:spending+"，仅本次生效\n"+prompt);
    }
    @Override protected void onStart(){super.onStart();updates.start();}
    @Override protected void onStop(){updates.stop();super.onStop();}
    @Override protected void onResume(){super.onResume();handler.post(watch);}
    @Override protected void onPause(){
        if(accessPrompt!=null)accessPrompt.dismiss();
        handler.removeCallbacks(watch);
        if(details!=null)details.cancelGoldConfirmation();
        super.onPause();
    }
    @Override protected void onDestroy(){
        updates.close();
        if(dialog!=null)dialog.dismiss();
        super.onDestroy();
    }
}
