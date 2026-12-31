package cn.local.squadpilot;

/** The blue ring can be empty during our own attacks too. Only recent
 * incoming damage can turn a visual candidate into a loss of control. */
final class DuelLaunch {
    private long impact,until;
    private int grounded;

    void reset(){
        impact=until=0;
        grounded=0;
    }

    boolean update(long now,DuelHud hud,boolean hurt,boolean chip,boolean dealing){
        boolean airborne=now<until;
        if(hurt||chip&&(airborne||!dealing&&hud.cues.air>=.60f))impact=now;
        if(impact==0||now-impact>1550||dealing&&!hurt&&!chip){
            reset();
            return false;
        }
        // A new impact during the fall often obscures the character and
        // lowers the visual score. It cannot also be a landing observation.
        if(airborne&&(hurt||chip)){
            grounded=0;
            until=now+650;
        }else if(hud.self!=null){
            float confidence=hud.cues.air;
            // An impact can hide the character for one capture. Once
            // launched, allow a weaker view while the fighters overlap.
            if(confidence>=(airborne?.32f:hurt?.35f:.60f)&&(airborne||now-impact<=680)){
                grounded=0;
                until=now+650;
            }else if(airborne&&confidence<.32f){
                if(++grounded>=2)reset();
                else until=Math.max(until,now+550);
            }
        }
        return now<until;
    }
}
