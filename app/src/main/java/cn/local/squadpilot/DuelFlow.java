package cn.local.squadpilot;

import cn.local.squadpilot.DuelVision.Kind;
import cn.local.squadpilot.DuelVision.Scene;

/** One unranked match. FIND is reachable only after observing OFF and returning to the village. */
final class DuelFlow {
    enum Stage { HOME, SETTINGS, SCROLL, VERIFY, RETURN, FIND, MENU, MODE, LOADING, FIGHT, PRACTICE, DONE }
    enum Action { WAIT, STOP, GEAR, TAB, SWIPE, UNCHECK, CLOSE, NINJA, START, COMBAT }
    static final class Step {
        final Action action;
        final String note;
        final int x,y,delay,endY;
        final DuelCombat.Command command;
        Step(Action action,String note,int x,int y,int delay,DuelCombat.Command command){
            this(action,note,x,y,delay,command,y);
        }
        Step(Action action,String note,int x,int y,int delay,DuelCombat.Command command,int endY){
            this.action=action;this.note=note;this.x=x;this.y=y;this.delay=delay;this.command=command;
            this.endY=endY;
        }
    }
    private Stage stage=Stage.HOME;
    private Scene prior,beforeSwipe;
    private long since,lastHud,lastPractice;
    private long pressStart,longestPress;
    private int stalled,menuTaps,farthestSkill;
    private boolean reversing;
    static final long SETUP_TIMEOUT_MS=120000;
    private final DuelCombat combat;
    DuelFlow(){this(false);}
    DuelFlow(boolean practice){this(practice,new DuelPolicy());}
    DuelFlow(boolean practice,DuelPolicy policy){
        combat=new DuelCombat(practice,policy);
        if(practice)stage=Stage.PRACTICE;
    }
    DuelPolicy policy(){return combat.policy;}
    String trace(){return combat.trace();}
    String practiceSummary(){
        return "练习已停止 · 普攻最长 "+longestPress/1000+"."+longestPress/100%10+
                " 秒"+(farthestSkill>0?" · 技能最远 "+farthestSkill:"")+" · 学习 "+policy().updates()+" 次";
    }
    boolean practice(){return stage==Stage.PRACTICE;}
    void executed(long now,DuelCombat.Command sent){
        combat.completed(now,sent);
        if(!practice())return;
        if(sent.action==DuelCombat.Action.SKILL)farthestSkill=Math.max(farthestSkill,combat.skillDistance());
        if(sent.action==DuelCombat.Action.PUNCH)pressStart=now-sent.duration;
        if(sent.action==DuelCombat.Action.PUNCH||sent.action==DuelCombat.Action.HOLD)
            longestPress=Math.max(longestPress,now-pressStart);
    }
    void dropped(){combat.dropped();}
    boolean seeking(){return stage==Stage.FIND;}
    boolean setup(){return stage.ordinal()<Stage.FIND.ordinal();}
    boolean checkVillage(){return stage==Stage.HOME||stage==Stage.RETURN;}
    boolean playing(){return stage==Stage.LOADING||stage==Stage.FIGHT||practice();}
    boolean completed(){return stage==Stage.DONE;}
    void entered(long now){
        if(!seeking())throw new IllegalStateException("Missing duel settings check");
        change(Stage.MENU,now);
    }
    private void change(Stage next,long now){stage=next;since=now;prior=null;}
    private Step stop(String note){return new Step(Action.STOP,note,0,0,0,null);}
    private Step waitFor(String note,int delay){return new Step(Action.WAIT,note,0,0,delay,null);}
    private boolean stable(Scene s){
        boolean same=prior!=null&&prior.kind==s.kind&&Math.abs(prior.x-s.x)<=5&&Math.abs(prior.y-s.y)<=5;
        if(same&&s.kind==Kind.LIST)same=s.sameList(prior);
        prior=s;
        return same;
    }
    private Step scroll(Scene s){
        // Count unchanged views, never successful swipes. A short screen or
        // a slower game may need many gestures before the target is visible.
        stalled=s.sameList(beforeSwipe)?stalled+1:0;
        beforeSwipe=s;
        if(stalled>=2){
            if(reversing)return stop("列表未移动，请让匹配选项完整显示后重试");
            // A retry can start below the option. Search back toward the top.
            reversing=true;stalled=0;
        }
        float scale=s.scale;
        int x=s.x+Math.round((stalled>0?198:0)*scale);
        int y=s.y-Math.round((reversing?278:0)*scale);
        int distance=Math.round((reversing?166:242)*scale);
        String note=reversing?"向上找回匹配选项":"查找只匹配玩家";
        if(!reversing&&s.sectionY>=0){
            // The PVE row has entered the viewport. Slow down so the whole
            // matching row can settle away from the clipped bottom edge.
            distance=Math.round(Math.max(95*scale,Math.min(209*scale,s.sectionY-y+275*scale)));
            note="已到其它设置，查找匹配选项";
        }
        if(stalled>0)note="列表未移动，换位置滑动";
        return new Step(Action.SWIPE,note,x,y,760,null,y+(reversing?distance:-distance));
    }
    private Step act(Action a,Scene s,String note,int delay){return new Step(a,note,s.x,s.y,delay,null);}
    Step next(long now,Scene s,boolean village,DuelHud hud,int width){
        return next(now,s,village,hud,width,false);
    }
    Step next(long now,Scene s,boolean village,DuelHud hud,int width,boolean practiceVisible){
        if(since==0)since=now;
        long elapsed=now-since;
        if(stage==Stage.DONE)return stop("决斗场已完成 1 局");
        if(stage==Stage.RETURN){
            if(village){change(Stage.FIND,now);return waitFor("已确认关闭，定位决斗场",280);}
            return elapsed>6500?stop("未返回主城，未进入决斗场"):waitFor("等待返回主城",320);
        }
        if(playing()){
            if(practice()){
                // The reset and layout icons survive respawn. Never authorize a
                // gesture from these icons alone, even if the previous HUD was valid.
                if(practiceVisible||hud!=null)lastPractice=now;
                if(hud==null&&now-(lastPractice==0?since:lastPractice)>3500)
                    return stop(lastHud==0?"未确认练习场，请关闭遮挡后重试":"练习已停 · 连续 3.5 秒未识别到战斗界面");
            }
            if(s.kind==Kind.RESULT){
                if(stage!=Stage.FIGHT)return stop("已在结算页，未再次开战");
                if(!stable(s))return waitFor("确认决斗场结算",260);
                change(Stage.DONE,now);return stop("决斗场已完成 1 局");
            }
            prior=null;
            if(stage==Stage.LOADING&&elapsed>75000)return stop("未确认入场，未重复开战");
            if(stage==Stage.FIGHT&&now-lastHud>39000)return stop("未确认战斗或结算，已停手");
            if(hud!=null){
                lastHud=now;
                if(stage==Stage.LOADING)change(Stage.FIGHT,now);
            }
            DuelCombat.Command c=combat.decide(now,hud,width);
            if(hud==null)return practice()?waitFor(practiceVisible?"练习场 · 等待血条和按键恢复":"核对练习场",180):
                    stage==Stage.LOADING?waitFor("等待匹配和入场",510):waitFor("等待下一回合或结算",280);
            String note=switch(c.action){
                case SEARCH -> "寻找对手";
                case APPROACH -> c.keepMoving()?"追向对手消失位置":"技能遮挡 · 短追";
                case AIR_CHASE -> c.follow!=null?"浮空 · 追身接普攻":"浮空 · 提前追落点";
                case MOVE -> c.follow!=null?"贴近接普攻":c.end.x==c.at.x?"调整站位":"靠近对手";
                case TURN -> c.end.x<c.at.x?"向左转身":"向右转身";
                case CHASE -> c.follow==null?"击飞 · 追身":"击飞 · 追身接普攻";
                case RETREAT -> combat.retreatNote(now);
                case SUMMON -> combat.protecting(now)?"对手替身 · 通灵防守":combat.summonNote();
                case SCROLL -> combat.protecting(now)?"对手替身 · 秘卷防守":"近身自保 · 秘卷";
                case SKILL -> combat.counterPending(now)?"替身落地 · 技能反击":(combat.skillDistance()>290?"远距":combat.skillDistance()>165?"中距":"近身")
                        +" · 技能 "+combat.skillDistance();
                case PUNCH -> combat.punchNote();
                case HOLD -> "普攻 · 持续连击";
                case SUBSTITUTE -> "受击 · 替身";
                case WAIT -> combat.waitNote();
            };
            if(c.at==null)return waitFor(note,55);
            return new Step(Action.COMBAT,note,c.at.x,c.at.y,0,c);
        }
        long limit=switch(stage){
            case SCROLL -> 80000;
            case VERIFY -> 5500;
            case MENU,MODE -> 14000;
            default -> 8500;
        };
        if(elapsed>limit)return stop(switch(stage){
            case HOME -> "请从主城或高级设置页开始";
            case SETTINGS -> "未确认高级设置，已停止";
            case MENU,MODE -> "未确认忍术对战单人模式，请检查弹窗";
            default -> "未确认只匹配玩家已关闭，已停止";
        });
        if(s.kind==Kind.NONE){prior=null;return waitFor("核对决斗场页面",350);}
        if(!stable(s))return waitFor("复核决斗场画面",250);
        prior=null;
        if(stage==Stage.HOME&&village&&s.kind==Kind.GEAR){
            change(Stage.SETTINGS,now);return act(Action.GEAR,s,"打开主城设置",650);
        }
        if((stage==Stage.HOME||stage==Stage.SETTINGS)&&s.kind==Kind.TAB){
            change(Stage.SCROLL,now);return act(Action.TAB,s,"打开高级设置",630);
        }
        if((stage==Stage.HOME||stage==Stage.SETTINGS)&&(s.kind==Kind.LIST||s.kind==Kind.CHECKED||s.kind==Kind.EMPTY))
            change(Stage.SCROLL,now);
        if(s.kind==Kind.UNKNOWN_BOX&&stage!=Stage.VERIFY)return stop("匹配选项被遮挡或重复，请调整后重试");
        if(stage==Stage.SCROLL){
            if(s.kind==Kind.LIST)return scroll(s);
            if(s.kind==Kind.CHECKED){
                change(Stage.VERIFY,now);
                return act(Action.UNCHECK,s,"关闭只匹配玩家",650);
            }
        }
        if((stage==Stage.SCROLL||stage==Stage.VERIFY)&&s.kind==Kind.EMPTY){
            change(Stage.RETURN,now);return act(Action.CLOSE,s,"确认已关闭，返回主城",880);
        }
        if((stage==Stage.MENU||stage==Stage.MODE)&&s.kind==Kind.NINJA&&menuTaps<2){
            if(menuTaps++==0)change(Stage.MODE,now);
            return act(Action.NINJA,s,"选择忍术对战",1050);
        }
        if(stage==Stage.MODE&&s.kind==Kind.START){
            change(Stage.LOADING,now);return act(Action.START,s,"单人模式 · 开战 1 局",1100);
        }
        return waitFor(setup()?"等待确认只匹配玩家状态":"等待单人模式",350);
    }
    void interrupted(){prior=null;}
}
