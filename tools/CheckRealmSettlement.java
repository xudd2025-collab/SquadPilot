package cn.local.squadpilot;
import static cn.local.squadpilot.RealmFlow.State.*;
class CheckRealmSettlement {
    static RealmFlow.Frame frame(RealmFlow.State state){
        return new RealmFlow.Frame(state,0,0,0,0,1,1);
    }
    public static void main(String[] args){
        RealmFlow flow=new RealmFlow();
        assert !flow.act(frame(BATTLE),0);
        assert !flow.act(frame(UNKNOWN),2000);
        for(int i=3;i<=35;i++){
            assert !flow.act(frame(CARDS),i*1000);
            assert !flow.ended(i*1000);
        }
        assert !flow.act(frame(PRIZE),36000);
        assert flow.act(frame(PRIZE),36700);
        assert !flow.act(frame(PRIZE),37200);
        assert !flow.act(frame(UNKNOWN),38300);
        assert !flow.act(frame(REMATCH),40000)&&!flow.returned;
        assert !flow.act(frame(REMATCH),41000)&&flow.returned&&flow.sawPrize;
        RealmFlow resume=new RealmFlow();
        assert !resume.act(frame(PRIZE),0);
        assert resume.act(frame(PRIZE),800);
        assert !resume.act(frame(START),5000);
        assert !resume.act(frame(START),6000)&&resume.returned;
        System.out.println("Settlement OK");
    }
}
