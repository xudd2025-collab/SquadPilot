package cn.local.squadpilot;

/** Estimate a second visible hit from recent feedback, even with hidden markers. */
final class DuelLink {
    static float[] features(float gap,float offset,boolean blue,boolean red,boolean skill,long sinceHit){
        return new float[]{1,Math.min(1,gap/260),Math.min(1,offset/75),blue?0:1,red?0:1,skill?1:0,
                Math.max(0,1-sinceHit/1200f),sinceHit<520?1:0};
    }
    static double score(float[] x,float[] weights){
        double value=0;
        for(int i=0;i<x.length;i++)value+=x[i]*weights[i];
        return 1/(1+Math.exp(-value));
    }
    static double predict(float gap,float offset,boolean blue,boolean red,boolean skill,long sinceHit){
        return score(features(gap,offset,blue,red,skill,sinceHit),DuelLinkWeights.W);
    }
}
