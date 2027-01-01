package cn.local.squadpilot;

import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Sparse light/dark stroke probes. Positions are relative to the glyph, never the screen. */
final class GlyphFinder {
    static final class Hit {
        final int x,y,w,h,score;
        Hit(int x,int y,int w,int h,int score){this.x=x;this.y=y;this.w=w;this.h=h;this.score=score;}
        boolean same(Hit other){
            return Math.abs(x+w/2-other.x-other.w/2)<Math.max(w,other.w)
                && Math.abs(y+h/2-other.y-other.h/2)<Math.max(h,other.h)/2;
        }
        @Override public String toString(){return x+","+y+" "+w+"x"+h+" ("+score+"%)";}
    }
    static final class Result {
        Hit hall,rank;
        boolean rankAmbiguous;
        boolean hallAmbiguous;
        Hit raid;
        boolean ambiguous;
        Hit wealth;
        boolean wealthAmbiguous;
        Hit trial,duel,challenge; boolean challengeAmbiguous;
        boolean trialAmbiguous;
        boolean duelAmbiguous;
        final List<Hit> landmarks=new ArrayList<>();
        boolean village(){return landmarks.size()>=2;}
    }
    private static final class Model {
        final boolean hall,rank;
        final boolean raid,wealth,duel,trial,challenge;
        final int width,height;
        final int[] samples;
        Model(String[] columns){
            rank="RANK".equals(columns[0]);
            hall="HALL".equals(columns[0]);
            raid="RAID".equals(columns[0]);wealth="WEALTH".equals(columns[0]);
            challenge="CHALLENGE".equals(columns[0]);trial="TRIAL".equals(columns[0]);duel="DUEL".equals(columns[0]);
            width=Integer.parseInt(columns[1]);height=Integer.parseInt(columns[2]);
            samples=new int[columns.length-3];
            for(int i=0;i<samples.length;i++)samples[i]=Integer.parseInt(columns[3+i]);
        }
    }
    private final List<Model> models=new ArrayList<>();
    GlyphFinder(InputStream source) throws IOException {
        try(BufferedReader r=new BufferedReader(new InputStreamReader(source,StandardCharsets.US_ASCII))){
            String line;
            while((line=r.readLine())!=null)models.add(new Model(line.split(",")));
        }
    }
    Result find(int[] pixels,int width,int height){return find(pixels,width,height,false);}
    Result find(int[] pixels,int width,int height,boolean hall){
        byte[] map=new byte[pixels.length];
        int[] lights=new int[pixels.length];int count=0;
        for(int i=0;i<pixels.length;i++){
            int p=pixels[i],r=p>>16&255,g=p>>8&255,b=p&255;
            int min=Math.min(r,Math.min(g,b)),max=Math.max(r,Math.max(g,b));
            if(min>147 && max-min<74){map[i]=1;lights[count++]=i;}
            else if(max<118)map[i]=-1;
        }
        Result result=new Result();
        // Avoid a pathological scan of white loading screens.
        if(count>pixels.length*.5)return result;
        for(Model model:models){
            if(model.hall&&!hall)continue;
            // Do not skip a task label just because two other landmarks matched.
            if(result.village()&&!model.hall&&!model.raid&&!model.wealth&&!model.duel&&!model.trial&&!model.challenge)continue;
            int[] offset=new int[model.samples.length/2];
            Hit best=null;
            float relative=Math.min(height/1216f,width/1900f);
            float minScale=Math.max(.125f,relative*.47f), maxScale=relative*1.6f;
            for(float scale=minScale;scale<maxScale;scale*=1.026f){
                int w=Math.round(model.width*scale),h=Math.round(model.height*scale);
                if(w<8||w>=width||h>=height)continue;
                for(int j=0;j<offset.length;j++){
                    offset[j]=Math.min(w-1,(int)((model.samples[j*2]+.5f)*scale))
                            +Math.min(h-1,(int)((model.samples[j*2+1]+.5f)*scale))*width;
                }
                for(int i=0;i<count;i++){
                    int start=lights[i]-offset[0];
                    if(start<0||start>=(height-h+1)*width||start%width>width-w)continue;
                    if(map[start+offset[1]]!=-1||map[start+offset[2]]!=1)continue;
                    int hits=3;
                    for(int j=3;j<16;j++)if(map[start+offset[j]]==((j&1)==0?1:-1))hits++;
                    if(hits<13)continue;
                    for(int j=16;j<52;j++)if(map[start+offset[j]]==((j&1)==0?1:-1))hits++;
                    if(hits<40)continue;
                    for(int j=52;j<offset.length;j++)if(map[start+offset[j]]==((j&1)==0?1:-1))hits++;
                    int score=hits*100/offset.length;
                    if(score<78)continue;
                    Hit found=new Hit(start%width,start/width,w,h,score);
                    if(best!=null && !best.same(found)){
                        if(model.rank)result.rankAmbiguous=true;
                        if(model.hall)result.hallAmbiguous=true;
                        if(model.raid)result.ambiguous=true;
                        if(model.wealth)result.wealthAmbiguous=true;
                        if(model.challenge)result.challengeAmbiguous=true; if(model.trial)result.trialAmbiguous=true;
                        if(model.duel)result.duelAmbiguous=true;
                    }
                    if(best==null||score>best.score)best=found;
                }
            }
            if(model.hall)result.hall=best;
            else if(model.raid)result.raid=best;
            else if(model.wealth)result.wealth=best;
            else if(best!=null){
                if(model.challenge)result.challenge=best; if(model.trial)result.trial=best;
                if(model.rank)result.rank=best;
                if(model.duel)result.duel=best; // Still counts as a village landmark.
                boolean unique=true;
                for(Hit other:result.landmarks)if(other.same(best))unique=false;
                if(unique)result.landmarks.add(best);
            }
        }
        return result;
    }
}

