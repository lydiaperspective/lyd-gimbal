package dev.lyd.gimbal;

public class Check {
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) {
        check(Motion.correction(.06f)==0);
        check(Motion.correction(-.5f)==-18);
        check(Motion.correction(.5f)==18);
        check(Motion.preview(.25f,.75f,270)[0]==.25f);
        check(Motion.preview(.25f,.75f,90)[1]==.25f);
        byte[] step = Motion.step(1,-20,10);
        check(step.length==21 && step[3]==(byte)0xa9 && step[11]==-20 && step[12]==-1 && step[15]==10);
        try { Motion.step(2,21,0); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
        System.out.println("Motion checks passed");
    }
}
