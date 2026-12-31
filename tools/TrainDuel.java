package cn.local.squadpilot;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** Refit the two marker classifiers on local annotations. No network or device. */
public final class TrainDuel {
    private final ArrayList<float[]> pos=new ArrayList<>(),neg=new ArrayList<>();
    private void frame(boolean own,String name,int bx,int by,int rx,int ry)throws Exception{
        BufferedImage frame=ImageIO.read(new File(".local/checks/"+name+".png"));
        if(frame.getWidth()!=1320){
            var scaled=new BufferedImage(1320,608,BufferedImage.TYPE_INT_RGB);
            var g=scaled.createGraphics();g.drawImage(frame,0,0,1320,608,null);g.dispose();frame=scaled;
        }
        int[] p=frame.getRGB(0,0,1320,608,null,0,1320);
        DuelMarker.locate(own,p,DuelMarker.mask(p,1320,608),1320,608,1,(x,y,f)->{
            double d=Math.hypot(x-(own?bx:rx),2.5*(y-(own?by:ry)));
            if(d<14&&f[1]>=.32f)pos.add(f.clone());
            else if(d>75)neg.add(f.clone());
        });
    }
    private void train(boolean own,boolean arcs)throws Exception{
        pos.clear();neg.clear();
        frame(own,"duel_practice",419,490,-1,-1);
        frame(own,"duel_practice2",424,490,1052,495);
        frame(own,"duel_p6",425,490,733,495);
        frame(own,"duel_p7",465,453,587,495);
        frame(own,"duel_skill2",684,490,938,495);
        frame(own,"trainer_009",775,540,950,493);
        frame(own,"duelmatch_030",894,488,-1,-1);
        frame(own,"duelmatch_034",898,489,80,493);
        frame(own,"duelmatch_041",947,456,356,469);
        frame(own,"duelmatch_042",911,456,781,469);
        frame(own,"duelmatch_063",380,457,749,474);
        frame(own,"duelmatch_066",-1,-1,964,472);
        frame(own,"duelmatch_093",899,450,111,488);
        frame(own,"duelmatch_100",-1,-1,-1,-1);
        frame(own,"duelmatch_108",908,482,747,480);
        frame(own,"duelmatch_158",-1,-1,-1,-1);
        if(arcs){
            frame(false,"air161_cast",0,0,365,495);
            frame(false,"air161_fall",0,0,358,488);
            frame(false,"air161_idle",0,0,940,490);
            frame(false,"air161_high",0,0,365,485);
            frame(false,"sample153_063",0,0,-1,-1);
            frame(false,"sample153_052",0,0,375,470);
            frame(false,"train152_026",0,0,625,436);
            frame(false,"now154_078",0,0,618,390);
        }
        // Balance both classes. Downsample negatives deterministically for fitting.
        float[] w=new float[arcs?12:9];
        java.util.Collections.shuffle(neg,new java.util.Random(150));
        for(int t=0;t<900;t++){
            double[] grad=new double[w.length];
            for(int sign:new int[]{-1,1}){
                var data=sign==1?pos:neg;
                int n=Math.min(data.size(),2500);
                for(int j=0;j<n;j++){
                    float[] v=data.get((j+t*211)%data.size());
                    double z=0;
                    for(int i=0;i<w.length;i++)z+=w[i]*v[i];
                    double delta=sign/(1+Math.exp(sign*z))/n;
                    for(int i=0;i<w.length;i++)grad[i]+=delta*v[i];
                }
            }
            for(int i=0;i<w.length;i++)w[i]+=2.3*(grad[i]-(i==0?0:.00035*w[i]));
        }
        System.out.println((own?"BLUE":arcs?"RED":"RED_CORE")+" "+pos.size()+" positives / "+neg.size()+" negatives "+
                Arrays.toString(w).replace(",","f,").replace("]","f}").replace("[","{"));
    }
    public static void main(String[] args)throws Exception{
        var t=new TrainDuel();t.train(true,false);t.train(false,false);t.train(false,true);
    }
}
