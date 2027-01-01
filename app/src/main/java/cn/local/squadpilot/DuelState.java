package cn.local.squadpilot;

import cn.local.squadpilot.DuelHud.Point;

/** Temporal evidence only. This class never issues a gesture. */
final class DuelState {
    enum Self { NORMAL, HIT, UNCERTAIN, AIRBORNE }
    private final DuelLaunch launch=new DuelLaunch();
    private long highUntil,hitUntil,lastLoss=-5000;
    private int lowFrames;
    private Point castKey;
    private long castAt;
    private boolean castConnected;
    boolean ownVisual;
    void cast(long now,Point key){castKey=key;castAt=now;ownVisual=castConnected=false;}
    void clearCast(){castKey=null;ownVisual=false;}

    boolean observeCast(long now,DuelHud hud,boolean interrupted,boolean connected){
        ownVisual=false;
        if(castKey==null)return false;
        if(interrupted||now-castAt>1250){clearCast();return false;}
        castConnected|=connected;
        DuelHud.Cues c=hud.cues;
        if(!c.redFlare&&!c.burst&&c.effect==DuelHud.Effect.NONE)return false;
        for(Point key:hud.skills)if(key.distance(castKey)<18*hud.scale)return false;
        // A dark key confirms consumption. Beyond startup, require a hit too.
        ownVisual=castConnected||now-castAt<=650&&c.redFlare;
        return ownVisual;
    }

    private Point suspect;
    private long suspectAt;
    Self self=Self.NORMAL;

    void resetSelf(){launch.reset();hitUntil=0;lastLoss=-5000;self=Self.NORMAL;}
    void reset(){clearCast();resetSelf();highUntil=0;lowFrames=0;suspect=null;}

    boolean observeSelf(long now,DuelHud hud,boolean hurt,boolean loss,boolean chip,boolean hit){
        boolean air=launch.update(now,hud,hurt&&loss,chip,hit);
        if(loss||chip){
            hitUntil=now+(now-lastLoss<=650?420:240);
            lastLoss=now;
        }
        if(air||hit&&!loss&&!chip)hitUntil=0;
        self=air?Self.AIRBORNE:launch.pending()?Self.UNCERTAIN:hurt||chip||now<hitUntil?Self.HIT:Self.NORMAL;
        return air;
    }
    boolean high(long now){return now<highUntil;}
    boolean observeEnemy(long now,DuelPose.State pose,boolean down,boolean substituted){
        if(pose==DuelPose.State.HIGH){highUntil=now+900;lowFrames=0;}
        else if(down||substituted){highUntil=0;lowFrames=0;}
        else if(high(now)){
            lowFrames=pose==DuelPose.State.VISIBLE?lowFrames+1:0;
            if(lowFrames>=2)highUntil=0;
        }
        return high(now);
    }

    // Red skill flashes can draw a second ring across the arena.
    boolean rejectJump(long now,DuelHud hud,Point previous,long seen,long skill){
        Point target=hud.enemy;
        if(target==null||previous==null||now-skill>(hud.cues.redFlare?1250:800)||now-seen>950
                ||Math.abs(target.x-previous.x)<(hud.cues.redFlare?290:430)*hud.scale
                ||!hud.cues.redFlare&&Math.abs(target.y-previous.y)<48*hud.scale){
            suspect=null;
            return false;
        }
        if(suspect!=null&&now-suspectAt<=520&&target.distance(suspect)<115*hud.scale){
            suspect=null;
            return false;
        }
        suspect=target;suspectAt=now;
        return true;
    }
}
