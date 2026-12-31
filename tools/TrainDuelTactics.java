package cn.local.squadpilot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import static cn.local.squadpilot.DuelTactics.*;

/**
 * Synthetic preference examples for cold start. These are design labels,
 * not measured rewards or recordings of a human player. All keys can be
 * scored even when absent. Only the controller knows what is legal now.
 */
public final class TrainDuelTactics {
    // gap, offset, approach %, danger %, hit, pressing, launch, pause % |
    // punch, skill, scroll, summon, approach, evade, sustain, chase |
    // optional: rebuild reserve, no skills, opponent substituted, stock left
    private static final int[][] DEMOS={
        { 28,12,  0,15,0,0,0,  0, 90,52,31,16,12,14, 8, 7},
        { 95, 8,  0,22,0,0,0,  0, 85,53,35,19,13,14, 8, 7},
        { 92,47,  0,28,0,0,0,  0, 78,57,39,20,30,22,10, 9},
        {130, 8,  0,20,0,0,0,  0, 73,61,41,23,24,16, 7, 6},
        {158,14,  0,23,0,0,0,  0, 46,74,51,24,34,21,10,15},
        {191,24,  0,25,0,0,0,  0, 28,78,55,30,38,21,10,21},
        {231,22,  0,25,0,0,0,  0, 16,88,44,23,25,24, 9,28},
        {274,10,  0,26,0,0,0,  0,  9,93,32,19,21,25, 9,33},
        {330,16,  0,28,0,0,0,  0,  7,87,17,16,29,21, 9,39},
        {362,32,  0,37,0,0,0,  0,  7,84,14,19,37,28, 9,39},
        {394,18, 25,28,0,0,0,  0,  6,80,16,18,44,23, 9,37},
        {430, 6,  0,32,0,0,0,  0,  6,16,13,23,85,20, 9,47},
        {115,85,  0,25,0,0,0,  0, 17,28,39,18,81,24,16,12},
        {330,94,  0,33,0,0,0,  0,  7,19,12,30,82,26,10,30},
        { 44, 5, 95,10,0,0,0,  0, 24,65,91,38,11,73,10,10},
        { 74,10, 85,32,0,0,0,  0, 34,71,89,49, 9,63,10,10},
        {108,17, 90,13,0,0,0,  0, 31,76,89,45,10,71,10,10},
        {143,25,100,35,0,0,0,  0, 22,77,85,56,12,62,10,10},
        {223,21, 85,29,0,0,0,  0, 14,88,56,72,25,57, 6,12},
        {270,12,100,32,0,0,0,  0,  8,85,40,82,31,57, 8,19},
        {297,50, 93,32,0,0,0,  0,  7,84,22,22,36,57, 7,22},
        {415,30,100,31,0,0,0,  0,  4,83,11,21,41,37, 8,28},
        {107,83, 91,30,0,0,0,  0, 12,32,47,23,46,70,12,18},
        { 82,14,  0,62,0,0,0,  0, 26,48,66,43,14,80,14,12},
        {183,40, 20,70,0,0,0,  0, 10,41,57,46,14,90,10,10},
        {263,21, 40,60,0,0,0,  0,  8,51,31,66,19,82, 6,10},
        {112,18,100,85,0,0,0,  0,  5,26,49,21, 8,95, 5,10},
        { 70,11,  0,17,0,1,0, 13, 39,35,23,13,13,18,90,16},
        {130,35,  0,23,0,1,0, 38, 31,44,29,12,24,18,78,25},
        {116,22,  0,20,0,1,0,100, 22,74,52,21,40,29,32,29},
        { 86,14, 90,49,0,1,0, 45, 12,56,75,38,17,80,26,11},
        { 85,23,  0,68,0,1,0, 45, 15,41,50,25,13,89,12,10},
        { 65, 7,  0, 7,1,1,0,  0, 50,26,15,11, 8, 7,97,11},
        {129,46,  0,13,1,1,0,  8, 44,49,17,15,11, 8,92,21},
        {168,28, 30,16,1,1,0, 15, 28,57,24,19,20,10,82,35},
        {124,17,  0,15,1,1,0, 80, 34,83,31,14,15,12,51,25},
        {115,21,  0,13,1,0,0,  0, 87,61,21,18, 9,11,47,20},
        {183,31,  0,15,1,0,0,  0, 40,84,36,22,23,12,39,38},
        {190,18,  0,15,1,1,1,  0, 29,88,30,20,25,12,35,71},
        {209,47,  0,26,1,1,1,  0, 14,94,21,18,28,10,13,56},
        {220,44,  0,20,1,0,1,  0, 19,92,26,19,23,11,22,68},
        {246,16,  0,14,1,1,1, 10, 13,85,23,25,23, 7,16,74},
        {309,34,  0,22,1,0,1,  0,  8,80,14,25,31,12,12,73},
        {420,14,  0,25,1,1,1,  0,  7,24,12,29,45,11, 8,95},
        { 61,18,  0,14,0,0,0,  0, 29,94,24,10,17,16,10,12, 1,0,0,3},
        {115,15,  0,24,0,0,0,  0, 32,94,32,11,15,19,12,14, 1,0,0,1},
        {169,45, 58,36,0,0,0,  0, 10,91,47,16,13,48,11,15, 1,0,0,2},
        {285,25,  0,23,0,0,0,  0,  8,95,26,10,23,27,10,25, 1,0,0,2},
        {381,14, 25,34,0,0,0,  0,  7,92,18,11,38,29,10,32, 1,0,0,3},
        { 94,11,  0,15,1,1,0,  0, 54,52,21,10,14,10,96,12, 1,0,0,3},
        { 85,13,  0,20,0,0,0,  0, 81,18,35,27,14,19,10,11, 0,1,0,3},
        {197,37, 95,44,0,0,0,  0, 11,15,63,86,15,68,10,12, 0,1,0,3},
        {310,19, 83,32,0,0,0,  0,  8,18,22,82,33,55, 9,18, 0,1,0,2},
        {271,33,  0,23,0,0,0,  0, 11,23,29,44,66,31, 8,25, 0,1,0,3},
        {113,35, 78,49,0,0,0,  0, 16,14,72,51,14,78, 9,12, 1,1,0,1},
        {187,27, 67,56,0,0,0,  0, 12,17,59,93,14,71, 9,12, 1,1,0,3},
        {312,12,  0,19,0,0,0,  0, 10,21,28,23,71,26, 7,19, 0,1,0,1},
        { 58,17,  0,15,0,0,0,  0,  4,11,19,99, 5,48, 5, 5, 0,0,1,3},
        {142,36, 57,39,0,0,0,  0,  4,12,20,98, 5,61, 5, 5, 1,0,1,2},
        {193,39,  0,18,0,0,0,  0,  6,12,14,96, 6,64, 5, 5, 0,0,1,1},
        {118,22,  0,35,0,0,0,  0,  6,11,18,98, 5,61, 5, 5, 1,1,1,1},
        {285,64,  0,22,0,0,0,  0,  6,13,18,37,18,84, 5, 5, 0,0,1,2},
        {360,51,  0,33,0,0,0,  0,  6,12,19,13,18,92, 5, 5, 0,1,1,3}
    };
    private static float[] state(int[] r){
        var resources=r.length==16?DuelTactics.Resources.FULL:new DuelTactics.Resources(
                r[16]!=0,r[17]!=0,r[18]!=0,r[19]);
        return DuelTactics.state(r[0],r[1],r[2]/100f,r[3]/100f,r[4]!=0,r[5]!=0,r[6]!=0,r[7]/100f,resources);
    }
    public static void main(String[] args)throws Exception{
        float[] w=new float[SIZE];
        Random seed=new Random(156);
        for(int i=0;i<w.length;i++)w[i]=(float)(seed.nextGaussian()*.25);
        double[] h=new double[HIDDEN],z=new double[OUTPUTS],back=new double[HIDDEN];
        for(int epoch=0;epoch<3500;epoch++){
            double[] g=new double[w.length];
            for(int[] r:DEMOS){
                float[] x=state(r);
                forward(x,w,h,z);
                java.util.Arrays.fill(back,0);
                int k=OUTPUT_AT;
                for(int a=0;a<OUTPUTS;a++){
                    double delta=1/(1+Math.exp(-z[a]))-r[8+a]/100.;
                    g[k++]+=delta;
                    for(int j=0;j<HIDDEN;j++){
                        back[j]+=delta*w[k];
                        g[k++]+=delta*h[j];
                    }
                }
                k=0;
                for(int j=0;j<HIDDEN;j++){
                    double d=back[j]*(1-h[j]*h[j]);
                    g[k++]+=d;
                    for(float v:x)g[k++]+=v*d;
                }
            }
            for(int i=0;i<w.length;i++)w[i]-=.44*(g[i]/DEMOS.length+.00025*w[i]);
        }
        int matches=0;
        for(int[] r:DEMOS){
            forward(state(r),w,h,z);
            int a=0,b=0;
            for(int i=1;i<OUTPUTS;i++){
                if(z[i]>z[a])a=i;
                if(r[i+8]>r[b+8])b=i;
            }
            if(a==b)matches++;
        }
        System.out.println("Training preferences reproduced: "+matches+"/"+DEMOS.length);
        if(args.length==0){
            if(!java.util.Arrays.equals(w,DuelTacticsWeights.W))throw new AssertionError("Regenerate weights");
            return;
        }
        if(!args[0].equals("--write"))throw new IllegalArgumentException();
        var src=new StringBuilder("package cn.local.squadpilot;\n\n// Generated by tools/TrainDuelTactics.java --write\nfinal class DuelTacticsWeights {\n    static final float[] W={\n");
        for(int i=0;i<w.length;i++){
            int col=i<OUTPUT_AT?i%(INPUTS+1):(i-OUTPUT_AT)%(HIDDEN+1);
            if(col==0)src.append("        ");
            src.append(w[i]).append("f,");
            if(col==(i<OUTPUT_AT?INPUTS:HIDDEN))src.append('\n');
        }
        Files.writeString(Path.of("app/src/main/java/cn/local/squadpilot/DuelTacticsWeights.java"),src.append("    };\n}\n"));
    }
}
