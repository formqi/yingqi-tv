package local.footballroom.tv;

import java.util.List;

/** Channel numbers are one-based within the visible group. */
final class ChannelDial {
    private int target=-1;
    private String digits="";
    boolean pending(){return target>=0||!digits.isEmpty();}
    void clear(){target=-1;digits="";}
    int step(List<Integer> group,int current,int direction){
        int at=group.indexOf(target>=0?target:current);
        clear();
        if(group.isEmpty())return -1;
        if(at<0)at=direction>0?-1:0;
        return target=group.get((at+direction+group.size())%group.size());
    }
    String digit(List<Integer> group,int n){
        digits=(digits.length()>=4?"":digits)+n;
        int i=Integer.parseInt(digits)-1;
        target=i>=0&&i<group.size()?group.get(i):-1;
        return digits;
    }
    int take(){
        int result=target;
        clear();
        return result;
    }
}
