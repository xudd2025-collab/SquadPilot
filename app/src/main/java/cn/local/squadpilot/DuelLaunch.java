package cn.local.squadpilot;

/** The blue ring can be empty during our own attacks too. Only recent
 * incoming damage can turn a visual candidate into a loss of control. */
final class DuelLaunch {
    private long impact,until,candidate;
    private int grounded;
    private DuelHud.Point previous;
    private long previousAt,displacedAt=-5000;
    private boolean combo;
    private long highTextAt=-5000,maskedAt=-5000;
    private float resting;
    private long restingAt;

    void reset(){
        impact=until=candidate=0;
        grounded=0;restingAt=0;previous=null;displacedAt=highTextAt=maskedAt=-5000;combo=false;
    }

    boolean pending(){return candidate!=0&&until==0;}

    boolean update(long now,DuelHud hud,boolean hurt,boolean chip,boolean dealing){
        boolean airborne=now<until;
        if(!airborne&&until!=0)reset();
        if(hurt||chip){
            combo=airborne||impact>0&&now-impact<=720;
            impact=now;
        }
        if(hud.self!=null){
            if(previous!=null&&now-previousAt<=420&&impact>0&&now-impact<=680){
                float shift=Math.abs(hud.self.x-previous.x)/hud.scale;
                if(shift>=60&&shift<=310&&Math.abs(hud.self.y-previous.y)<50*hud.scale)displacedAt=now;
            }
            previous=hud.self;previousAt=now;
        }
        if(impact==0||now-impact>1550||dealing&&!hurt&&!chip&&now-impact>300){
            if(impact!=0)reset();
            if(hud.self!=null&&!hurt&&!chip&&!hud.cues.damage){
                resting=hud.cues.air;
                restingAt=now;
            }
            return false;
        }
        // A new impact during the fall often obscures the character and
        // lowers the visual score. It cannot also be a landing observation.
        float score=hud.cues.air;
        boolean visible=hud.self!=null;

        // A fighter whose normal stance already scores high needs a rise
        // above the pre-hit baseline, even when damage repeats.
        boolean pushed=now-displacedAt<=400;
        if(hud.cues.highDigits&&now-impact<=550)highTextAt=now;
        boolean highText=hud.cues.highDigits&&now-impact<=460&&(combo||!visible&&resting>=.65f
                &&restingAt!=0&&impact-restingAt<=420);
        boolean lifted=visible&&score>=.65f&&(restingAt==0||impact-restingAt>1100
                ||score-resting>=.10f||pushed||highText);
        // Repeated damage with elevated numbers can bridge a covered blue ring.
        boolean maskedLift=highText&&(!visible||score>=.48f);
        lifted|=maskedLift;
        boolean repeat=lifted&&candidate!=0&&now>candidate&&now-candidate<=520;
        candidate=lifted&&now-impact<=680?now:0;
        if(!airborne&&repeat&&now-impact<=680){
            grounded=0;until=now+650;
            return true;
        }
        // During a multi-hit launch the opponent may cover our ring and
        // lower the pose score. Require the elevated numbers to clear first.
        if(airborne&&!visible)maskedAt=now;
        if(airborne&&(now-highTextAt<=280&&now-impact<=700
                ||combo&&now-maskedAt<=520&&now-impact<=800)){
            grounded=0;until=now+650;
            return true;
        }
        if(airborne&&visible&&score<.15f&&!hurt&&!chip&&!hud.cues.damage){
            reset();
            return false;
        }
        if(airborne&&(hurt||chip)){
            grounded=0;
            until=now+650;
        }else if(airborne&&!visible){
            grounded=0;
            until=Math.min(impact+1550,now+650);
        }else if(hud.self!=null){
            float confidence=hud.cues.air;
            // An impact can hide the character for one capture. Once
            // launched, allow a weaker view while the fighters overlap.
            if(airborne&&confidence>=.50f){
                grounded=0;
                until=now+650;
            }else if(airborne&&confidence<.32f){
                if(++grounded>=2)reset();
                else until=Math.max(until,now+550);
            }else grounded=0;
        }
        return now<until;
    }
}
