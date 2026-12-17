package local.footballroom.tv;

/** Fit whole poster rows into the area below the variable-height header. */
final class PosterLayout {
    private PosterLayout() {}

    static int coverHeight(int viewport,int ideal,int text,float density){
        int gap=Math.round(9*density);
        int fixed=text+Math.round(11*density);
        int available=viewport-Math.round(12*density);
        int rows=Math.max(1,(available+gap)/(Math.max(1,Math.round(ideal*.65f)+fixed+gap)));
        int fit=(available+gap)/rows-gap-fixed;
        return Math.max(Math.round(48*density),Math.min(ideal,fit));
    }
}
