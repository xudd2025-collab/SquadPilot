package cn.local.squadpilot;

/** Separate the full-page exit from an inset dialog close button. */
final class LobbyExit {
    private static final int[] ON={0,0,-4,-3,4,-3,-10,-9,-14,-12,-18,-12,-12,-16,
            11,-9,16,-12,21,-14,-3,5,5,6};
    private static final int[] OFF={0,-14,1,-11,-19,1,22,0,0,15,17,11,-16,10};
    static int[] locate(int[] pixels,int w,int h){
        return search(pixels,w,h,false);
    }
    static int[] dialog(int[] pixels,int w,int h){
        return search(pixels,w,h,true);
    }
    private static int[] search(int[] pixels,int w,int h,boolean inset){
        if(h<300||w<=h)return null;
        int[] result=null;
        int best=17;
        float size=Math.min(h/608f,w/1060f);
        int top=inset?h/10:0,bottom=inset?h*36/100:(int)(h*.096f);
        int left=inset?w*60/100:w-Math.round(h*.21f),right=inset?w*90/100:w;
        for(float s=size*.76f;s<size*1.20f;s*=1.06f){
            int margin=(int)Math.ceil(23*s);
            for(int y=Math.max(top,margin);y<bottom;y++)for(int x=left;x<Math.min(right,w-margin);x++){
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
