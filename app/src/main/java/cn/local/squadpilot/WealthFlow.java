package cn.local.squadpilot;

/** One attempt per run. Neither lag nor a return to the lobby can re-arm it. */
final class WealthFlow {
    enum Stage { FIND, LOBBY, LOADING, FIGHT, RETURN, DONE }
    enum Action { WAIT, STOP, CHALLENGE, BURST, COIN, CLOSE }
    static final class Step {
        final Action action;
        final String note;
        final int x,y,delay;
        Step(Action action,String note,int x,int y,int delay){
            this.action=action;this.note=note;this.x=x;this.y=y;this.delay=delay;
        }
    }
    private Stage stage=Stage.FIND;
    private long since,lastBattle;
    private Step pending;
    private String offerKey;
    private boolean stable,usedCoin;
    final boolean gold;
    private int lastX,lastY;
    WealthFlow(boolean gold){this.gold=gold;}
    boolean seeking(){return stage==Stage.FIND;}
    boolean completed(){return stage==Stage.DONE;}
    boolean observingBattle(){return stage==Stage.FIGHT||stage==Stage.LOADING;}
    boolean checkOffer(long now){return gold&&!usedCoin&&stage==Stage.FIGHT&&now-lastBattle<8500;}
    void entered(long now){stage=Stage.LOBBY;since=now;}

    private Step stop(String message){return new Step(Action.STOP,message,0,0,0);}
    private Step hold(String message,int delay){
        pending=null;
        return new Step(Action.WAIT,message,0,0,delay);
    }
    private Step confirm(Action action,String note,int x,int y,int delay,String key,long now){
        Step next=new Step(action,note,x,y,delay);
        if(pending==null||pending.action!=action||Math.abs(pending.x-x)>6||
                Math.abs(pending.y-y)>6||!key.equals(offerKey)){
            pending=next;offerKey=key;
            return new Step(Action.WAIT,"复核 · "+note,0,0,320);
        }
        pending=null;
        switch(action){
            case CHALLENGE: stage=Stage.LOADING;since=now;break;
            case COIN: usedCoin=true;break;
            case CLOSE: stage=Stage.RETURN;since=now;break;
            default: throw new IllegalStateException();
        }
        return next;
    }
    Step next(long now, WealthLobby lobby, WealthHud hud, WealthOffer offer, int w,int h){
        if(stage==Stage.DONE)return stop("丰饶之间已完成");
        if(stage==Stage.FIND)entered(now);
        if(stage==Stage.LOBBY){
            if(now-since>12500)return stop("未确认挑战次数，已停止");
            if(lobby.visible&&lobby.remaining==0){
                stage=Stage.DONE;return stop("丰饶之间今日已完成");
            }
            if(!lobby.visible||lobby.remaining!=1||lobby.x<=0||lobby.y<=0||
                    lobby.quickX-lobby.x<h*.15f||Math.abs(lobby.quickY-lobby.y)>h*.03f)
                return hold("核对丰饶之间剩余次数",320);
            return confirm(Action.CHALLENGE,"挑战 1 次",lobby.x,lobby.y,720,"1",now);
        }
        if(stage==Stage.RETURN){
            if(hud.reward&&now-since<6500)return hold("等待关闭奖励",500);
            if(hud.reward)return stop("已获得奖励，请手动关闭");
            stage=Stage.DONE;
            return stop("丰饶之间完成 · 已领取奖励");
        }
        if(now-since>180000)return stop("挑战超时，已停止连点");
        if(hud.reward){
            stable=false;
            return confirm(Action.CLOSE,"关闭丰饶奖励",hud.x,hud.y,1700,"reward",now);
        }
        if(hud.active){
            pending=null;
            boolean same=stable&&Math.abs(lastX-hud.x)<h*.03f&&Math.abs(lastY-hud.y)<h*.03f;
            stable=true;lastX=hud.x;lastY=hud.y;
            if(!same)return hold("确认战斗技能栏",215);
            stage=Stage.FIGHT;lastBattle=now;
            return new Step(Action.BURST,"丰饶之间 · 技能连点",hud.x,hud.y,35);
        }
        stable=false;
        if(stage==Stage.LOADING){
            if(now-since>34000)return stop("未确认战斗，未重复挑战");
            return hold("等待挑战入场",410);
        }
        if(offer!=null&&checkOffer(now)){
            return confirm(Action.COIN,"使用一次金币攻击",offer.x,offer.y,700,offer.label,now);
        }
        if(now-lastBattle>22000)return stop("未识别战斗或结算，已停手");
        return hold("暂停连点，等待战斗或奖励",300);
    }
    // Relative to the detected basic attack ring, in 608-high reference pixels.
    private static final int[][] OFFSETS={{5,-135},{0,0},{-106,-81},{0,0},{-120,38},{0,0}};
    static int[] point(WealthHud hud,int index){
        int[] offset=OFFSETS[index%OFFSETS.length];
        return new int[]{hud.x+Math.round(offset[0]*hud.scale),hud.y+Math.round(offset[1]*hud.scale)};
    }
    void interrupted(){pending=null;}
}
