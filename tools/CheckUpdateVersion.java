package cn.local.squadpilot;

class CheckUpdateVersion {
    public static void main(String[] args){
        assert !UpdateVersion.newer("0.0.0.1","0.0.0.2");
        assert !UpdateVersion.newer("0.0.0.2","0.0.0.2");
        assert UpdateVersion.newer("0.0.0.3","0.0.0.2");
        assert UpdateVersion.newer("0.0.0.10","0.0.0.9");
        assert UpdateVersion.newer("0.0.1","0.0.0.99");
        assert !UpdateVersion.newer("1.0","1.0.0.0");
        assert UpdateVersion.newer("0.0.3","0.0.0.2");
        assert !UpdateVersion.newer("0.0.0.2","0.0.3");
        System.out.println("8 version comparisons passed");
    }
}
