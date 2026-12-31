package cn.local.squadpilot;

/**
 * Recognises the Wealth lobby using independent title, lettering and button
 * probes. All reported positions are in the supplied frame's pixel space.
 * A partial match is not actionable: only remaining == 1 yields coordinates.
 */
final class WealthLobby {
    final boolean visible, settled;
    final int remaining, x, y, quickX, quickY;

    private WealthLobby(boolean visible, int remaining, Hit left, Hit right) {
        this(visible,remaining,left,right,false);
    }
    private WealthLobby(boolean visible,int remaining,Hit left,Hit right,boolean settled){
        this.visible=visible;this.settled=settled;
        this.remaining=remaining;
        x=left==null?-1:left.x;
        y=left==null?-1:left.y;
        quickX=right==null?-1:right.x;
        quickY=right==null?-1:right.y;
    }
    private static final WealthLobby NONE=new WealthLobby(false,-1,null,null);
    private static final WealthLobby UNCLEAR=new WealthLobby(true,-1,null,null);
    private static final WealthLobby SETTLED=new WealthLobby(true,0,null,null,true);
    private static final WealthLobby EMPTY=new WealthLobby(true,0,null,null);

    // Each probe is one light/dark pair, relative to a label's own center.
    private static final int[] TITLE = {
        82,20,-166,104, -242,-56,87,73, 257,-67,-147,64, -242,-4,133,50, 260,-12,286,89,
        89,-28,192,-86, -250,42,155,-104, -297,-40,-196,78, -178,45,-332,-27, -292,12,17,53,
        -120,-19,-63,104, 174,-2,231,-91, -332,76,186,64, -46,11,-195,16, -121,104,291,31,
        262,42,-193,-31, -42,54,-325,11, -203,-56,-275,-16, 175,-58,-308,104, -70,-26,202,-14,
        61,53,155,-38, -115,29,11,104, -204,-8,-20,67, -249,104,-368,45, 160,60,-222,-87,
    };
    private static final int[] REMAINING = {
        -67,4,-7,-19, 46,-7,73,-20, -22,-14,10,-20, 19,-9,77,2, -13,-8,31,-20,
        63,6,2,19, -67,-13,-33,-20, 4,-8,77,19, 61,-8,20,19, -31,-7,2,-19,
        29,-7,-7,19, -22,-4,-78,19, 20,5,-60,19, 42,5,-40,19, 51,5,-78,-20,
        -46,-13,40,-20, 6,6,-4,1, 27,11,77,-12, 56,14,-16,19, 68,14,62,19,
    };
    private static final int[] TIMES = {
        2,-9,17,-17, -13,-8,-7,-17, 11,-7,-18,16, 2,5,17,5, -12,6,12,-16,
        7,9,-12,-17, 11,13,-18,-17, 3,-15,3,16, -2,-5,-13,16, 10,-1,-18,-1,
        -6,14,17,0, 4,-1,-5,-12,
    };
    private static final int[] CHALLENGE = {
        32,5,44,-11, -32,-8,0,2, -10,-6,2,18, 30,-6,-25,-16, 13,1,20,-14,
        -31,3,8,-11, 14,-9,25,2, -18,-5,13,8, -19,3,-16,15, 26,13,44,16,
        -10,14,-37,-13, 9,15,7,-3, 17,15,19,-3, 37,15,-41,-1, -10,1,30,17,
        -10,-17,-9,20, 29,-16,12,21, -17,-14,44,-4, 38,-6,34,-20, 7,6,-25,-2,
    };
    private static final int[] QUICK = {
        66,-8,30,23, -50,-1,82,-1, 60,3,82,-13, 16,4,31,9, -11,-15,-8,23,
        21,-15,1,-15, 35,-12,61,-13, -22,-11,-67,-7, -34,-9,-57,-7, 52,-7,-59,4,
        -66,-1,18,14, -24,-1,42,18, -12,2,52,18, -34,5,-16,-19, 70,6,16,-18,
        -23,9,-42,2, -13,14,-83,3, 76,16,82,13, 7,-12,-20,17, 76,-8,2,18,
    };

    private static final int[] ONE = {
        1,0,-6,0, 1,-5,-5,-6, 1,5,6,7, 1,10,-6,9,
        1,-10,6,0, -4,-10,-6,5, 1,7,6,-7, 1,-3,-1,16
    };
    // After dismissal the game briefly shows 今日已完成挑战 on the map,
    // without the lobby's counter or any tappable button.
    private static final int[] DONE = {
        -165,-21,-188,-23, -109,-20,-134,-23, -44,-18,-35,-12, 17,-17,9,11,
        56,-11,28,-23, 90,-11,82,-23, 173,7,156,-23, -166,4,-156,-23,
        -98,-4,-112,-12, -71,-4,-63,-10, -3,-19,-26,13, 61,8,47,-23,
        119,-9,101,-20, 149,-12,136,-16, -150,-7,-158,-2, -125,-1,-89,-8,
        -65,21,-80,-2, -10,5,-8,20, 36,-9,28,-4, 127,21,110,21,
        140,4,156,-4, -187,-1,-188,9, -101,17,-134,-4, -39,21,-40,6,
        1,20,-17,-23, 34,10,73,8, 107,5,82,15, 171,-21,147,13,
    };
    private static final class Hit {
        int x,y,score;
        float scale;
    }

    static WealthLobby inspect(int[] pixels,int w,int h) {
        if(pixels==null || h<300 || w<=h || w>pixels.length/h)return NONE;
        return new Frame(pixels,w,h).scan();
    }
    private static final class Frame {
        final int[] pixels;
        final int w,h;
        Frame(int[] pixels,int w,int h){this.pixels=pixels;this.w=w;this.h=h;}

        WealthLobby scan() {
            float approx=Math.min(w/2100f,h/1216f);
            boolean solved=search(DONE,w/2-h/60,h*59/100,w/2+h/60,h*82/100,
                    approx*.70f,approx*1.20f,47)!=null;
            Hit title=search(TITLE,w*38/100,h/2,w*62/100,h*7/10,
                    approx*.70f,approx*1.20f,40);
            if(solved)return title==null?EMPTY:SETTLED;
            if(title==null)return NONE;
            Hit counter=near(REMAINING,title,-43,224,61,55,31);
            if(counter==null)return UNCLEAR;
            Hit times=near(TIMES,counter,145,0,19,6,17);
            if(times==null)return UNCLEAR;
            Hit one=near(ONE,times,-26,0,5,4,14);
            if(one==null||!narrowOne(one))return UNCLEAR;
            Hit left=near(CHALLENGE,counter,-141,123,38,33,29);
            Hit right=near(QUICK,counter,217,123,48,33,29);
            if(left==null||right==null)return UNCLEAR;
            float scale=(right.x-left.x)/358f;
            if(scale<title.scale*.90f||scale>title.scale*1.10f
                    ||Math.abs(right.y-left.y)>Math.max(3,scale*8)
                    ||!button(left,scale)||!button(right,scale))return UNCLEAR;
            return new WealthLobby(true,1,left,right);
        }

        // The right stem of a zero can by itself resemble a one. The space
        // immediately to the left must be blank for the full lower stem.
        private boolean narrowOne(Hit one){
            int left=one.x-Math.round(one.scale*16),right=one.x-Math.round(one.scale*6);
            int top=one.y-Math.round(one.scale*4),bottom=one.y+Math.round(one.scale*10);
            if(left<0||top<0||bottom>=h)return false;
            for(int y=top;y<=bottom;y++){
                for(int x=left;x<=right;x++){
                    if(light(pixels[y*w+x],ONE))return false;
                }
            }
            return true;
        }

        private boolean button(Hit button,float s){
            if(button.x-135*s<1||button.x+135*s>=w-1||button.y-52*s<1||button.y+54*s>=h-1)return false;
            int inside=0,edge=0;
            for(int side=-1;side<=1;side+=2){
                int x=button.x+Math.round(side*103*s);
                int outside=button.x+Math.round(side*134*s);
                for(int j=-25;j<=25;j+=10){
                    int y=button.y+Math.round(j*s);
                    int p=pixels[y*w+x],r=p>>16&255,g=p>>8&255,b=p&255;
                    if(r>196&&g>117&&g<235&&r-b>100)inside++;
                    if((pixels[y*w+outside]>>8&255)<106)edge++;
                }
            }
            return inside>=10&&edge>=10;
        }

        private Hit near(int[] model,Hit ref,int dx,int dy,int rx,int ry,int threshold){
            float s=ref.scale;
            return search(model,ref.x+Math.round((dx-rx)*s),ref.y+Math.round((dy-ry)*s),
                    ref.x+Math.round((dx+rx)*s),ref.y+Math.round((dy+ry)*s),s*.93f,s*1.07f,threshold);
        }

        private Hit search(int[] model,int left,int top,int right,int bottom,
                           float low,float high,int threshold){
            Hit best=new Hit();
            int[] offsets=new int[model.length/2];
            for(float s=low;s<=high;s*=1.018f){
                int dx=0,dy=0;
                for(int i=0;i<offsets.length;i++){
                    int x=Math.round(model[i*2]*s),y=Math.round(model[i*2+1]*s);
                    dx=Math.max(dx,Math.abs(x));dy=Math.max(dy,Math.abs(y));
                    offsets[i]=x+y*w;
                }
                int step=model==TITLE?Math.max(1,Math.round(7*s)):1;
                int xmax=Math.min(w-dx-1,right),ymax=Math.min(h-dy-1,bottom);
                for(int y=Math.max(dy,top);y<=ymax;y+=step){
                    for(int x=Math.max(dx,left);x<=xmax;x+=step){
                        int at=y*w+x;
                        if(!light(pixels[at+offsets[0]],model))continue;
                        int score=1;
                        for(int j=1;j<offsets.length;j++){
                            int v=pixels[at+offsets[j]];
                            if((j&1)==0?light(v,model):(v>>8&255)<105)score++;
                            if(score+offsets.length-j-1<Math.max(threshold,best.score+1))break;
                        }
                        if(score>=threshold&&score>best.score){
                            best.x=x;best.y=y;best.scale=s;best.score=score;
                        }
                    }
                }
            }
            return best.score==0?null:best;
        }

        private static boolean light(int p,int[] model){
            int r=p>>16&255,g=p>>8&255,b=p&255;
            if(model==TITLE)return r>180&&g>110&&r-b>92;
            if(model==DONE)return r>145&&g>135&&b>117&&Math.abs(r-g)<48;
            if(model==REMAINING)return Math.min(r,Math.min(g,b))>132;
            if(model==CHALLENGE||model==QUICK)return g>145&&r>158&&b>74;
            return r>145&&g>118&&r-b>70;
        }
    }
}
