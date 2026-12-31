package cn.local.squadpilot;

import cn.local.squadpilot.DuelHud.Point;

/** Pose evidence at a ground marker. A ring is a floor coordinate, not a body. */
final class DuelPose {
    enum State { UNKNOWN, VISIBLE, HIGH, DOWN }

    private static int light(int c){return ((c>>16&255)+2*(c>>8&255)+(c&255))/4;}
    // Compare vertical contours and broad low silhouettes on both sides.
    // Pool mirrored patches so the same classifier works facing either way.
    static float[] features(int[] p,int w,int h,float s,Point red,Point blue){
        Point at=red!=null?red:new Point(blue.x,blue.y+Math.round(10*s));
        int step=Math.max(1,Math.round(4*s));
        float[] x=new float[4+5*3*5];
        x[0]=1;
        if(blue!=null){
            x[1]=Math.max(0,1-Math.abs(at.x-blue.x)/(120*s));
            x[2]=x[1]*Math.max(-1,Math.min(1,(at.y-blue.y)/(42*s)));
        }
        x[3]=red==null?1:0;
        int k=4;
        for(int band=0;band<5;band++)for(int strip=0;strip<3;strip++){
            int dark=0,bright=0,edges=0,lines=0,total=0;
            int left=0,right=0;
            for(int dx=2+40*strip;dx<40*(strip+1);dx+=4)for(int sign=-1;sign<=1;sign+=2){
                int px=at.x+Math.round(sign*dx*s);
                if(px<step||px>=w-step)continue;
                for(int dy=4+40*band;dy<=40*(band+1);dy+=4){
                    int py=at.y-Math.round(dy*s);
                    if(py<step||py>=h-step)continue;
                    int i=py*w+px,v=light(p[i]);
                    total++;
                    if(v<94){dark++;if(sign<0)left++;else right++;}
                    if(v>210)bright++;
                    if(Math.abs(v-light(p[i-step]))>36)edges++;
                    if(Math.abs(v-light(p[i-step*w]))>36)lines++;
                }
            }
            float r=1f/Math.max(1,total);
            x[k++]=r*dark;x[k++]=2*r*Math.min(left,right);x[k++]=r*bright;
            x[k++]=3*r*edges;x[k++]=3*r*lines;
        }
        return x;
    }

    // The blue marker stays on the ground while its owner is launched.
    // Look for occlusion of the ring and of the ground directly above
    // it. A wider crop would mostly describe the map or the other fighter.
    static float[] selfFeatures(int[] p,int w,int h,float s,Point self){
        float[] x=new float[1+4*2*6];
        x[0]=1;
        int step=Math.max(1,Math.round(3*s));
        int k=1;
        for(int band=0;band<4;band++)for(int strip=0;strip<2;strip++){
            int count=0,clear=0,edges=0,left=0,right=0,cyan=0,total=0;
            for(int dx=2+strip*28;dx<28*(strip+1);dx+=3)for(int sign=-1;sign<=1;sign+=2){
                int px=self.x+Math.round(sign*dx*s);
                if(px<step||px>=w-step)continue;
                for(int dy=band*32-7;dy<band*32+25;dy+=3){
                    int py=self.y-Math.round(dy*s);
                    if(py<step||py>=h-step)continue;
                    int i=py*w+px,c=p[i],v=light(c);
                    int delta=Math.abs(v-light(p[i-step]));
                    if(v<95){if(sign<0)left++;else right++;}
                    if(v>125&&delta<18)clear++;
                    if(delta>32)edges++;
                    if((c&255)>180&&(c&255)-(c>>16&255)>60&&(c>>8&255)>145)cyan++;
                    count++;total+=v;
                }
            }
            float r=(band==3?.65f:1f)/Math.max(1,count);
            x[k++]=r*total/160;x[k++]=r*(left+right);x[k++]=2*r*Math.min(left,right);
            x[k++]=r*clear;x[k++]=3*r*edges;x[k++]=2*r*cyan;
        }
        return x;
    }
    static double score(float[] x,float[] weights){
        double z=0;
        for(int i=0;i<x.length;i++)z+=x[i]*weights[i];
        return 1/(1+Math.exp(-z));
    }

    static State classify(int[] p,int w,int h,float s,Point red,Point blue,boolean wide){
        if(red==null&&(!wide||blue==null))return State.UNKNOWN;
        float[] x=features(p,w,h,s,red,blue);
        return classify(x,wide,DuelPoseWeights.HIGH,DuelPoseWeights.DOWN);
    }
    static State classify(float[] x,boolean wide,float[] high,float[] down){
        if(x[3]==0&&score(x,high)>=.70)return State.HIGH;
        if(score(x,down)>=(wide?.51:.70))return State.DOWN;
        return x[3]>0?State.UNKNOWN:State.VISIBLE;
    }
}
