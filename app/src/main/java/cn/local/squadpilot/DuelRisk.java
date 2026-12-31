package cn.local.squadpilot;

/** Causal, two-frame injury forecast. Same input pipeline on Android and in TrainDuelRisk. */
final class DuelRisk {
    static final int INPUTS=10, HIDDEN=5;
    private DuelHud previous;
    private int previousHp;
    private long previousAt;

    void reset(){previous=null;}

    float[] features(long now,DuelHud hud,int hp){
        DuelHud old=previous;
        long dt=now-previousAt;
        if(dt<=0||dt>1100||old!=null&&Math.abs(hud.scale-old.scale)>.02f)old=null;
        boolean pair=hud.self!=null&&hud.enemy!=null;
        float dx=pair?(hud.enemy.x-hud.self.x)/hud.scale:0;
        float dy=pair?(hud.enemy.y-hud.self.y)/hud.scale:0;
        float closing=0,approach=0;
        if(pair&&old!=null&&old.self!=null&&old.enemy!=null){
            float prior=(old.enemy.x-old.self.x)/old.scale;
            if(dx*prior>0){
                float speed=400f/Math.max(dt,180);
                closing=unit((Math.abs(prior)-Math.abs(dx))*speed/155);
                approach=unit((old.enemy.x-hud.enemy.x)*Math.signum(dx)*speed/(120*hud.scale));
            }
        }
        float loss=old==null||previousHp==0||hp==0?0:unit((previousHp-hp)/(9*hud.scale));
        float[] x={hud.cues.damage?1:0,hud.cues.light,hud.cues.burst?1:0,
                old!=null&&old.cues.damage?1:0,old==null?0:old.cues.light,loss,
                hud.combo!=0?1:0,pair?unit(1-Math.abs(dx)/440)*unit(1-Math.abs(dy)/120):0,
                closing,approach};
        previous=hud;previousAt=now;previousHp=hp;
        return x;
    }
    private static float unit(float v){return Math.max(0,Math.min(1,v));}

    static double forward(float[] x,float[] w,double[] hidden){
        int k=0;
        for(int j=0;j<HIDDEN;j++){
            double z=w[k++];
            for(int i=0;i<INPUTS;i++)z+=x[i]*w[k++];
            hidden[j]=Math.tanh(z);
        }
        double logit=w[k++];
        for(double v:hidden)logit+=v*w[k++];
        return 1/(1+Math.exp(-logit));
    }
    double forecast(long now,DuelHud hud,int hp){
        return forward(features(now,hud,hp),DuelRiskWeights.W,new double[HIDDEN]);
    }
}
