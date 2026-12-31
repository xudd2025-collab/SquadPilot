package cn.local.squadpilot;

/** One run. Only frames with a recognised stage can advance the state machine. */
final class RaidFlow {
    enum Stage { FIND, LOBBY, QUEUE, BATTLE, SWEEP, RETURN }
    enum Action { WAIT, SEEK, STOP, CHECK, MATCH, SWEEP, CONTINUE, ACCEPT, AUTO, CLOSE }
    static final class Step {
        final Action action;
        final String note;
        final int x,y,delay;
        Step(Action action,String note,int x,int y,int delay){
            this.action=action;this.note=note;this.x=x;this.y=y;this.delay=delay;
        }
        boolean touch(){return x>0&&y>0;}
    }
    private static final int POLL=560;
    private Step candidate;
    private int candidateKey;
    private Stage stage=Stage.FIND;
    final boolean gold;
    private long since;
    private int initial=-1,remaining=-1,attempts,cleared;
    private boolean checked,offered,tappedAuto,seenAuto,completed;
    RaidFlow(boolean gold,long now){this.gold=gold;since=now;}
    boolean canBackOut(){return stage==Stage.FIND||stage==Stage.LOBBY||stage==Stage.RETURN;}
    boolean seeking(){return stage==Stage.FIND;}
    boolean watchingBattle(){return stage==Stage.BATTLE;}
    boolean inQueue(){return stage==Stage.QUEUE;}
    boolean completed(){return completed;}
    void entered(long now){transition(Stage.LOBBY,now);}
    private void transition(Stage next,long now){stage=next;since=now;candidate=null;}
    private Step stop(String note){return new Step(Action.STOP,note,-1,-1,0);}
    private Step waitFor(String note,int delay){
        candidate=null;return new Step(Action.WAIT,note,-1,-1,delay);
    }
    // Require the same intent at the same coordinates on consecutive frames.
    private Step confirm(Action action,String note,int x,int y,int delay,int key,long now){
        if(x<=0||y<=0)return stop("无法确认按钮位置，已停止");
        Step next=new Step(action,note,x,y,delay);
        if(candidate==null||candidate.action!=action||candidateKey!=key
                ||Math.abs(candidate.x-x)>6||Math.abs(candidate.y-y)>6){
            candidate=next;candidateKey=key;
            return new Step(Action.WAIT,"复核 · "+note,-1,-1,440);
        }
        candidate=null;
        switch(action){
            case CHECK: checked=true;break;
            case MATCH:
            case SWEEP:
                attempts++;
                tappedAuto=false;seenAuto=false;offered=false;
                transition(action==Action.SWEEP?Stage.SWEEP:Stage.QUEUE,now);break;
            case CONTINUE:
            case ACCEPT: offered=true;break;
            case AUTO: tappedAuto=true;break;
            case CLOSE: transition(Stage.RETURN,now);break;
            default:throw new IllegalStateException();
        }
        return next;
    }
    Step next(long now,RaidLobby lobby,BattleHud hud,RaidSigns signs){
        if(completed)return stop("今日小队突袭已完成");
        long elapsed=now-since;
        if(stage==Stage.FIND && !lobby.visible && hud.state==BattleHud.UNKNOWN && signs.kind==RaidSigns.NONE){
            return new Step(Action.SEEK,"查找小队突袭",-1,-1,0);
        }
        if(stage==Stage.FIND){
            if(!lobby.visible)return stop("请从主城或小队突袭页面开始");
            entered(now);elapsed=0;
        }
        if(stage==Stage.LOBBY || stage==Stage.RETURN){
            if(elapsed>16000)return stop("未确认次数或奖励选项，请检查页面");
            if(!lobby.visible||lobby.remaining<0){
                return waitFor(stage==Stage.RETURN?"核对剩余次数":"正在读取小队突袭",POLL);
            }
            if(stage==Stage.RETURN){
                if(lobby.remaining!=remaining-1)return waitFor("等待次数更新",POLL);
                cleared++;
                checked=false;
                remaining=lobby.remaining;
                entered(now);
            }
            if(lobby.remaining==0){
                completed=true;
                return stop(cleared>0?"今日小队突袭已完成":"今日收益次数已用完");
            }
            if(initial<0){initial=remaining=lobby.remaining;}
            if(remaining!=lobby.remaining||initial>2||attempts>=initial)return stop("次数有变化，已停止");
            if(lobby.sweep && (remaining!=1 || !lobby.free))
                return waitFor("未确认免费扫荡，暂不操作",POLL);
            boolean boost=gold&&!lobby.sweep;
            if(lobby.boostSafe==lobby.boosted)return waitFor("正在确认四倍选项",POLL);
            if(boost&&!lobby.cost100)return waitFor("正在核实 100 金币标价",POLL);
            if(lobby.boosted!=boost){
                if(checked)return waitFor("等待四倍选项更新",POLL);
                return confirm(Action.CHECK,boost?"勾选四倍奖励":"取消四倍奖励",
                        lobby.checkX,lobby.checkY,780,boost?remaining:-remaining,now);
            }
            if(lobby.sweep)
                return confirm(Action.SWEEP,"第二次免费扫荡",lobby.x,lobby.y,950,remaining,now);
            return confirm(Action.MATCH,remaining==2?"首次匹配":"第二次匹配",
                    lobby.x,lobby.y,650,remaining,now);
        }
        if((stage==Stage.QUEUE||stage==Stage.SWEEP)&&signs.kind==RaidSigns.OFFER){
            if(elapsed>20000||offered&&elapsed>8500)return stop("奖励弹窗未关闭，请检查");
            if(offered)return waitFor("等待出战",POLL);
            boolean pay=gold&&stage==Stage.QUEUE;
            if(pay&&!signs.price100)return stop("未确认 100 金币，已停止");
            return confirm(pay?Action.ACCEPT:Action.CONTINUE,pay?"确认 100 金币":"免费继续出战",
                    pay?signs.paidX:signs.x,signs.y,850,remaining,now);
        }
        if((stage==Stage.BATTLE || stage==Stage.SWEEP || stage==Stage.QUEUE) && signs.kind==RaidSigns.VICTORY){
            return confirm(Action.CLOSE,"关闭胜利结算",signs.x,signs.y,1100,remaining,now);
        }
        if(stage==Stage.SWEEP){
            if(lobby.visible&&lobby.remaining==0){
                completed=true;
                return stop("免费扫荡完成，今日收益次数已用完");
            }
            if(elapsed>16000)return stop("已点免费扫荡，请核对结果，不再重试");
            return waitFor("等待免费扫荡结果",750);
        }
        if(stage==Stage.QUEUE&&hud.state!=BattleHud.UNKNOWN){
            transition(Stage.BATTLE,now);elapsed=0;
        }
        if(stage==Stage.QUEUE){
            if(elapsed>125000)return stop("匹配超时，请检查游戏");
            return waitFor("第 "+(3-remaining)+" 局 · 匹配中",700);
        }
        if(elapsed>660000)return stop("战斗等待超时，已停止");
        if(hud.state==BattleHud.ON)seenAuto=true;
        if(!tappedAuto&&!seenAuto&&hud.state==BattleHud.OFF){
            return confirm(Action.AUTO,"开启自动攻击",hud.x,hud.y,950,remaining,now);
        }
        if(!seenAuto&&tappedAuto&&elapsed>16000&&hud.state==BattleHud.OFF)
            return stop("未确认自动攻击，请手动检查");
        return waitFor(seenAuto?"第 "+(3-remaining)+" 局 · 自动战斗中":"正在确认自动攻击",seenAuto?1650:600);
    }
    void interrupted(){candidate=null;}
}
