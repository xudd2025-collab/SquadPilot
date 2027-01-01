package cn.local.squadpilot;

import cn.local.squadpilot.DuelHud.Point;

/** Apply the current pose and target constraints to a proposed ordinary skill. */
final class DuelCast {
    static boolean prepare(long now,DuelState state,DuelHud hud,DuelCombat.Command cmd,Point base,boolean counter){
        if(state.self!=DuelState.Self.NORMAL||state.high(now)||hud.down)return false;
        if(hud.self==null||hud.enemy==null)return counter;
        int dx=hud.enemy.x-hud.self.x,dy=hud.enemy.y-hud.self.y;
        // When the rings overlap their center jitter is larger than the gap.
        // Keep facing instead of steering vertically through the opponent.
        if(Math.abs(dx)<12*hud.scale&&Math.abs(dy)<26*hud.scale)return true;
        if(Math.abs(dy)<9*hud.scale)dy=0;
        if(base!=null&&Math.hypot(dx,dy)>=12*hud.scale){
            double r=DuelHud.STICK_TRAVEL*hud.scale/Math.hypot(dx,dy);
            cmd.aimFrom=base;
            cmd.aimTo=new Point(base.x+(int)Math.round(dx*r),base.y+(int)Math.round(dy*r));
        }
        return true;
    }
}
