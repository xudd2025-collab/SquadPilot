package cn.local.squadpilot;

// All coordinates are in the reference game's 960 x 442 space.
// A match carries its transform all the way to the gesture.
record TaskView(int[] pixels,int w,int h,float left,float top,float sx,float sy) {
    record Bounds(float x,float y,float scaleX,float scaleY){
        int tapX(int a,int width){return Math.round((x+a*scaleX)*width);}
        int tapY(int b,int height){return Math.round((y+b*scaleY)*height);}
    }
    Bounds bounds(){return new Bounds(left/w,top/h,sx/w,sy/h);}
    int pixel(int x,int y){
        int col=(int)(left+(x+.5f)*sx),row=(int)(top+(y+.5f)*sy);
        return col<0||row<0||col>=w||row>=h?0:pixels[row*w+col];
    }
    static GlyphFinder.Result village(GlyphFinder finder,int[] p,int w,int h,boolean rank){
        var raw=finder.find(p,w,h);
        int nh=Math.round(w*1216f/2640);
        if(raw.rankAmbiguous||raw.village()&&(!rank||raw.rank!=null)||Math.abs(nh-h)<5)return raw;
        int[] normal=new int[w*nh];
        for(int i=0;i<nh;i++)System.arraycopy(p,(int)((i+.5)*h/nh)*w,normal,i*w,w);
        var map=finder.find(normal,w,nh);
        if(!map.village()||rank&&map.rank==null)return raw;
        var r=map.rank;
        if(r!=null)map.rank=new GlyphFinder.Hit(r.x,r.y*h/nh,r.w,r.h*h/nh,r.score);
        return map;
    }
    static TaskView[] layouts(int[] p,int w,int h){
        float x=w/960f,y=h/442f,k=Math.min(x,y);
        return new TaskView[]{
            new TaskView(p,w,h,0,0,x,y),
            new TaskView(p,w,h,(w-960*k)/2,(h-442*k)/2,k,k),
            new TaskView(p,w,h,(w-960*y)/2,0,y,y),
            new TaskView(p,w,h,0,(h-442*x)/2,x,x)
        };
    }
}
