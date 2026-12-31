package cn.local.squadpilot;

/** Match the two specific fourfold options and the victory close hint.
 * Probe pairs are local contrasts relative to the center of the dialog, in 608p units.
 * A generic two-button popup is never enough to issue a tap.
 */
final class RaidSigns {
    static final int NONE=0, OFFER=1, VICTORY=2;
    static final RaidSigns UNKNOWN=new RaidSigns(NONE,0,0,0,false);
    final int kind,x,y,paidX;
    final boolean price100;
    RaidSigns(int kind,int x,int y,int paidX,boolean price100){
        this.kind=kind;this.x=x;this.y=y;this.paidX=paidX;this.price100=price100;
    }
    static final int[] QUESTION={
        -115,-54,-39,-25,98,-54,51,-41,-27,-34,-101,-18,41,-32,98,-23,-76,-32,8,-51,85,-9,-81,-56,
        -114,-8,10,-9,17,-9,87,-58,2,-55,-38,-57,51,-57,60,-11,116,-10,-60,-12,-71,-57,115,-8,
        -32,-8,-118,-26,116,-56,40,-57,-80,-9,-15,-12,-33,-57,38,-12,58,-9,-12,-51,-118,-35,-65,-58,
        74,-57,-85,-9,-7,-9,115,-28,24,-55,-118,-9,116,-33,69,-54,-58,-8,75,-9,-95,-57,-92,-53,
        36,-9,-39,-9,-53,-57,20,-57,99,-9,25,-9,-99,-9,92,-51,-10,-57,-26,-56,69,-35,-71,-9,
        -119,-58,92,-9,-19,-9,-1,-9,14,-32,-52,-54,116,-47,57,-58,-53,-33,1,-58,-118,-18,-112,-30,
    };
    static final int[] PRICE={
        -28,-18,-25,-18,-7,-10,-7,-25,-7,-29,-39,-25,-38,-29,-39,-9,-37,-9,-7,-13,-18,-29,-27,-28,
        -17,-9,-14,-11,-31,-29,-39,-15,-8,-19,-10,-28,-31,-9,-36,-28,-6,-27,-6,-18,-36,-25,-32,-11,
        -6,-9,-14,-28,-35,-9,-9,-11,-10,-29,-39,-27,-22,-9,-39,-10,
    };
    static final int[] LEFT={
        -70,36,-57,45,-127,42,-120,46,-49,51,-143,36,-96,56,-86,37,-144,33,-46,35,-94,32,-100,55,
        -45,32,-143,54,-142,52,-47,55,-70,55,-99,32,-118,32,-135,32,-119,56,-79,54,-45,45,-61,32,
        -78,32,-131,55,-142,40,-114,32,-83,52,-62,55,-45,54,-144,45,-127,57,-49,32,-104,32,-91,55,
        -54,32,-109,56,-106,56,-46,50,-142,32,-80,32,-61,53,-140,32,-137,55,-124,32,-88,32,-46,41,
    };
    static final int[] RIGHT={
        100,36,134,35,150,35,77,39,57,49,55,52,145,54,149,54,55,32,101,51,101,55,56,34,
        123,32,109,33,77,33,147,35,123,57,119,56,77,55,72,55,151,45,90,32,53,53,142,56,
        106,32,53,41,141,32,87,56,61,32,149,46,150,56,121,34,108,55,65,32,67,56,63,56,
        87,32,144,32,151,32,97,55,53,32,130,53,115,57,95,32,87,53,53,35,136,55,148,56,
    };
    static final int[] WIN={
        -28,-234,-167,-238,-110,-232,-10,-238,-71,-202,84,-238,54,-198,133,-238,-25,-185,37,-224,-118,-183,-131,-204,
        108,-179,2,-189,20,-162,80,-189,-79,-153,132,-189,76,-140,-167,-170,-132,-136,56,-108,-33,-136,-12,-100,
        125,-133,-116,-96,71,-92,-167,-88,-70,-98,-64,-88,15,-124,26,-69,127,-74,-55,-219,-143,-87,90,-69,
        -161,-118,-47,-166,14,-92,-97,-240,-5,-208,135,-69,-77,-229,-91,-132,-132,-225,136,-121,-34,-102,23,-143,
        -93,-114,97,-152,52,-150,-167,-132,126,-164,-83,-180,102,-106,-23,-68,-30,-161,-109,-68,-126,-159,-134,-168,
        67,-184,49,-163,-74,-179,-44,-138,38,-87,-158,-68,137,-105,96,-115,102,-67,-133,-240,49,-212,-169,-204,
        -122,-109,58,-69,-74,-130,-3,-145,-9,-123,136,-167,55,-126,35,-241,
    };
    static final int[] FOOT={
        53,271,-22,273,-29,265,-100,264,-94,266,82,278,100,268,23,264,8,264,-63,278,-58,267,104,262,
        74,265,49,279,30,273,0,279,-102,279,-43,263,-10,278,-99,280,-72,279,104,280,98,278,62,262,
        -47,278,-78,262,15,279,0,262,68,279,31,281,-74,262,-44,281,-15,263,83,262,103,263,-85,281,
        35,262,41,261,-100,270,-21,261,-29,279,-104,261,57,263,105,272,88,279,-59,261,-47,263,63,281,
    };
    private static int sample(int[] p,int w,int x,int y,float s,int dx,int dy){
        return p[(y+Math.round(dy*s))*w+x+Math.round(dx*s)];
    }
    private static int luminance(int c){return ((c>>16&255)+2*(c>>8&255)+(c&255))/4;}
    private static int score(int[] p,int w,int x,int y,float s,int[] model){
        int hits=0;
        for(int i=0;i<model.length;i+=4){
            int light=sample(p,w,x,y,s,model[i],model[i+1]);
            int dark=sample(p,w,x,y,s,model[i+2],model[i+3]);
            int a=luminance(light),b=luminance(dark);
            if(model==WIN){
                if((light>>16&255)>184&&(light&255)<110&&(light>>8&255)>45)hits++;
                if((dark>>16&255)<115&&b<81)hits++;
            }else if(model==FOOT){
                if(a>48 && (light&255)>51)hits++;
                if(b<40)hits++;
            }else if(model==LEFT||model==RIGHT){
                if((light>>16&255)>177&&(light>>8&255)>131&&(light&255)<154)hits++;
                if((dark>>8&255)<120)hits++;
            }else{
                if(a>160)hits++;
                if(b<118)hits++;
            }
        }
        return hits*200/model.length;
    }
    private static boolean cream(int c){return (c>>16&255)>194&&(c>>8&255)>183&&(c&255)>129;}
    static RaidSigns inspect(int[] p,int w,int h){
        if(w<h||h<290)return UNKNOWN;
        float base=Math.min(w/1060f,h/608f);
        int center=w/2,mid=h/2;
        int best=0;
        RaidSigns result=UNKNOWN;
        for(int k=-20;k<=4;k++){
            float s=base*(1f+k*.0125f);
            int pad=Math.round(284*s)+2;
            if(pad+4>=mid)continue;
            for(int dy=-4;dy<=4;dy++){
                int y=mid+dy;
                for(int x=center-w/30;x<=center+w/30;x++){
                    if(cream(sample(p,w,x,y,s,195,-56))
                            &&cream(sample(p,w,x,y,s,-194,30))
                            &&luminance(sample(p,w,x,y,s,170,-113))<140){
                        int question=score(p,w,x,y,s,QUESTION);
                        if(question<79)continue;
                        int left=score(p,w,x,y,s,LEFT),right=score(p,w,x,y,s,RIGHT);
                        if(left<74||right<74)continue;
                        int price=score(p,w,x,y,s,PRICE);
                        int total=question+left+right+price;
                        if(total>best){
                            best=total;
                            result=new RaidSigns(OFFER,x-Math.round(98*s),y+Math.round(43*s),
                                    x+Math.round(98*s),price>=87);
                        }
                    }else if((sample(p,w,x,y,s,-97,-187)>>16&255)>170
                            &&luminance(sample(p,w,x,y,s,-340,65))<70
                            &&luminance(sample(p,w,x,y,s,340,65))<70){
                        int win=score(p,w,x,y,s,WIN);
                        if(win>=86 && score(p,w,x,y,s,FOOT)>=75)
                            return new RaidSigns(VICTORY,x,y+Math.round(270*s),-1,false);
                    }
                }
            }
        }
        return result;
    }
}
