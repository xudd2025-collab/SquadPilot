package cn.local.squadpilot;

import static cn.local.squadpilot.HallSigns.*;

final class HallFlow {
    enum Page { UNKNOWN, LISTING, EXHAUSTED, ROSTER, COLLECT, REWARD }
    record Screen(Page page,int rows,int active,int claim,boolean vip,boolean free,
                  boolean team,int chosen,int candidate,int signature,boolean freeButton){
        boolean listing(){return page==Page.LISTING||page==Page.EXHAUSTED;}
        Screen(Page page,int rows,int active,int claim,boolean vip,boolean free,
               boolean team,int chosen,int candidate,int signature){
            this(page,rows,active,claim,vip,free,team,chosen,candidate,signature,free);
        }
    }
    static final Screen NONE=new Screen(Page.UNKNOWN,0,0,-1,false,false,false,0,-1,0);
    record View(int[] p,int w,int h,float sx,float sy){
        int x(int a){return Math.round(w*.5f+(a-1320)*sx);}
        int y(int b){return Math.round(h*.5f+(b-608)*sy);}
        boolean matches(int[] points,int dx,int dy,int min){
            for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){
                int misses=0;
                for(int t=0;t<points.length;t+=2){
                    int a=x(points[t]+dx)+i,b=y(points[t+1]+dy)+j;
                    if(a<0||a>=w||b<0||b>=h)return false;
                    int g=p[b*w+a]>>8&255;
                    if((t%4==0?g<129:g>111)&&++misses>64-min)break;
                }
                if(misses<=64-min)return true;
            }
            return false;
        }
        boolean has(int[] points){return matches(points,0,0,53);}
        int percent(int a,int b,int width,int height,int kind){
            int count=0,total=0;
            for(int v=y(b);v<y(b+height);v++)for(int u=x(a);u<x(a+width);u++){
                if(u<0||u>=w||v<0||v>=h)return -1;
                int c=p[v*w+u],r=c>>16&255,g=c>>8&255,k=c&255;
                if(switch(kind){
                    case 0 -> g>150&&r<110&&k<120;
                    case 1 -> r>140&&g<60&&k<60;
                    case 2 -> r>180&&g>110&&k<95;
                    case 3 -> r>185&&g>185&&k>160;
                    case 5 -> r>115&&g<85&&k<85&&r>g*2;
                    case 6 -> r<80&&g<80&&k<80;
                    default -> Math.max(r,Math.max(g,k))-Math.min(r,Math.min(g,k))>45&&g>65;
                })count++;
                total++;
            }
            return count*100/Math.max(1,total);
        }
        boolean nameplate(int center){
            return percent(center-22,312,44,163,3)>10&&percent(center-22,312,44,163,6)>25;
        }
        boolean taken(int dy){
            // The diagonal red stamp gets thinner after resampling. Require
            // both ends of the stamp and reject a partially hidden gold button.
            return percent(2140,401+dy,155,97,5)>=8
                    &&percent(2230,401+dy,54,34,5)>=6
                    &&percent(2150,465+dy,54,34,5)>=6
                    &&percent(2142,453+dy,146,56,2)<5;
        }
        boolean positiveQuota(){
            // Zero is also gold. Compare the digit with zero at every alignment
            // before accepting a positive match, even on a fading counter.
            if(percent(2572,1015,23,32,2)<3)return false;
            int zero=54,positive=54;
            int[] rows=new int[9];
            // The narrow "1" shifts the center of the numerator.
            for(int dx=-5;dx<=4;dx++)for(int dy=-2;dy<=2;dy++){
                for(int j=0;j<9;j++){
                    int bits=0;
                    int py=y(1022+dy+j*22/9);
                    for(int i=0;i<6;i++){
                        int px=x(2576+dx+i*15/6);
                        int c=p[py*w+px],r=c>>16&255,g=c>>8&255,b=c&255;
                        if(r>105&&g>74&&r-b>65)bits|=1<<i;
                    }
                    rows[j]=bits;
                }
                for(int n=0;n<FREE_DIGITS.length;n++){
                    int errors=0;
                    for(int j=0;j<9;j++)errors+=Integer.bitCount(rows[j]^FREE_DIGITS[n][j]);
                    if(n==0)zero=Math.min(zero,errors);
                    else positive=Math.min(positive,errors);
                }
            }
            return positive<=12&&positive+3<=zero;
        }
        Screen read(){
            if(has(ALL)&&has(ALL2)&&has(OK))return simple(Page.COLLECT);
            if(has(PRIZE))return simple(Page.REWARD);
            if(!has(TITLE)||!has(BACK))return NONE;
            if(has(GO)){
                int selected=0,first=-1;
                for(int i=0;i<16;i++){
                    int a=1656+i%4*171,b=193+i/4*171;
                    if(percent(a,b,121,106,1)>16&&percent(a,b,121,106,3)>10)selected++;
                    else if(first<0&&percent(a,b,121,106,4)>8&&percent(a,b,121,106,3)>2)first=i;
                }
                boolean team=has(TEAM);
                if(team){
                    // Recommended members can be on different portrait pages.
                    if(nameplate(345)&&nameplate(726)&&nameplate(1109))selected=3;
                    else if(nameplate(460)&&nameplate(990))selected=2;
                    else selected=0;
                }
                return new Screen(Page.ROSTER,0,0,-1,false,false,team,selected,first,0);
            }
            if(!has(LIST))return NONE;
            // At 0/9 the three rows disappear. Rewards can still be ready above
            // the message, and the refresh button can still say "free".
            boolean exhausted=has(ALL_TAKEN)&&has(TOMORROW);
            int rows=0,active=0,claim=-1,signature=0;
            for(int i=0;!exhausted&&i<3;i++){
                int dy=i*190;
                if(matches(TAKE,0,dy,54)&&percent(2142,453+dy,146,56,2)>28)rows|=1<<i;
                else if(!taken(dy))return NONE;
                for(int j=0;j<4;j++)
                    signature=31*signature+percent(1250+j*35,390+dy,32,122,2)/8;
            }
            // Only five scrolls fit on the screen. Gaps suggest an occlusion.
            for(int i=0;i<5;i++)if(percent(1270+198*i,299,140,36,0)>=4){
                if(!exhausted&&i!=active)return NONE;
                active++;
                if(claim<0&&matches(CLAIM,198*i,0,54))claim=i;
            }
            if(exhausted)return new Screen(Page.EXHAUSTED,0,active,claim,false,false,false,0,-1,0);
            if(active==0&&!has(EMPTY))return NONE;
            // The fourth scroll replaces the top privilege banner.
            boolean vip=percent(1610,1050,250,70,2)>8&&(active>3||percent(1970,222,249,67,2)>10);
            // Positive allowlist: never infer free refresh from remaining daily attempts.
            boolean button=vip&&matches(FREE,0,0,56)
                    &&percent(2336,1074,63,64,3)==0&&percent(2336,1074,63,64,2)>36;
            boolean free=button&&has(QUOTA)&&positiveQuota();
            return new Screen(Page.LISTING,rows,active,claim,vip,free,false,0,-1,signature,button);
        }
    }
    private static Screen simple(Page page){return new Screen(page,0,0,-1,false,false,false,0,-1,0);}
    record Detection(Screen screen,float sx,float sy){
        int tapX(int a,int width){return Math.round(width/2f+(a-1320)*sx);}
        int tapY(int b,int height){return Math.round(height/2f+(b-608)*sy);}
        int[] exit(int[] p,int w,int h){
            if(!screen.listing())return null;
            int[] at=LobbyExit.locate(p,w,h,Math.round(2640*sx),Math.round(1216*sy));
            if(at==null||Math.abs(at[0]-tapX(2540,w))>24*sx||Math.abs(at[1]-tapY(54,h))>24*sy)return null;
            return at;
        }
    }
    // The game can fit a centered viewport or stretch it. Keep the transform
    // with the detection so the tap uses the same coordinates as the probes.
    static Detection inspect(int[] p,int w,int h){
        float x=w/2640f,y=h/1216f,k=Math.min(x,y);
        Screen s=new View(p,w,h,x,y).read();
        if(s==NONE&&Math.abs(x-y)>.001f){
            s=new View(p,w,h,k,k).read();
            if(s!=NONE)x=y=k;
        }
        return new Detection(s,x,y);
    }
    static GlyphFinder.Result village(GlyphFinder finder,int[] p,int w,int h){
        GlyphFinder.Result raw=finder.find(p,w,h,true);
        int nh=Math.round(w*1216f/2640);
        if(raw.hallAmbiguous||raw.hall!=null&&raw.village()||Math.abs(nh-h)<5)return raw;
        int[] normal=new int[w*nh];
        for(double offset:new double[]{.5,.25,.75}){
            for(int y=0;y<nh;y++)System.arraycopy(p,(int)((y+offset)*h/nh)*w,normal,y*w,w);
            GlyphFinder.Result other=finder.find(normal,w,nh,true);
            var t=other.hall;
            if(t==null||!other.village())continue;
            other.hall=new GlyphFinder.Hit(t.x,t.y*h/nh,t.w,t.h*h/nh,t.score);
            return other;
        }
        return raw;
    }
    enum Action { WAIT, CLAIM_ONE, CONFIRM, DISMISS, TAKE_ROW, PICK, RECOMMEND, SEND, BACK_OUT, REFRESH, DONE, STOP }
    record Step(Action action,int x,int y,String note){}
    private Step status(Action a,String s){return new Step(a,0,0,s);}
    private Step tap(Action a,int x,int y,String note){
        last=a;previous=NONE;return new Step(a,x,y,note);
    }
    boolean entered;
    private Screen previous=NONE;
    private Action last=Action.WAIT;
    private int row=-1,skipped,accepted,refreshes,claims,signature,stalled,previousRows;
    private boolean privileged;
    private int limit=-1;
    Step next(Screen s){
        if(s.page!=Page.UNKNOWN)entered=true;
        if(++stalled>(s.freeButton?55:16))return status(Action.STOP,"集合所 · 页面未更新，请检查");
        if(!s.equals(previous)||s.page==Page.UNKNOWN){
            previous=s;return status(Action.WAIT,"核对集合所页面");
        }
        Step decision=decide(s);
        if(decision.action!=Action.WAIT)stalled=0;
        return decision;
    }
    private Step decide(Screen s){
        Step wait=status(Action.WAIT,"等待任务状态更新");
        if(s.page==Page.COLLECT&&last==Action.CLAIM_ONE)return tap(Action.CONFIRM,1110,760,"确认领取全部奖励");
        if(s.page==Page.REWARD&&(last==Action.CONFIRM||last==Action.CLAIM_ONE))
            return tap(Action.DISMISS,1320,960,"领取完成");
        if(s.page==Page.ROSTER&&row>=0){
            if(last==Action.SEND||last==Action.BACK_OUT)return wait;
            if(s.chosen>0&&(!s.team||s.chosen>=2)&&(last==Action.PICK||last==Action.RECOMMEND))
                return tap(Action.SEND,2214,1040,"集合所 · 出发");
            if(last==Action.TAKE_ROW&&s.chosen==0){
                if(s.team&&s.candidate>=0)return tap(Action.RECOMMEND,1818,976,"选择推荐小队");
                if(s.candidate>=0)return tap(Action.PICK,1717+s.candidate%4*171,246+s.candidate/4*171,"选择可用忍者");
            }
            if(stalled>=5&&(last==Action.TAKE_ROW||last==Action.RECOMMEND||last==Action.PICK)){
                skipped|=1<<row;
                return tap(Action.BACK_OUT,223,1130,"无人可派，尝试其他任务");
            }
            return wait;
        }
        if(!s.listing())return wait;
        if(last==Action.TAKE_ROW){
            // Some unavailable missions show a toast without opening the roster.
            if(stalled<6||(s.rows&(1<<row))==0)return wait;
            skipped|=1<<row;row=-1;last=Action.WAIT;
        }
        if(last==Action.PICK||last==Action.RECOMMEND)return wait;
        if(last==Action.SEND){
            if((s.rows&(1<<row))!=0)return wait;
            accepted++;row=-1;last=Action.WAIT;
        }
        if(last==Action.BACK_OUT){row=-1;last=Action.WAIT;}
        if(last==Action.REFRESH&&s.page!=Page.EXHAUSTED){
            if(s.rows==0||s.signature==signature&&s.rows==previousRows)return wait;
            skipped=0;last=Action.WAIT;
        }
        if(s.claim>=0){
            if(last==Action.CLAIM_ONE||claims>=9)return wait;
            claims++;
            return tap(Action.CLAIM_ONE,1340+198*s.claim,285,"领取已完成任务");
        }
        if(s.page==Page.EXHAUSTED)return status(Action.DONE,"集合所 · 今日任务已接完");
        if(limit<0){privileged=s.vip;limit=s.vip?9-s.active:3-s.active;}
        if(!s.vip)privileged=false;
        if(accepted>=limit||!privileged&&(s.active>=3||accepted>=3))
            return status(Action.DONE,"集合所 · 已达到接取上限");
        int available=s.rows&~skipped;
        if(available!=0){
            row=Integer.numberOfTrailingZeros(available);
            return tap(Action.TAKE_ROW,2216,483+190*row,"接取第 "+(row+1)+" 个任务");
        }
        if(privileged&&s.freeButton&&refreshes<6){
            if(!s.free)return status(Action.WAIT,"等待超影免费次数显示");
            signature=s.signature;previousRows=s.rows;refreshes++;
            return tap(Action.REFRESH,2455,1105,"超影免费换组");
        }
        return status(Action.DONE,skipped!=0?"集合所 · 无可派忍者，已停止":"集合所 · 不使用金币换组");
    }
}
