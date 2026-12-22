package vn.hgh;

final class DialogueTiming {
    static int duration(String line,int minimum,boolean adaptive){
        if(minimum==0||!adaptive)return minimum;
        int chars=line.codePointCount(0,line.length());
        return Math.max(minimum,Math.min(8000,Math.max(2500,chars*65)));
    }
    static int interval(int scans){return 1000/Math.max(1,Math.min(10,scans));}
}
