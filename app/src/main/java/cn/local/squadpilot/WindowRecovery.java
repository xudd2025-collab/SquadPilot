package cn.local.squadpilot;

import static cn.local.squadpilot.WindowSigns.*;

final class WindowRecovery {
    record Hit(String label,int x,int y){}
    private Hit pending;
    private int attempts;
    private Hit lastPage;
    private long last;
    boolean confirm(Hit hit,long now){
        Hit old=pending;
        pending=hit;
        if(now-last>12000||lastPage==null||!lastPage.label.equals(hit.label))attempts=0;
        if(old==null||!old.label.equals(hit.label)||Math.abs(old.x-hit.x)>6||Math.abs(old.y-hit.y)>6)return false;
        pending=null;
        attempts++;
        lastPage=hit;
        last=now;
        return true;
    }
    boolean blocked(){return attempts>2;}
    void clear(){pending=null;}

    // Called only after excluding the requested task, active battle and village.
    static Hit page(int[] p,int w,int h){
        int[] exit=LobbyExit.locate(p,w,h);
        if(exit!=null)return new Hit("无关页面",exit[0],exit[1]);
        for(float k:new float[]{0,h/1216f,w/2640f}){
            float sx=k==0?w/2640f:k,sy=k==0?h/1216f:k;
            RealmFlow.View v=new RealmFlow.View(p,w,h,sx,sy);
            if(v.has(BACK)){
                int x=Math.round(w/2f-1095*sx),y=Math.round(h/2f+525*sy);
                if(x>0&&y<h)return new Hit("返回按钮",x,y);
            }
        }
        return null;
    }

    static Hit detect(int[] p,int w,int h,boolean allowDialog,boolean raid,boolean trial,boolean leaveStreet){
        Hit hit=locate(p,w,h,allowDialog,leaveStreet);
        if(hit==null)return null;
        if(raid&&RaidSigns.inspect(p,w,h).kind!=RaidSigns.NONE)return null;
        if(trial&&TrialFlow.inspect(p,w,h)!=TrialFlow.Scene.UNKNOWN)return null;
        return hit;
    }
    private static Hit locate(int[] p,int w,int h,boolean allowDialog,boolean leaveStreet){
        for(float k:new float[]{0,h/1216f,w/2640f}){
            float sx=k==0?w/2640f:k,sy=k==0?h/1216f:k;
            RealmFlow.View v=new RealmFlow.View(p,w,h,sx,sy);
            if(leaveStreet&&v.has(COG)){
                int cx=Math.round(w/2f+1250*sx),cy=Math.round(h/2f-550*sy);
                int orange=0;
                for(int j=-15;j<=15;j+=5)for(int i=-25;i<=25;i+=5){
                    int x=cx+Math.round(i*sx),y=cy+Math.round(j*sy);
                    if(x<0||x>=w||y<0||y>=h)continue;
                    int c=p[y*w+x],r=c>>16&255,g=c>>8&255;
                    if(r>160&&r-g>80&&g>(c&255)+10)orange++;
                }
                if(orange>=14&&cx<w&&cy>0){
                    for(int dy=-4;dy<=4;dy++)for(int x=0;x<w;x++){
                        int oy=Math.round(h/2f-608*sy)+dy;
                        if(v.score(TEAM_SIGN,x-Math.round(2288*sx),oy)>=51||
                                v.score(RealmSigns.SIGN,x-Math.round(249*sx),oy)>=51)
                            return new Hit("忍者挑战街道",cx,cy);
                    }
                }
            }
            if(v.has(RAID_QUESTION))return null;
            if(v.has(RULE_A)&&v.has(RULE_B))
                return new Hit("规则说明",Math.round(w/2f+680*sx),Math.round(h/2f+122*sy));
            if(v.has(BACK)){
                boolean gear=v.has(GEAR)&&v.has(TAB);
                if(gear||v.has(INFO)&&v.has(PAGES)){
                    int x=Math.round(w/2f-1140*sx),y=Math.round(h/2f+525*sy);
                    if(x>0&&y<h)return new Hit(gear?"饰品":"更换忍者",x,y);
                }
            }
        }
        if(!allowDialog)return null;
        // Require a dimmed background on both sides, plus an inset orange cross.
        for(int edge:new int[]{w/12,w*11/12}){
            int dark=0,total=0;
            for(int y=h/5;y<h*4/5;y+=5){
                int c=p[y*w+edge];
                if(((c>>16&255)+(c>>8&255)+(c&255))<290)dark++;
                total++;
            }
            if(dark*5<total*4)return null;
        }
        int[] cross=LobbyExit.dialog(p,w,h);
        if(cross==null)return null;
        int x=cross[0],y=cross[1],bright=0,total=0;
        // A bright orange exit in the screen corner means the page is not dimmed.
        if(LobbyExit.locate(p,w,h)!=null)return null;
        int header=0,samples=0;
        for(int i=w/2-w/14;i<=w/2+w/14;i+=3){
            int c=p[y*w+i],r=c>>16&255,g=c>>8&255,b=c&255;
            if(b>55&&b-r>25&&b>g)header++;
            samples++;
        }
        if(header*3<samples)return null;
        for(int j=y+h/12;j<h*3/4;j+=6)for(int i=w-x;i<x;i+=6){
            int c=p[j*w+i];
            if((c>>16&255)>135&&(c>>8&255)>120)bright++;
            total++;
        }
        if(bright*5<total)return null;
        return new Hit("临时弹窗",x,y);
    }
}


