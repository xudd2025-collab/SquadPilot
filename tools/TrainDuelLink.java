package cn.local.squadpilot;

import java.nio.file.*;
import java.time.LocalTime;
import java.util.*;
import java.util.regex.*;

/** Fit on completed practice gestures and later HP changes. No images or player identifiers. */
public final class TrainDuelLink {
    private record Row(float[] x,boolean hit){}
    private static final Pattern FRAME=Pattern.compile("duel=PRACTICE .*?hp=(\\d+)/(\\d+).*?down=(\\w+).*?blue=(\\S+) red=(\\S+)");
    private static final Pattern GESTURE=Pattern.compile("duel input completed (\\w+)");
    private static final Pattern SCALE=Pattern.compile(" scale=([0-9.]+)");
    private static void read(String path,List<Row> rows)throws Exception{
        long previous=-5000,lastHit=-5000,lastAction=-5000,lastPair=-5000;
        int hp=0,own=0;
        float dx=0,dy=0;
        boolean skill=false;
        float[] pending=null;
        for(String line:Files.readAllLines(Path.of(path))){
            long elapsed=line.startsWith("@")?Long.parseLong(line.substring(1,line.indexOf(' '))):-1;
            Matcher action=GESTURE.matcher(line);
            if(action.find()){
                String key=action.group(1);
                if(key.equals("PUNCH")||key.equals("HOLD")||key.equals("SKILL")){
                    lastAction=elapsed>=0?elapsed:previous;skill=key.equals("SKILL");
                }else if(key.equals("SUBSTITUTE")){lastHit=lastAction=-5000;pending=null;}
                continue;
            }
            Matcher f=FRAME.matcher(line);
            if(!f.find()){
                if(elapsed>=0&&line.contains("duel=PRACTICE")){pending=null;lastAction=lastHit=lastPair=-5000;}
                continue;
            }
            long now=elapsed>=0?elapsed:LocalTime.parse(line.substring(6,18)).toNanoOfDay()/1000000;
            var scale=SCALE.matcher(line);
            float s=scale.find()?Float.parseFloat(scale.group(1)):1.09f;
            int self=Math.min(208,Math.round(Integer.parseInt(f.group(1))*1.09f/s));
            int target=Math.min(208,Math.round(Integer.parseInt(f.group(2))*1.09f/s));
            if(line.contains("pose=HIGH")||line.contains("换人")||line.contains("等待保护")){
                pending=null;lastPair=lastHit=lastAction=-5000;
            }
            if(now-previous>900||now<=previous||target>hp+6||self>own+6){
                pending=null;lastHit=lastAction=lastPair=-5000;
            }
            int delta=hp-target;
            if(pending!=null&&delta>=-2&&delta<65&&own-self<70)
                rows.add(new Row(pending,delta>=2&&own-self<4));
            if(delta>=2&&delta<65&&now-lastAction<1500)lastHit=now;
            boolean blue=!f.group(4).equals("null"),red=!f.group(5).equals("null");
            if(blue&&red){
                String[] a=f.group(4).split(","),b=f.group(5).split(",");
                dx=Math.abs(Integer.parseInt(a[0])-Integer.parseInt(b[0]))/s;
                dy=Math.abs(Integer.parseInt(a[1])-Integer.parseInt(b[1]))/s;
                lastPair=now;
            }
            pending=now-lastAction<1500&&now-lastPair<2000&&!Boolean.parseBoolean(f.group(3))
                    ?DuelLink.features(dx,dy,blue,red,skill,now-lastHit):null;
            hp=target;own=self;previous=now;
        }
    }
    private static void report(String split,List<Row> rows,float[] w){
        int positive=0,tp=0,fp=0;
        double sum=0;
        for(var r:rows){
            double p=DuelLink.score(r.x,w);
            if(r.hit)positive++;
            if(p>=.5){if(r.hit)tp++;else fp++;}
            double d=p-(r.hit?1:0);sum+=d*d;
        }
        System.out.printf(Locale.ROOT,"%s n=%d positives=%d TP=%d FP=%d Brier=%.4f%n",split,rows.size(),positive,tp,fp,sum/rows.size());
    }
    public static void main(String[] args)throws Exception{
        var train=new ArrayList<Row>();
        var test=new ArrayList<Row>();
        for(String file:new String[]{"verify153/fix10","verify153/final5","verify153/pre155","verify156/live"})
            read(".local/"+file+".log",train);
        for(String file:args)if(!file.equals("--write")){
            int before=train.size();
            read(file,train);
            System.out.println(Path.of(file).getFileName()+" practice samples "+(train.size()-before));
        }
        read(".local/ai156/pilot.log",test);
        if(train.size()<100||test.size()<20)throw new IllegalStateException("Incomplete practice logs");
        float[] w=new float[8];
        for(int step=0;step<1000;step++){
            double[] g=new double[w.length];
            for(var r:train){
                double d=DuelLink.score(r.x,w)-(r.hit?1:0);
                for(int i=0;i<w.length;i++)g[i]+=d*r.x[i];
            }
            for(int i=0;i<w.length;i++)w[i]-=.37*(g[i]/train.size()+.004*w[i]);
        }
        report("train",train,w);report("test",test,w);
        if(Arrays.asList(args).contains("--write")){
            String values=Arrays.toString(w).replace("[","{").replace(",","f,").replace("]","f}");
            Files.writeString(Path.of("app/src/main/java/cn/local/squadpilot/DuelLinkWeights.java"),
                    "package cn.local.squadpilot;\n\n// Generated by tools/TrainDuelLink.java --write\nfinal class DuelLinkWeights {\n    static final float[] W="+values+";\n}\n");
        }else if(!Arrays.equals(w,DuelLinkWeights.W))throw new AssertionError("Regenerate weights");
    }
}
