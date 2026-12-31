package cn.local.squadpilot;

/** Multi-output tactical prior. The two ordinary keys have independent online heads. */
final class DuelTactics {
    static final int INPUTS=12,HIDDEN=16,OUTPUTS=8;
    static final int OUTPUT_AT=(INPUTS+1)*HIDDEN;
    static final int SIZE=OUTPUT_AT+OUTPUTS*(HIDDEN+1);
    static float[] state(float gap,float offset,float closing,float risk,boolean follow,
                         boolean holding,boolean launched,float pause,Resources resources){
        return new float[]{Math.min(1.4f,gap/300),Math.min(1.4f,offset/75),
                closing,risk,follow?1:0,holding?1:0,launched?1:0,pause,
                resources.rebuild?1:0,resources.empty?1:0,resources.enemySub?1:0,1-resources.stock/3f};
    }
    static final class Resources {
        static final Resources FULL=new Resources(false,false,false,3);
        final boolean rebuild,empty,enemySub;
        final int stock;
        Resources(boolean rebuild,boolean empty,boolean enemySub,int stock){
            this.rebuild=rebuild;this.empty=empty;this.enemySub=enemySub;this.stock=stock;
        }
    }
    static void forward(float[] x,float[] weights,double[] h,double[] logits){
        int k=0;
        for(int i=0;i<HIDDEN;i++){
            double sum=weights[k++];
            for(float v:x)sum+=weights[k++]*v;
            h[i]=Math.tanh(sum);
        }
        for(int a=0;a<OUTPUTS;a++){
            double sum=weights[k++];
            for(double v:h)sum+=weights[k++]*v;
            logits[a]=sum;
        }
    }
    static double[] evaluate(float[] x){
        double[] logits=new double[OUTPUTS];
        forward(x,DuelTacticsWeights.W,new double[HIDDEN],logits);
        return logits;
    }
}
