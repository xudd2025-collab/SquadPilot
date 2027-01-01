package cn.local.squadpilot;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.*;
import java.util.concurrent.*;
import static cn.local.squadpilot.Ui.*;

public final class PilotService extends AccessibilityService implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String TAG="SquadPilot";
    static volatile boolean connected;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private FloatingPanel panel;
    private RaidOcr ocr;
    private GlyphFinder finder;
    private RaidFlow flow;
    private WealthFlow wealth;
    private DuelFlow duel;
    private DuelHud.Tracker duelTracker;
    private DuelVision duelVision;
    private StringBuilder practiceLog;
    private GestureDescription.StrokeDescription heldStroke;
    private int heldX,heldY;
    private long skillUntil;
    private boolean steering;
    private long requestedAt;
    private int captureInterval=345;
    private int[] duelPixels;
    private long lastDecision;
    private int missedHud;
    private long fullDuelUntil;
    private java.util.List<String> tasks;
    private boolean running,visible,sharing,queued,combatStrip;
    private final Runnable holdTimeout=()->{
        if(running&&heldStroke!=null)finish("战斗取屏超时，已松手");
    };
    private int[] previousExit;
    private int skill,exitChecks;
    private TrialFlow trial;
    private RealmFlow realm;
    private CoinFlow coin;
    private boolean isCoin(){return COIN.equals(tasks.get(0));}
    private RankFlow rank;
    private boolean isRank(){return RANK.equals(tasks.get(0));}
    private RecruitFlow.State recruit;
    private boolean isRecruit(){return RECRUIT.equals(tasks.get(0));}
    private HallFlow hall;
    private boolean isHall(){return HALL.equals(tasks.get(0));}
    private WindowRecovery recovery;
    private boolean isRealm(){return REALM.equals(tasks.get(0));}
    private boolean isTrial(){return TRIAL.equals(tasks.get(0));}
    private boolean isDuel(){return DUEL.equals(tasks.get(0));}
    private boolean isWealth(){return WEALTH.equals(tasks.get(0));}
    private boolean seeking(){return isCoin()?false:isRank()?!rank.entered:isRecruit()?false:isHall()?!hall.entered:isRealm()?!realm.entered:isTrial()?trial.seeking():isDuel()?duel.seeking():isWealth()?wealth.seeking():flow.seeking();}
    private String currentTask(){return taskName(tasks.get(0));}
    private int generation,swipes;
    private final Runnable sync=this::syncPanel;
    private final Runnable timeout=()->{if(running)finish("识别超时，任务已停止");};
    @Override protected void onServiceConnected(){
        if(panel!=null)return;
        panel=new FloatingPanel(this,()->start(false),this::cancel,()->start(true));
        prefs(this).registerOnSharedPreferenceChangeListener(this);
        connected=true;syncPanel();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(panel==null)return;
        main.removeCallbacks(sync);main.postDelayed(sync,90);
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){
        if(COIN.equals(key)||RANK.equals(key)||RECRUIT.equals(key)||HALL.equals(key)||SHOW.equals(key)||REALM.equals(key)||TRIAL.equals(key)||TASK.equals(key)||MARK.equals(key)||GOLD.equals(key)||WEALTH.equals(key)||WEALTH_GOLD.equals(key)||DUEL.equals(key)){
            if(running)cancel();
            syncPanel();if(panel!=null)panel.refresh();
        }
    }
    @Override public void onConfigurationChanged(Configuration cfg){
        super.onConfigurationChanged(cfg);
        if(panel==null)return;
        if(running)cancel();
        panel.close();visible=false;main.postDelayed(sync,240);
    }
    private boolean gameActive(){
        if(getSystemService(KeyguardManager.class).isKeyguardLocked()
                ||!getSystemService(PowerManager.class).isInteractive())return false;
        try{
            AccessibilityNodeInfo root=getRootInActiveWindow();
            if(root==null || !GAME.contentEquals(String.valueOf(root.getPackageName())))return false;
            for(AccessibilityWindowInfo win:getWindows()){
                if(win.isFocused() && win.getType()!=AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY)
                    return win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION && win.getId()==root.getWindowId();
            }
        }catch(RuntimeException e){Log.w(TAG,"Window check failed",e);}
        return false;
    }
    private void syncPanel(){
        if(panel==null)return;
        boolean show=enabled(this,SHOW)&&gameActive();
        if(visible==show)return;
        if(show)panel.show();else {if(running)cancel();panel.close();}
        visible=show;
    }
    private boolean valid(int id){
        if(!running||id!=generation||panel==null)return false;
        if(sharing&&!ShareService.active()){finish("共享已结束，任务停止");return false;}
        if(!enabled(this,SHOW)||!gameActive()||enabled(this,TASK)!=(flow!=null)
                ||enabled(this,COIN)!=(coin!=null)||enabled(this,RANK)!=(rank!=null)||enabled(this,RECRUIT)!=(recruit!=null)||enabled(this,HALL)!=(hall!=null)||enabled(this,REALM)!=(realm!=null)||enabled(this,TRIAL)!=(trial!=null)||enabled(this,WEALTH)!=(wealth!=null)||(flow!=null&&flow.gold!=enabled(this,GOLD))
                ||(wealth!=null&&wealth.gold!=enabled(this,WEALTH_GOLD))||(duel!=null&&!enabled(this,DUEL))){
            cancel();syncPanel();return false;
        }
        return true;
    }
    private void start(boolean practice){
        if(running||!hasSelectedTask(this)||!gameActive()){syncPanel();return;}
        var pending=selected(this);
        if(practice){
            if(!pending.contains(DUEL)||pending.size()!=1)return;
        }else{
            pending.remove(DUEL);
            if(pending.isEmpty()){panel.setStatus(DUEL_NOTE,false);return;}
        }
        if(Build.VERSION.SDK_INT<30&&!ShareService.active()){
            panel.setStatus("请先在助手中开启屏幕共享",false);return;
        }
        recovery=new WindowRecovery();
        running=true;swipes=0;sharing=ShareService.active();
        flow=enabled(this,TASK)?new RaidFlow(enabled(this,GOLD),SystemClock.elapsedRealtime()):null;
        realm=enabled(this,REALM)?new RealmFlow():null;
        coin=enabled(this,COIN)?new CoinFlow():null;
        rank=enabled(this,RANK)?new RankFlow():null;
        recruit=enabled(this,RECRUIT)?new RecruitFlow.State():null;
        hall=enabled(this,HALL)?new HallFlow():null;
        trial=enabled(this,TRIAL)?new TrialFlow():null;
        wealth=enabled(this,WEALTH)?new WealthFlow(enabled(this,WEALTH_GOLD)):null;
        duel=practice?new DuelFlow(true,DuelPolicy.load(prefs(this).getString("duel_policy_v1",null))):null;
        duelTracker=duel==null?null:new DuelHud.Tracker();
        missedHud=0;fullDuelUntil=0;lastDecision=0;captureInterval=345;
        practiceLog=practice?new StringBuilder():null;
        tasks=pending;queued=tasks.size()>1;
        combatStrip=false;previousExit=null;skill=0;exitChecks=0;
        int id=++generation;
        panel.clearMark();
        if(ocr==null)ocr=new RaidOcr();
        if(!practice)main.postDelayed(timeout,isDuel()?DuelFlow.SETUP_TIMEOUT_MS:18000);
        capture(id,null);
    }
    private void capture(int id,Rect prior){
        if(!valid(id))return;
        boolean seeking=seeking();
        panel.clearMark();
        if(seeking)panel.mapPosition();
        if(seeking)panel.setStatus(prior==null?"查找"+currentTask():"正在确认入口…",true);
        if(isDuel()&&duel.checkVillage()&&!combatStrip)panel.setStatus("决斗场 · 核对主城设置",true);
        boolean hide=(isCoin()||isRank()||isRecruit()||isHall()||isRealm()||isTrial()||isWealth()||isDuel())?!combatStrip:seeking||(!flow.watchingBattle()&&!flow.inQueue());
        panel.hideForCapture(hide);
        main.postDelayed(()->{
            if(!valid(id))return;
            if(sharing){
                requestedAt=SystemClock.uptimeMillis();
                ShareService.requestFrame((frame,error)->{
                    if(frame==null){if(valid(id))finish(error);}
                    else recognize(id,prior,frame);
                });
                return;
            }
            if(Build.VERSION.SDK_INT>=30)screenShot(id,prior,false);
            else finish("请先开启屏幕共享");
        },(isDuel()||isRealm())&&combatStrip?0:180);
    }
    @android.annotation.TargetApi(30)
    private void screenShot(int id, Rect prior,boolean retry){
            try{
                requestedAt=SystemClock.uptimeMillis();
                takeScreenshot(Display.DEFAULT_DISPLAY,worker,new TakeScreenshotCallback(){
                    @Override public void onSuccess(ScreenshotResult shot){
                        Bitmap copy=null;
                        try(HardwareBuffer buffer=shot.getHardwareBuffer()){
                            Bitmap gpu=Bitmap.wrapHardwareBuffer(buffer,shot.getColorSpace());
                            if(gpu!=null){
                                try{copy=gpu.copy(Bitmap.Config.ARGB_8888,false);}finally{gpu.recycle();}
                            }
                        }catch(OutOfMemoryError|RuntimeException e){Log.w(TAG,"Screenshot failed",e);}
                        Bitmap frame=copy;
                        main.post(()->recognize(id,prior,frame));
                    }
                    @Override public void onFailure(int reason){
                        main.post(()->{
                            if(!valid(id))return;
                            if(!retry&&(isDuel()||isRealm())&&combatStrip&&reason==ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT){
                                captureInterval=Math.min(460,captureInterval+40);
                                main.postDelayed(()->{if(valid(id))screenShot(id,prior,true);},85);
                            }else finish("截图失败 ("+reason+")，可开启屏幕共享");
                        });
                    }
                });
            }catch(RuntimeException error){if(valid(id))finish("系统不允许截图");}
    }
    private void recognize(int id,Rect prior,Bitmap frame){
        if(!valid(id)){if(frame!=null)frame.recycle();return;}
        panel.hideForCapture(false);
        if(frame==null){finish("无法读取画面，请尝试屏幕共享");return;}
        int width=frame.getWidth(),height=frame.getHeight();
        Rect display=screenBounds(getSystemService(WindowManager.class));
        if(width<=height||display.width()!=width||display.height()!=height){
            frame.recycle();finish("请使用横屏全屏游戏");return;
        }
        long started=SystemClock.uptimeMillis();
        boolean doingCoin=isCoin(),doingRank=isRank(),doingRecruit=isRecruit(),doingHall=isHall(),needsMap=seeking(),doingWealth=isWealth(),doingDuel=isDuel(),doingTrial=isTrial(),doingRealm=isRealm(),checkStreet=doingRealm&&!realm.playing;
        boolean checkHome=doingDuel&&duel.checkVillage(),setup=doingDuel&&duel.setup(),playing=doingDuel&&duel.playing();
        boolean practice=doingDuel&&duel.practice();
        boolean fastDuel=playing&&started>=fullDuelUntil&&width>=1440&&width<height*2.45f;
        DuelHud.Tracker tracker=duelTracker;
        boolean allowPriority=!doingWealth&&tasks.contains(WEALTH)&&needsMap;
        boolean checkHall=doingHall||needsMap&&tasks.contains(HALL);
        boolean canBackOut=!doingCoin&&!doingRank&&!doingRecruit&&!doingHall&&!combatStrip&&!playing&&!practice&&!doingRealm
                &&(!doingWealth||!wealth.observingBattle())
                &&(doingWealth||doingDuel||doingTrial||flow.canBackOut());
        boolean offerAllowed=doingWealth&&wealth.checkOffer(SystemClock.elapsedRealtime());
        worker.execute(()->{
            try{
                if(finder==null)finder=new GlyphFinder(getAssets().open("probes.csv"));
                float scale=Math.min(1f,Math.min((fastDuel?1280f:1440f)/width,720f/height));
                int w=Math.round(width*scale),h=Math.round(height*scale);
                // The single recognition worker owns this buffer. Only points and
                // scores leave the duel reader, never the source pixels.
                if(playing&&(duelPixels==null||duelPixels.length!=w*h))duelPixels=new int[w*h];
                int[] pixels=playing?duelPixels:new int[w*h];
                Bitmap view=Bitmap.createScaledBitmap(frame,w,h,true);
                view.getPixels(pixels,0,w,0,0,w,h);
                if(view!=frame)view.recycle();
                if(doingCoin){
                    var hit=CoinFlow.locate(pixels,w,h);
                    boolean village=hit.scene()!=CoinFlow.Scene.HOME||TaskView.village(finder,pixels,w,h,false).village();
                    frame.recycle();
                    main.post(()->advanceCoin(id,hit,village,width,height,started));
                    return;
                }
                if(doingRank){
                    var hit=RankFlow.locate(pixels,w,h);
                    var scene=hit.scene();
                    var map=scene==RankFlow.Scene.UNKNOWN?TaskView.village(finder,pixels,w,h,true):null;
                    if(needsMap&&map!=null&&map.village()){
                        main.post(()->evaluate(id,prior,frame,map,scale,started));
                    }else{
                        frame.recycle();
                        main.post(()->advanceRank(id,hit,map!=null&&map.village(),width,height,started));
                    }
                    return;
                }
                if(doingRecruit){
                    var action=new RecruitFlow(pixels,w,h).inspect();
                    frame.recycle();
                    main.post(()->advanceRecruit(id,action,width,height,started));
                    return;
                }
                // Handle collection dialogs before generic popup recovery.
                if(checkHall){
                    HallFlow.Detection detection=HallFlow.inspect(pixels,w,h);
                    HallFlow.Screen screen=detection.screen();
                    if(doingHall||screen.listing()){
                        if(needsMap&&screen.page()==HallFlow.Page.UNKNOWN){
                            GlyphFinder.Result village=HallFlow.village(finder,pixels,w,h);
                            main.post(()->evaluate(id,prior,frame,village,scale,started));
                        }else{
                            int[] exit=detection.exit(pixels,w,h);
                            frame.recycle();
                            main.post(()->advanceHall(id,detection,exit,scale,width,height,started));
                        }
                        return;
                    }
                }
                // Inspect the foreground before any task can act on controls behind it.
                boolean raid=!doingRealm&&!doingTrial&&!doingWealth&&!doingDuel;
                WindowRecovery.Hit overlay=WindowRecovery.detect(pixels,w,h,!setup&&!offerAllowed,raid,doingTrial,!doingRealm&&(needsMap||checkHome));
                if(overlay!=null){
                    frame.recycle();
                    main.post(()->recoverWindow(id,overlay,scale,width,height,started));
                    return;
                }

                if(doingRealm){
                    RealmFlow.Frame f=RealmFlow.inspect(pixels,w,h,checkStreet);
                    // The challenge street shows its exit before its sign loads.
                    // A visible X alone never authorizes leaving a realm page.
                    if(f.state()==RealmFlow.State.UNKNOWN&&needsMap){
                        GlyphFinder.Result village=RealmFlow.village(finder,pixels,w,h);
                        main.post(()->evaluate(id,prior,frame,village,scale,started));
                    }else if(f.state()==RealmFlow.State.WAIT&&checkStreet){
                        main.post(()->{
                            if(!valid(id)){frame.recycle();return;}
                            ocr.realmReady(frame,b->{
                                frame.recycle();
                                var found=b==null?f:new RealmFlow.Frame(RealmFlow.State.READY,
                                    Math.round(b.centerX()*scale),Math.round(b.centerY()*scale),0,0,f.sx(),f.sy());
                                advanceRealm(id,found,scale,width,height,started);
                            });
                        });
                    }else{
                        frame.recycle();
                        main.post(()->advanceRealm(id,f,scale,width,height,started));
                    }
                    return;
                }
                if(doingTrial){
                    TrialFlow.Match match=TrialFlow.locate(pixels,w,h);
                    if(!needsMap&&match.scene()==TrialFlow.Scene.UNKNOWN&&canBackOut&&
                            returnPage(id,pixels,w,h,scale,width,height,started)){frame.recycle();return;}
                    if(!needsMap||match.scene()!=TrialFlow.Scene.UNKNOWN){
                        frame.recycle();
                        main.post(()->advanceTrial(id,match,scale,width,height,started));
                        return;
                    }
                }
                if(doingDuel&&!needsMap){
                    frame.recycle();
                    if(duelVision==null)duelVision=new DuelVision(getAssets().open("duel.csv"));
                    boolean village=checkHome&&finder.find(pixels,w,h).village();
                    boolean allowFight=playing&&(!practice||duelVision.practice(pixels,w,h));
                    DuelHud hud=allowFight?tracker.inspectFrame(pixels,w,h,practice):null;
                    DuelVision.Scene scene=hud==null&&!practice?duelVision.inspect(pixels,w,h,setup,playing,village):DuelVision.NONE;
                    if((checkHome||(!setup&&canBackOut))&&!village&&scene.kind==DuelVision.Kind.NONE&&returnPage(id,pixels,w,h,scale,width,height,started))return;
                    main.post(()->advanceDuel(id,scene,village,hud,scale,width,height,started,practice&&allowFight));
                    return;
                }
                if(doingWealth||allowPriority){
                    WealthHud hud=WealthHud.inspect(pixels,w,h);
                    WealthLobby lobby=WealthLobby.inspect(hud.active||hud.reward?null:pixels,w,h);
                    if(doingWealth&&!needsMap&&canBackOut&&!lobby.visible&&!hud.active&&!hud.reward&&
                            returnPage(id,pixels,w,h,scale,width,height,started)){frame.recycle();return;}
                    if((doingWealth&&!needsMap)||lobby.visible||hud.active||hud.reward){
                        frame.recycle();
                        int[] exit=lobby.settled?LobbyExit.locate(pixels,w,h):null;
                        if(offerAllowed&&!hud.active&&!hud.reward&&!lobby.visible){
                            Bitmap modal=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
                            main.post(()->{
                                if(!valid(id)){modal.recycle();return;}
                                ocr.offer(modal,pixels,w,h,result->{
                                    modal.recycle();
                                    advanceWealth(id,lobby,hud,result,exit,scale,width,height,started);
                                });
                            });
                        }else main.post(()->advanceWealth(id,lobby,hud,null,exit,scale,width,height,started));
                        return;
                    }
                }
                if(!doingTrial&&!doingWealth&&!doingDuel){
                    RaidSigns signs=RaidSigns.inspect(pixels,w,h);
                    RaidLobby lobby=RaidLobby.inspect(pixels,w,h);
                    BattleHud hud=BattleHud.inspect(pixels,w,h);
                    if(!needsMap&&canBackOut&&!lobby.visible&&hud.state==BattleHud.UNKNOWN&&signs.kind==RaidSigns.NONE&&
                            returnPage(id,pixels,w,h,scale,width,height,started)){frame.recycle();return;}
                    if(!needsMap||lobby.visible||hud.state!=BattleHud.UNKNOWN||signs.kind!=RaidSigns.NONE){
                        int[] exit=lobby.visible&&lobby.remaining==0?LobbyExit.locate(pixels,w,h):null;
                        frame.recycle();
                        main.post(()->advance(id,lobby,hud,signs,exit,scale,width,height,started));
                        return;
                    }
                }
                GlyphFinder.Result result=doingTrial?TrialFlow.village(finder,pixels,w,h):finder.find(pixels,w,h);
                if(needsMap&&!result.village()&&returnPage(id,pixels,w,h,scale,width,height,started)){frame.recycle();return;}
                main.post(()->evaluate(id,prior,frame,result,scale,started));
            }catch(Exception|OutOfMemoryError e){
                Log.w(TAG,"Probe check failed",e);
                frame.recycle();
                main.post(()->{if(valid(id))finish("画面处理异常，已停止");});
            }
        });
    }
    private boolean returnPage(int id,int[] pixels,int w,int h,float scale,int width,int height,long started){
        WindowRecovery.Hit page=WindowRecovery.page(pixels,w,h);
        if(page==null)return false;
        main.post(()->recoverWindow(id,page,scale,width,height,started));
        return true;
    }
    private void recoverWindow(int id,WindowRecovery.Hit hit,float scale,int w,int h,long started){
        if(!valid(id))return;
        if(heldStroke!=null){
            releasePointer(id,()->capture(id,null));
            return;
        }
        previousExit=null;swipes=0;
        if(isRealm())realm.interrupted();
        else if(isTrial())trial.interrupted();
        else if(isWealth())wealth.interrupted();
        else if(isDuel())duel.interrupted();
        else flow.interrupted();
        panel.setStatus(currentTask()+" · 核对"+hit.label(),true);
        if(SystemClock.uptimeMillis()-started>1700||!recovery.confirm(hit,SystemClock.elapsedRealtime())){
            main.postDelayed(()->capture(id,null),360);
            return;
        }
        if(isRealm()){finish("秘境 · 请手动处理"+hit.label()+"后重试");return;}
        if(recovery.blocked()){finish("窗口反复出现，请手动关闭后再试");return;}
        Log.i(TAG,"recover "+currentTask()+" "+hit);
        touch(id,Math.round(hit.x()/scale),Math.round(hit.y()/scale),w,h,started,()->{
            if(seeking()){
                main.removeCallbacks(timeout);
                main.postDelayed(timeout,23000);
            }
            panel.setStatus("重新识别"+currentTask(),true);
            main.postDelayed(()->capture(id,null),850);
        });
    }
    private void advanceRealm(int id,RealmFlow.Frame f,float scale,int w,int h,long started){
        if(!valid(id)||!isRealm())return;
        recovery.clear();
        long now=SystemClock.elapsedRealtime();
        if(realm.substitute(f,now)){
            int x=Math.round(w/2f+556*f.sx()/scale),y=Math.round(h/2f+470*f.sy()/scale);
            panel.setStatus("秘境 · 受击替身",true);
            Runnable escape=()->{
                if(!valid(id)||!isRealm()||!unchanged(x,y,w,h))return;
                if(panel.covers(x,y)){finish("请移开遮挡替身的悬浮窗");return;}
                Log.i(TAG,"realm substitute hp="+f.hp());
                stroke(id,x,y,x,y,72,()->nextRealmFrame(id));
            };
            if(heldStroke!=null)releasePointer(id,escape);
            else escape.run();
            return;
        }
        if(skillUntil!=0&&heldStroke!=null&&
                (f.state()==RealmFlow.State.BATTLE||f.state()==RealmFlow.State.UNKNOWN)){
            // Skill effects can hide the HUD. Explicit results still release immediately.
            realm.observe(f,now);
            long left=skillUntil-SystemClock.uptimeMillis();
            if(left>500)nextRealmFrame(id);
            else main.postDelayed(()->{
                if(valid(id)&&heldStroke!=null&&skillUntil!=0){
                    Log.i(TAG,"realm hold complete");
                    releasePointer(id,()->nextRealmFrame(id));
                }
            },Math.max(0,left-16));
            return;
        }
        if(heldStroke!=null&&f.state()!=RealmFlow.State.BATTLE){
            releasePointer(id,()->advanceRealm(id,f,scale,w,h,started));
            return;
        }
        boolean wasLoading=realm.loadingTeam();
        boolean first=!realm.entered,act=realm.act(f,now);
        if(!wasLoading&&realm.loadingTeam())extendTimeout();
        if(realm.waitExpired(now)){
            finish(realm.loadingTeam()?"秘境 · 等待加载已满 5 分钟，请检查队伍和网络":"秘境 · 未识别当前页面，请核对后重试");return;
        }
        RealmFlow.Frame target=realm.retryTarget(f);
        if(f.state()==RealmFlow.State.FAILED)combatStrip=false;
        if(!realm.playing&&f.state()!=RealmFlow.State.UNKNOWN)panel.roomPosition();
        if(first&&realm.entered)extendTimeout();
        if(realm.returned){
            finish(realm.sawPrize?"秘境奖励已结算，已返回房间":"已返回房间，请核对免费奖励");return;
        }
        if(realm.ended(now)){finish("未确认秘境结算结果，请检查页面");return;}
        if(realm.settling){
            combatStrip=false;
            panel.setStatus(switch(f.state()){
                case CARDS -> "等待免费翻牌，保留道具";
                case PRIZE -> "确认秘境奖励";
                default -> "等待返回秘境房间";
            },true);
            if(act&&f.state()==RealmFlow.State.PRIZE&&SystemClock.uptimeMillis()-started<900){
                touch(id,Math.round(f.x()/scale),Math.round(f.y()/scale),w,h,started,
                    ()->main.postDelayed(()->capture(id,null),1000));
            }else main.postDelayed(()->capture(id,null),500);
            return;
        }
        Log.i(TAG,"realm="+f.state()+" act="+act+" direction="+f.vx()+","+f.vy());
        if(f.state()==RealmFlow.State.BATTLE){
            if(!combatStrip){combatStrip=true;panel.combatPosition();extendTimeout();}
            var move=realm.move(f,now);
            panel.setStatus(switch(move.mode()){
                case SEARCH -> "秘境 · 搜索敌人";
                case CHASE -> "秘境 · 追击中";
                case SEAL -> "秘境 · 前往蓝色封印";
                case STAND -> "秘境 · 踩住机关";
                case BLACK -> "阴炎 · 左跑取黑色";
                case WHITE -> "阳炎 · 右跑取白色";
                case CLOSE -> move.key()==RealmFlow.Key.ULTIMATE?"秘境 · 释放奥义":move.key()==RealmFlow.Key.PUNCH?"秘境 · 长按普攻":
                        move.duration()==RealmFlow.SECOND_HOLD_MS?"秘境 · 二技能长按7秒":move.duration()>500?"秘境 · 长按技能":"秘境 · 释放技能";
            },true);
            if(move.mode()==RealmFlow.Mode.STAND){
                if(heldStroke!=null)releasePointer(id,()->nextRealmFrame(id));
                else nextRealmFrame(id);
                return;
            }
            float sx=f.sx()/scale,sy=f.sy()/scale;
            Runnable actNow=()->realmCombo(id,w,h,sx,sy,started,move);
            if(move.mode()==RealmFlow.Mode.CLOSE&&heldStroke!=null)releasePointer(id,()->main.postDelayed(actNow,45));
            else actNow.run();
            return;
        }
        panel.setStatus(switch(target.state()){
            case FAILED -> "秘境 · 失败后重试";
            case FULL -> "队伍已满，等待队友准备";
            case STREET -> "进入秘境探险";
            case SYSTEM_MATCH,REMATCH -> "秘境 · 系统匹配";
            case READY -> "秘境 · 准备";
            case START -> target!=f?"秘境 · 重新出战":"队友均已准备，核对出战";
            case UNKNOWN -> realm.loadingTeam()?"等待队友加载 · "+realm.waitingSeconds(now)+" 秒":
                    realm.playing?"等待战斗画面":"秘境 · 等待页面显示";
            default -> "等待组队或加载";
        },true);
        if(!act||SystemClock.uptimeMillis()-started>1300){
            main.postDelayed(()->capture(id,null),300);return;
        }
        touch(id,Math.round(target.x()/scale),Math.round(target.y()/scale),w,h,started,
            ()->main.postDelayed(()->capture(id,null),800));
    }
    private void nextRealmFrame(int id){
        long delay=sharing?0:Math.max(0,captureInterval-(SystemClock.uptimeMillis()-requestedAt));
        main.postDelayed(()->capture(id,null),delay);
    }
    private void realmCombo(int id,int w,int h,float sx,float sy,long started,RealmFlow.Move move){
        if(!valid(id)||!isRealm())return;
        if(SystemClock.uptimeMillis()-started>400){
            if(heldStroke!=null)releasePointer(id,()->nextRealmFrame(id));
            else nextRealmFrame(id);
            return;
        }
        if(move.mode()!=RealmFlow.Mode.CLOSE){
            int x=Math.round(w/2f-950*sx),y=Math.round(h/2f+322*sy);
            int ex=x+(int)(195*sx*move.x()),ey=y+(int)(195*sy*move.y());
            if(!unchanged(ex,ey,w,h)||!unchanged(x,y,w,h))return;
            if(panel.covers(x,y)||panel.covers(ex,ey)){finish("请移开遮挡摇杆的悬浮窗");return;}
            // Continue only the joystick. No second finger during search or chase.
            Log.i(TAG,"realm move="+move.mode()+" stick=true attacks=0");
            pointer(id,x,y,ex,ey,heldStroke==null?50:85,true,()->nextRealmFrame(id));
            return;
        }
        if(heldStroke!=null){releasePointer(id,()->nextRealmFrame(id));return;}
        RealmFlow.Key key=move.key();
        int tx=Math.round(w/2f+(key.x-1320)*sx),ty=Math.round(h/2f+(key.y-608)*sy);
        if(!unchanged(tx,ty,w,h))return;
        if(panel.covers(tx,ty)){finish("请把悬浮窗移出技能区");return;}
        Log.i(TAG,"realm move=CLOSE key="+key+" duration="+move.duration());
        if(move.duration()>500){
            skillUntil=SystemClock.uptimeMillis()+move.duration();
            pointer(id,tx,ty,tx,ty,80,true,()->nextRealmFrame(id));
            main.removeCallbacks(holdTimeout);
            main.postDelayed(holdTimeout,move.duration()+950);
        }else stroke(id,tx,ty,tx,ty,move.duration(),()->nextRealmFrame(id));
    }
    private void advanceCoin(int id,CoinFlow.Detection hit,boolean village,int w,int h,long started){
        if(!valid(id)||!isCoin())return;
        Runnable again=()->capture(id,null);
        var scene=village&&SystemClock.uptimeMillis()-started<850?hit.scene():CoinFlow.Scene.UNKNOWN;
        var step=coin.next(scene);
        if(step==CoinFlow.Step.WAIT){
            panel.setStatus("铜币招财 · 核对免费次数",true);
            main.postDelayed(again,320);
            return;
        }
        if(step==CoinFlow.Step.DONE){
            completeTask(id,coin.taps==0?"铜币招财无免费次数":"已免费招财 "+coin.taps+" 次");
            return;
        }
        boolean open=step==CoinFlow.Step.OPEN,free=step==CoinFlow.Step.FREE;
        int x=hit.bounds().tapX(open?464:free?599:805,w);
        int y=hit.bounds().tapY(open?26:free?346:69,h);
        if(panel.covers(x,y)){finish("请移开遮挡招财的悬浮窗");return;}
        touch(id,x,y,w,h,started,()->main.postDelayed(again,1200));
    }
    private void advanceRank(int id,RankFlow.Detection hit,boolean village,int w,int h,long started){
        if(!valid(id)||!isRank())return;
        Runnable again=()->capture(id,null);
        if(SystemClock.uptimeMillis()-started>900){
            rank.next(RankFlow.Scene.UNKNOWN,false);
            again.run();
            return;
        }
        var step=rank.next(hit.scene(),village);
        if(step==RankFlow.Step.DONE){
            completeTask(id,rank.sent?"排行榜点赞完成，已返回主城":"排行榜已赞或不可点赞，已返回主城");
            return;
        }
        if(step==RankFlow.Step.WAIT){
            panel.setStatus(rank.closing?"确认返回主城":rank.sent?"核对点赞结果":"核对本服个人战力榜第一名",true);
            main.postDelayed(again,350);
            return;
        }
        boolean like=step==RankFlow.Step.LIKE;
        int x=hit.bounds().tapX(like?818:924,w),y=hit.bounds().tapY(like?116:18,h);
        if(panel.covers(x,y)){finish("请移开遮挡排行榜的悬浮窗");return;}
        touch(id,x,y,w,h,started,()->main.postDelayed(again,950));
    }
    private void advanceRecruit(int id,RecruitFlow.Action seen,int w,int h,long started){
        if(!valid(id)||!isRecruit())return;
        Runnable again=()->capture(id,null);
        if(SystemClock.uptimeMillis()-started>900){
            recruit.stable(RecruitFlow.Action.UNKNOWN);
            again.run();
            return;
        }
        var action=recruit.next(seen);
        if(!recruit.stable(action)||action==RecruitFlow.Action.UNKNOWN){
            panel.setStatus(recruit.status(),true);
            main.postDelayed(again,300);
            return;
        }
        if(action==RecruitFlow.Action.DONE){
            finish("招募页已关闭，已返回主城");
            return;
        }
        if(action==RecruitFlow.Action.SCROLL){
            if(!recruit.allowScroll()){finish("没有找到普通招募");return;}
            int x=w*135/1440;
            if(!unchanged(x,h/2,w,h))return;
            panel.hideForCapture(true);
            stroke(id,x,h*81/100,x,h*32/100,420,()->main.postDelayed(again,850));
            return;
        }

        int x=action.tapX(w),y=action.tapY(h);
        if(panel.covers(x,y)){finish("请移开遮挡招募的悬浮窗");return;}
        touch(id,x,y,w,h,started,()->{
            recruit.sent(action);
            if(action.draw()){
                main.removeCallbacks(timeout);
                main.postDelayed(timeout,45000);
            }
            main.postDelayed(again,1050);
        });
    }
    private void advanceHall(int id,HallFlow.Detection detection,int[] exit,float scale,int w,int h,long started){
        if(!valid(id)||hall==null)return;
        if(!isHall())java.util.Collections.swap(tasks,0,tasks.indexOf(HALL));
        if(!hall.entered)extendTimeout();
        if(SystemClock.uptimeMillis()-started>1200){capture(id,null);return;}
        HallFlow.Step step=hall.next(detection.screen());
        panel.setStatus(step.note(),true);
        switch(step.action()){
            case STOP -> finish(step.note());
            case DONE -> afterTask(id,step.note(),exit,scale,w,h,started);
            case WAIT -> main.postDelayed(()->capture(id,null),320);
            default -> {
                int x=Math.round(detection.tapX(step.x(),Math.round(w*scale))/scale);
                int y=Math.round(detection.tapY(step.y(),Math.round(h*scale))/scale);
                if(panel.covers(x,y)){finish("请移开遮挡集合所的悬浮窗");return;}
                touch(id,x,y,w,h,started,()->main.postDelayed(()->capture(id,null),850));
            }
        }
    }
    private void advanceTrial(int id,TrialFlow.Match match,float scale,int width,int height,long started){
        if(!valid(id)||!isTrial())return;
        recovery.clear();
        TrialFlow.Scene action=trial.next(match.scene());
        Log.i(TAG,"trial="+match.scene()+" action="+action);
        if(action==TrialFlow.Scene.CLEARED){finish("生存挑战已通关");return;}
        if(action==TrialFlow.Scene.FINISHED){finish("扫荡已停止，请核对关卡进度");return;}
        if(action==TrialFlow.Scene.UNKNOWN){
            panel.setStatus(match.scene()==TrialFlow.Scene.RUNNING?"生存挑战扫荡中":"核对生存挑战页面",true);
            main.postDelayed(()->capture(id,null),420);
            return;
        }
        extendTimeout();
        touch(id,Math.round(match.x()/scale),Math.round(match.y()/scale),width,height,started,()->{

            panel.setStatus("生存挑战 · 等待游戏响应",true);
            main.postDelayed(()->capture(id,null),1100);
        });
    }
    private void advance(int id,RaidLobby lobby,BattleHud hud,RaidSigns signs,int[] exit,
                         float scale,int width,int height,long started){
        if(!valid(id)||flow==null||isWealth()||isDuel())return;
        recovery.clear();
        if(flow.seeking())extendTimeout();
        RaidFlow.Step step=flow.next(SystemClock.elapsedRealtime(),lobby,hud,signs);
        Log.i(TAG,"scene="+signs.kind+" remaining="+lobby.remaining+" boost="+lobby.boosted+
                " auto="+hud.state+" action="+step.action+" "+step.note+" ms="+(SystemClock.uptimeMillis()-started));
        if(step.action==RaidFlow.Action.STOP){
            if(!flow.completed()){finish(step.note);return;}
            afterTask(id,step.note,exit,scale,width,height,started);
            return;
        }
        panel.setStatus(step.note,true);
        Runnable again=()->main.postDelayed(()->capture(id,null),step.delay);
        if(!step.touch()){again.run();return;}
        touch(id,Math.round(step.x/scale),Math.round(step.y/scale),width,height,started,again);
    }
    private void advanceWealth(int id,WealthLobby lobby,WealthHud hud,WealthOffer offer,int[] exit,
                               float scale,int width,int height,long started){
        if(!valid(id)||wealth==null)return;
        recovery.clear();
        if(wealth.seeking()){
            if(!lobby.visible){finish("请从主城或丰饶之间页面开始");return;}
            if(!isWealth())java.util.Collections.swap(tasks,0,tasks.indexOf(WEALTH));
            extendTimeout();
        }
        WealthFlow.Step step=wealth.next(SystemClock.elapsedRealtime(),lobby,hud,offer,
                Math.round(width*scale),Math.round(height*scale));
        Log.i(TAG,"wealth="+lobby.remaining+" battle="+hud.active+" reward="+hud.reward+
                " action="+step.action+" "+step.note+" ms="+(SystemClock.uptimeMillis()-started));
        if(step.action==WealthFlow.Action.STOP){
            if(wealth.completed())afterTask(id,step.note,exit,scale,width,height,started);
            else finish(step.note);
            return;
        }
        panel.setStatus(step.note,true);
        if(step.action==WealthFlow.Action.BURST){
            if(!combatStrip){panel.combatPosition();combatStrip=true;}
            burst(id,hud,scale,width,height,started,0);
            return;
        }
        combatStrip=false;
        Runnable again=()->main.postDelayed(()->capture(id,null),step.delay);
        if(step.action==WealthFlow.Action.WAIT){again.run();return;}
        touch(id,Math.round(step.x/scale),Math.round(step.y/scale),width,height,started,again);
    }
    private void duelLog(String entry){
        Log.i(TAG,entry);
        if(practiceLog!=null&&practiceLog.length()>=160000){
            int cut=practiceLog.indexOf("\n",40000);
            practiceLog.delete(0,cut<0?practiceLog.length():cut+1);
        }
        if(practiceLog!=null)
            practiceLog.append('@').append(SystemClock.elapsedRealtime()).append(' ').append(entry).append('\n');
    }
    private void savePractice(){
        StringBuilder log=practiceLog;
        practiceLog=null;
        if(log==null||log.indexOf(" hp=")<0)return;
        // Only structured practice readings and completed gestures. No bitmaps,
        // audio, player names or access to shared photos and recordings.
        worker.execute(()->{
            try{
                java.io.File dir=getExternalFilesDir("practice");
                if(dir==null)return;
                java.io.File slot=null;
                for(int i=0;i<8;i++){
                    java.io.File f=new java.io.File(dir,"practice-"+i+".log");
                    if(!f.exists()){slot=f;break;}
                    if(slot==null||f.lastModified()<slot.lastModified())slot=f;
                }
                try(var stream=new java.io.FileOutputStream(slot)){
                    stream.write(log.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }catch(java.io.IOException|RuntimeException e){Log.w(TAG,"Practice history unavailable",e);}
        });
    }
    private void advanceDuel(int id,DuelVision.Scene scene,boolean village,DuelHud hud,
                             float scale,int width,int height,long started,boolean practiceVisible){
        if(!valid(id)||!isDuel())return;
        recovery.clear();
        long decision=SystemClock.uptimeMillis();
        long interval=lastDecision==0?0:decision-lastDecision;
        lastDecision=decision;
        if(hud!=null)missedHud=0;
        else if(decision>=fullDuelUntil&&(duel.practice()||combatStrip)&&++missedHud>=3){
            fullDuelUntil=decision+1600;
            missedHud=0;
        }
        DuelFlow.Step step=duel.next(SystemClock.elapsedRealtime(),scene,village,hud,Math.round(width*scale),practiceVisible);
        duelLog("duel="+(duel.practice()?"PRACTICE":scene.kind)+" "+step.action+" "+step.note+
                " captureMs="+(started-requestedAt)+" intervalMs="+interval+" ms="+(decision-started)+(hud==null?"":" "+hud+" scale="+hud.scale+" "+duel.trace())
                +" updates="+duel.policy().updates()+" samples="+duel.policy().samples());
        Runnable dispatch=()->dispatchDuel(id,step,hud,scale,width,height,started);
        boolean continuing=step.command!=null&&(steering?step.command.end!=null:
                step.command.action==DuelCombat.Action.HOLD);
        if(heldStroke!=null&&!continuing){
            releasePointer(id,dispatch);
        }else dispatch.run();
    }
    private void dispatchDuel(int id,DuelFlow.Step step,DuelHud hud,float scale,int width,int height,long started){
        if(step.action==DuelFlow.Action.STOP){
            if(duel.completed())completeTask(id,step.note);else finish(step.note);
            return;
        }
        panel.setStatus(step.note,true);
        if(hud!=null&&!combatStrip){panel.duelPosition();combatStrip=true;}
        // Count time spent waiting for the platform to deliver the screenshot
        // toward the interval. Screen sharing doesn't have this restriction.
        Runnable again=()->{
            long gap=sharing?0:combatStrip?captureInterval-(SystemClock.uptimeMillis()-requestedAt):
                    370-(SystemClock.uptimeMillis()-started)-180;
            // Shared frames are already paced by the display and recognition worker.
            long delay=sharing&&hud!=null&&step.action==DuelFlow.Action.WAIT?0:step.delay;
            main.postDelayed(()->capture(id,null),Math.max(delay,gap));
        };
        if(step.action==DuelFlow.Action.WAIT){again.run();return;}
        int x=Math.round(step.x/scale),y=Math.round(step.y/scale);
        if(step.action==DuelFlow.Action.SWIPE){
            int end=Math.round(step.endY/scale);
            if(!unchanged(x,y,width,height)||!unchanged(x,end,width,height))return;
            if(SystemClock.uptimeMillis()-started>1600){finish("设置画面已变化，已停止");return;}
            panel.hideForCapture(true);
            main.postDelayed(()->{
                if(!valid(id)||!unchanged(x,end,width,height))return;
                stroke(id,x,y,x,end,580,()->{panel.hideForCapture(false);again.run();});
            },90);
        }else if(step.action==DuelFlow.Action.COMBAT){
            DuelCombat.Command c=step.command;
            int ex=c.end==null?x:Math.round(c.end.x/scale),ey=c.end==null?y:Math.round(c.end.y/scale);
            Rect bounds=screenBounds(getSystemService(WindowManager.class));
            if(bounds.width()!=width||bounds.height()!=height){
                finish("显示区域变化，任务已停止");return;
            }
            if(!bounds.contains(x,y)||!bounds.contains(ex,ey)){
                duelLog("duel input rejected "+c.action+" at="+c.at+" end="+c.end);
                duel.dropped();
                panel.setStatus("重新定位战斗按键",true);
                if(heldStroke!=null)releasePointer(id,again);
                else again.run();
                return;
            }
            if(panel.covers(x,y)||panel.covers(ex,ey)){finish("请将悬浮窗移出战斗按键区");return;}
            if(SystemClock.uptimeMillis()-started>460){
                Log.i(TAG,"duel input stale "+c.action);
                duel.dropped();
                panel.setStatus("重新识别战斗画面",true);
                if(heldStroke!=null)releasePointer(id,again);
                else again.run();
                return;
            }
            // Only a substitution counter can schedule a second skill here.
            boolean counter=c.action==DuelCombat.Action.SUBSTITUTE&&c.follow!=null&&c.follow.action==DuelCombat.Action.SKILL;
            if(counter&&c.validTarget(hud)&&c.follow.validTarget(hud)){
                int sx=Math.round(c.follow.at.x/scale),sy=Math.round(c.follow.at.y/scale);
                if(bounds.contains(sx,sy)&&!panel.covers(sx,sy)){
                    Path first=new Path(),second=new Path();
                    first.moveTo(x,y);
                    second.moveTo(sx,sy);
                    int delay=DuelCombat.LANDING_MS;
                    var batch=new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(first,0,c.duration))
                            .addStroke(new GestureDescription.StrokeDescription(second,delay,c.follow.duration));
                    panel.setStatus("替身接技能",true);
                    sendGesture(id,batch.build(),()->{
                        long end=SystemClock.elapsedRealtime();
                        duel.executed(end-delay-c.follow.duration+c.duration,c);
                        duel.executed(end,c.follow);
                        duelLog("duel input completed "+c.action+" -> "+c.follow.action+" delay="+delay);
                        again.run();
                    });
                    return;
                }
            }
            Runnable executed=()->{
                duel.executed(SystemClock.elapsedRealtime(),c);
                duelLog("duel input completed "+c.action+" at="+c.at+" end="+c.end);
                if(c.follow!=null&&SystemClock.uptimeMillis()-started<=335&&heldStroke==null
                        &&c.follow.at==hud.punch&&hud.self!=null&&hud.enemy!=null
                        &&(hud.pose==DuelPose.State.VISIBLE||hud.pose==DuelPose.State.HIGH
                        &&(c.action==DuelCombat.Action.AIR_CHASE||c.action==DuelCombat.Action.TURN))){
                    int px=Math.round(hud.punch.x/scale),py=Math.round(hud.punch.y/scale);
                    if(!valid(id)||!unchanged(px,py,width,height))return;
                    if(!panel.covers(px,py)){
                        Log.i(TAG,"duel link "+c.action+" -> PUNCH ms="+(SystemClock.uptimeMillis()-started));
                        pressPunch(id,c.follow,px,py,()->{
                            duel.executed(SystemClock.elapsedRealtime(),c.follow);
                            duelLog("duel input completed PUNCH at="+c.follow.at+" linked="+c.action);
                            again.run();
                        });
                        return;
                    }
                }
                again.run();
            };
            if(c.action==DuelCombat.Action.PUNCH||c.action==DuelCombat.Action.HOLD){
                pressPunch(id,c,x,y,executed);
            }else if(c.end!=null){
                steer(id,c,x,y,ex,ey,executed);
            }else if(!c.validTarget(hud)){
                duel.dropped();again.run();
            }else if(c.action==DuelCombat.Action.SKILL&&c.aimFrom!=null){
                int ax=Math.round(c.aimFrom.x/scale),ay=Math.round(c.aimFrom.y/scale);
                int bx=Math.round(c.aimTo.x/scale),by=Math.round(c.aimTo.y/scale);
                if(!bounds.contains(ax,ay)||!bounds.contains(bx,by)||panel.covers(ax,ay)||panel.covers(bx,by)){
                    duel.dropped();again.run();return;
                }
                Path direction=new Path(),key=new Path();
                direction.moveTo(ax,ay);direction.lineTo(bx,by);
                key.moveTo(x,y);
                duelLog("duel skill aim "+c.aimFrom+" -> "+c.aimTo);
                sendGesture(id,new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(direction,0,95+c.duration))
                        .addStroke(new GestureDescription.StrokeDescription(key,85,c.duration))
                        .build(),executed);
            }else stroke(id,x,y,ex,ey,c.duration,executed);
        }else touch(id,x,y,width,height,started,again);
    }
    // Android keeps the same pointer down between continued strokes. A
    // continuation must start exactly at the prior path, not a jittered
    // button center. Limit how long we wait for a fresh frame while held.
    private void pressPunch(int id,DuelCombat.Command command,int x,int y,Runnable done){
        if(command.action==DuelCombat.Action.HOLD&&heldStroke==null){finish("普攻已中断，已停手");return;}
        steering=false;
        pointer(id,x,y,x,y,command.duration,true,done);
    }
    private void steer(int id,DuelCombat.Command command,int x,int y,int ex,int ey,Runnable done){
        // Drive to the edge quickly, spend the rest of the interval at full
        // deflection, and keep steering from there on the next distant frame.
        steering=true;
        if(command.keepMoving()&&heldStroke!=null&&Math.abs(heldX-ex)<=1&&heldY==ey){
            pointer(id,ex,ey,ex,ey,command.duration,true,done);
            return;
        }
        int ramp=command.keepMoving()?38:55;
        pointer(id,x,y,ex,ey,ramp,true,()->pointer(id,ex,ey,ex,ey,
                command.duration-ramp,command.keepMoving(),done));
    }
    private void pointer(int id,int x,int y,int ex,int ey,int duration,boolean keep,Runnable done){
        Path path=new Path();
        int fromX=heldStroke==null?x:heldX,fromY=heldStroke==null?y:heldY;
        path.moveTo(fromX,fromY);
        // A stationary continued path has no DOWN, MOVE or UP to dispatch.
        // Alternate one pixel within the button to generate a real MOVE.
        if(keep&&ex==fromX&&ey==fromY)ex++;
        if(ex!=fromX||ey!=fromY)path.lineTo(ex,ey);
        var next=heldStroke==null?new GestureDescription.StrokeDescription(path,0,duration,keep)
                :heldStroke.continueStroke(path,0,duration,keep);
        heldStroke=keep?next:null;heldX=ex;heldY=ey;
        main.removeCallbacks(holdTimeout);
        if(keep)main.postDelayed(holdTimeout,duration+950);
        sendStroke(id,next,done);
    }
    private void releasePointer(int id,Runnable done){
        skillUntil=0;
        pointer(id,heldX,heldY,heldX,heldY,16,false,done);
    }
    private void afterTask(int id,String message,int[] exit,float scale,int width,int height,long started){
        if(tasks.size()==1){completeTask(id,message);return;}
        if(++exitChecks>6){finish(currentTask()+"已结束，请返回主城再开始");return;}
        if(previousExit==null||exit==null||Math.abs(previousExit[0]-exit[0])>6||
                Math.abs(previousExit[1]-exit[1])>6){
            previousExit=exit;
            panel.setStatus("核对次数，准备返回主城",true);
            main.postDelayed(()->capture(id,null),490);
            return;
        }
        touch(id,Math.round(exit[0]/scale),Math.round(exit[1]/scale),width,height,started,
                ()->completeTask(id,message));
    }
    private void completeTask(int id,String message){
        if(tasks.size()==1){
            finish(queued?"已完成全部勾选任务":message);
            return;
        }
        tasks.remove(0);
        combatStrip=false;swipes=0;previousExit=null;exitChecks=0;
        panel.setStatus("返回主城 · "+currentTask(),true);
        main.removeCallbacks(timeout);main.postDelayed(timeout,isDuel()?DuelFlow.SETUP_TIMEOUT_MS:23000);
        main.postDelayed(()->capture(id,null),1600);
    }
    private boolean unchanged(int x,int y,int width,int height){
        Rect bounds=screenBounds(getSystemService(WindowManager.class));
        if(bounds.width()!=width||bounds.height()!=height||!bounds.contains(x,y)){
            finish("显示区域变化，任务已停止");return false;
        }
        return true;
    }
    private void burst(int id,WealthHud hud,float scale,int width,int height,long started,int index){
        if(!valid(id))return;
        // One short burst per fresh frame. Never enqueue a long gesture behind a dialog.
        if(index>=4||SystemClock.uptimeMillis()-started>710){
            main.postDelayed(()->capture(id,null),55);return;
        }
        int[] point=WealthFlow.point(hud,skill++);
        int x=Math.round(point[0]/scale),y=Math.round(point[1]/scale);
        if(!unchanged(x,y,width,height))return;
        if(panel.covers(x,y)){finish("请将悬浮窗移出技能区");return;}
        gesture(id,x,y,43,()->main.postDelayed(()->burst(id,hud,scale,width,height,started,index+1),65));
    }
    private void touch(int id,int x,int y,int width,int height,long started,Runnable done){
        panel.hideForCapture(true);
        main.postDelayed(()->{
            if(!valid(id)||!unchanged(x,y,width,height))return;
            if(SystemClock.uptimeMillis()-started>2000){finish("画面确认超时，已停止");return;}
            gesture(id,x,y,65,()->{panel.hideForCapture(false);done.run();});
        },90);
    }
    private void gesture(int id,int x,int y,int duration,Runnable done){
        stroke(id,x,y,x,y,duration,done);
    }
    private void stroke(int id,int x,int y,int ex,int ey,int duration,Runnable done){
        Path path=new Path();path.moveTo(x,y);
        if(x!=ex||y!=ey)path.lineTo(ex,ey);
        sendStroke(id,new GestureDescription.StrokeDescription(path,0,duration),done);
    }
    private void sendStroke(int id,GestureDescription.StrokeDescription stroke,Runnable done){
        sendGesture(id,new GestureDescription.Builder().addStroke(stroke).build(),done);
    }
    private void sendGesture(int id,GestureDescription gesture,Runnable done){
        boolean sent=dispatchGesture(gesture,new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription g){
                if(valid(id))done.run();
            }
            @Override public void onCancelled(GestureDescription g){
                if(valid(id))finish("系统取消了操作，已停止");
            }
        },main);
        if(!sent&&running)finish("系统未接受操作");
    }
    private void extendTimeout(){
        main.removeCallbacks(timeout);
        if(duel!=null&&duel.practice())return;
        main.postDelayed(timeout,isRank()?25000L:isHall()?240000L:isRealm()?900000L:isTrial()?100000L:isDuel()?550000L:isWealth()?220000L:28*60*1000L);
    }
    private void evaluate(int id,Rect prior,Bitmap frame,GlyphFinder.Result result,float scale,long started){
        if(!valid(id)){frame.recycle();return;}
        recovery.clear();
        int width=frame.getWidth(),height=frame.getHeight();
        GlyphFinder.Hit p=isRank()?result.rank:isHall()?result.hall:isRealm()?result.challenge:isTrial()?result.trial:isDuel()?result.duel:isWealth()?result.wealth:result.raid;
        Log.i(TAG,"source="+(sharing?"share":"system")+" "+currentTask()+"="+p+" map="+result.landmarks);
        if(isRank()?result.rankAmbiguous:isHall()?result.hallAmbiguous:isRealm()?result.challengeAmbiguous:isTrial()?result.trialAmbiguous:isDuel()?result.duelAmbiguous:isWealth()?result.wealthAmbiguous:result.ambiguous){frame.recycle();finish("发现多个同名位置，未点击");return;}
        if(isRealm()&&p==null&&swipes<5){
            boolean right=RealmFlow.shiftRight(result,Math.round(width*scale));
            if(right||result.village()){
                frame.recycle();
                slide(id,width,height,right);
                return;
            }
        }
        if(isHall()&&p==null&&result.village()&&swipes<4){
            boolean right=result.trial!=null||result.raid!=null;
            frame.recycle();
            slide(id,width,height,right);
            return;
        }
        RaidOcr.Callback done=(box,note)->{
            frame.recycle();
            if(!valid(id))return;
            Log.i(TAG,"frame="+width+"x"+height+" result="+box+" "+note+" ms="+(SystemClock.uptimeMillis()-started));
            if(box==null){
                if(prior==null && swipes<2 && note.startsWith("未找到")
                        && result.village() && SystemClock.uptimeMillis()-started<3500){
                    slide(id,width,height,swipes==1);return;
                }
                finish(note);return;
            }
            Rect screen=screenBounds(getSystemService(WindowManager.class));
            if(width!=screen.width()||height!=screen.height()||!screen.contains(box)){
                finish("显示区域已变化，请重试");return;
            }
            if(!result.village()){
                finish("主城未确认，未点击");
                if(enabled(this,MARK))panel.mark(box,width,height);
                return;
            }
            if(prior==null){
                boolean mark=enabled(this,MARK);
                if(mark)panel.mark(box,width,height);
                main.postDelayed(()->capture(id,new Rect(box)),mark?760:380);
                return;
            }
            if(!consistent(prior,box)){finish("入口位置变动，未点击");return;}
            if(SystemClock.uptimeMillis()-started>2200){finish("画面确认超时，未点击");return;}
            touch(id,box.centerX(),box.centerY(),width,height,started,()->{
                long now=SystemClock.elapsedRealtime();
                if(isRank())rank.entered=true;else if(isHall())hall.entered=true;else if(isRealm())realm.entered=true;else if(isTrial())trial.entered();else if(isDuel())duel.entered(now);else if(isWealth())wealth.entered(now);else flow.entered(now);
                extendTimeout();panel.setStatus("正在进入"+currentTask(),true);
                main.postDelayed(()->capture(id,null),isWealth()?680:1150);
            });
        };
        if(p!=null){
            done.done(new Rect(Math.round(p.x/scale),Math.round(p.y/scale),
                    Math.round((p.x+p.w)/scale),Math.round((p.y+p.h)/scale)),"已匹配竖排字形");
        }else ocr.find(frame,isRealm()?"忍者挑战":isTrial()?"试炼之地":currentTask(),done);
    }
    private void slide(int id,int width,int height,boolean right){
        swipes++;
        panel.setStatus((right?"向右":"向左")+"移动主城，重新定位入口",true);
        panel.hideForCapture(true);
        main.postDelayed(()->{
            if(!valid(id))return;
            Path path=new Path();
            if(isRealm()||isHall()){
                float start=right?.40f:.60f;
                path.moveTo(width*start,height*.705f);
                path.lineTo(width*(start+(right?RealmFlow.MAP_STEP:-RealmFlow.MAP_STEP)),height*.705f);
            }else{
                path.moveTo(width*(right?.34f:.69f),height*.705f);
                path.lineTo(width*(right?.73f:.265f),height*.705f);
            }
            GestureDescription swipe=new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path,0,(isRealm()||isHall())?450:490)).build();
            boolean sent=dispatchGesture(swipe,new GestureResultCallback(){
                @Override public void onCompleted(GestureDescription g){
                    if(!valid(id))return;
                    panel.hideForCapture(false);
                    main.postDelayed(()->capture(id,null),950);
                }
                @Override public void onCancelled(GestureDescription g){
                    if(valid(id))finish("滑动已取消");
                }
            },main);
            if(!sent)finish("系统未允许滑动");
        },110);
    }
    static boolean consistent(Rect a,Rect b){
        int radius=Math.max(4,Math.min(a.width(),b.width())/3);
        return Math.abs(a.centerX()-b.centerX())<=radius&&Math.abs(a.centerY()-b.centerY())<=radius
                &&Math.abs(a.width()-b.width())<=a.width()/4&&Math.abs(a.height()-b.height())<=a.height()/3;
    }
    private void finish(String note){
        generation++;running=false;main.removeCallbacks(timeout);
        if(heldStroke!=null)releasePointer(generation,()->{});
        if(duel!=null&&duel.policy().updates()>0)
            prefs(this).edit().putString("duel_policy_v1",duel.policy().save()).apply();
        savePractice();
        coin=null;rank=null;recruit=null;hall=null;flow=null;realm=null;trial=null;wealth=null;duel=null;duelTracker=null;tasks=null;
        clearSpending(this);
        if(panel!=null){panel.clearMark();panel.hideForCapture(false);panel.setStatus(note,false);}
        Log.i(TAG,note);
    }
    private void cancel(){finish(duel!=null&&duel.practice()?duel.practiceSummary():"已停止");}
    @Override public void onInterrupt(){if(running)cancel();}
    @Override public void onDestroy(){
        connected=false;
        prefs(this).unregisterOnSharedPreferenceChangeListener(this);
        if(running)cancel();
        main.removeCallbacksAndMessages(null);
        if(panel!=null)panel.close();
        panel=null;
        if(ocr!=null)ocr.close();
        worker.shutdown();
        super.onDestroy();
    }
}
