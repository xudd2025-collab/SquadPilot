package cn.local.squadpilot;

/** Separate the full-page exit from an inset dialog close button. */
final class LobbyExit {
    private static final int[] ON={0,0,-4,-3,4,-3,-10,-9,-14,-12,-18,-12,-12,-16,
            11,-9,16,-12,21,-14,-3,5,5,6};
    private static final int[] OFF={0,-14,1,-11,-19,1,22,0,0,15,17,11,-16,10};
    static int[] locate(int[] pixels,int w,int h){
        return search(pixels,w,h,false,w,h);
    }
    static int[] locate(int[] pixels,int w,int h,int contentW,int contentH){
        return search(pixels,w,h,false,contentW,contentH);
    }
    static int[] dialog(int[] pixels,int w,int h){
        return search(pixels,w,h,true,w,h);
    }
    private static int[] search(int[] pixels,int w,int h,boolean inset,int contentW,int contentH){
        if(contentH<300||contentW<=contentH||contentW>w||contentH>h)return null;
        int[] result=null;
        int best=17;
        float size=Math.min(contentH/608f,contentW/1060f);
        int padX=(w-contentW)/2,padY=(h-contentH)/2;
        int top=inset?h/10:padY,bottom=inset?h*36/100:padY+(int)(contentH*.096f);
        int right=inset?w*90/100:padX+contentW,left=inset?w*60/100:right-Math.round(contentH*.21f);
        for(float s=size*.76f;s<size*1.20f;s*=1.06f){
            int margin=(int)Math.ceil(23*s);
            for(int y=Math.max(top,padY+margin);y<bottom;y++)for(int x=left;x<Math.min(right,padX+contentW-margin);x++){
                int at=y*w+x;
                if(!orange(pixels[at]))continue;
                int hits=count(ON,true,pixels,w,at,s);
                if(hits<11)continue;
                int score=hits+count(OFF,false,pixels,w,at,s);
                if(score>best){best=score;result=new int[]{x,y};}
            }
        }
        return result;
    }
    private static int count(int[] list,boolean want,int[] colors,int w,int pos,float scale){
        int n=0;
        for(int i=0;i<list.length;i+=2){
            int c=colors[pos+Math.round(list[i]*scale)+w*Math.round(list[i+1]*scale)];
            if(want==orange(c))n++;
        }
        return n;
    }
    private static boolean orange(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return r>162&&r-g>78&&g-b>12;
    }
}
