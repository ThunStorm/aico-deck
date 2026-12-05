package local.aicodeck.pro8.cast;

public final class CastDockLayoutTest {
    public static void main(String[] args) {
        int[][] sizes={{1280,800},{1280,720},{1280,549},{1280,427},{1067,800},{800,800},{450,800}};
        for (int count=6;count<=9;count++) {
            for (int policy=0;policy<=2;policy++) {
                for (int top : new int[]{0,40}) {
                    for (int[] size : sizes) {
                        CastDockLayout dock=CastDockLayout.fit(1280,800,size[0],size[1],top,23,30,4,54,48,count,policy,false);
                        int w=dock.vertical?54:54*count, h=dock.vertical?48*count:48;
                        require(dock.x>=30 && dock.x+w<=1250 && dock.y>=top && dock.y+h<=777,"safe rectangle");
                        int shift=size[1]==720 && top==0 && policy!=CastDockLayout.SIDE ? 16 : 0;
                        require(dock.videoOffset==shift,"minimal offset");
                    }
                }
            }
        }
        int top = CastDockLayout.topInset(true,40,0);
        require(top==0 && CastDockLayout.topInset(false,40,0)==40 &&
            CastDockLayout.topInset(true,40,20)==20,"hide status bar only, preserve cutout");
        CastDockLayout fitted = CastDockLayout.fit(1280,800,1280,720,top,23,30,4,54,48,9,0,false);
        require(fitted.inBlack && fitted.x==397 && fitted.y==4 && fitted.videoOffset==16,"16:9 top center");
        require(fitted.relocate(650,400,1280,800,top,23,30,4,54,48,9)==fitted,"black bar remains anchored");
        CastDockLayout floating = CastDockLayout.fit(1280,800,1280,800,top,23,30,4,54,48,9,0,false);
        CastDockLayout moved = floating.relocate(-10,999,1280,800,top,23,30,4,54,48,9);
        require(!moved.inBlack && moved.x==34 && moved.y+48+4<=777 && moved.videoOffset==0,"floating dock clamps to safe area");
        CastViewport viewport = new CastViewport();
        viewport.layout(1280,800,1280,720);
        viewport.setDockOffset(16);
        require(viewport.top==56&&viewport.scale==1,"consistent surface and inset");
        viewport.move(640,400,640,400,1.5f);
        CastViewport.Snapshot saved=viewport.snapshot();
        viewport.layout(1280,480,1280,720);
        viewport.layout(1280,800,1280,720);
        viewport.restore(saved);
        require(Math.abs(viewport.scale-1.5f)<.001f&&Math.abs(viewport.x(640)-saved.x)<.002f,"IME snapshot");
        viewport.setMode(CastViewport.FIT);
        viewport.avoidIme(315,.82f,22);
        require(viewport.scale==1f && Math.abs(viewport.displayTop()+720*.82f-293)<.01f,"IME preserves scale and raises caret");
        float caretY=viewport.displayTop()+720*.82f;
        require(Math.abs(viewport.y(caretY)-.82f)<.002f,"shifted hit mapping");
        viewport.clearIme();
        require(viewport.displayTop()==56,"IME dismissal restores position");
        CastFourFinger four = new CastFourFinger();
        four.begin(new float[]{0,0,0,0},new float[]{0,0,0,0});
        require(four.move(new float[]{100,100,100,25},new float[]{0,0,0,0},80)==0,"individual contact required");
        require(four.move(new float[]{100,100,100,100},new float[]{0,0,60,0},80)==0,"no vertical swipe");
        require(four.move(new float[]{100,100,100,100},new float[]{0,0,0,0},80)==1,"right once");
        require(four.move(new float[]{200,200,200,200},new float[]{0,0,0,0},80)==0,"single dispatch");
        four.begin(new float[]{0,0,0,0},new float[]{0,0,0,0});
        require(four.move(new float[]{-100,-100,-100,-100},new float[]{0,0,0,0},80)==-1,"left once");
        four.end();
        System.out.println("Dock safe bounds, minimum shift, IME snapshot and four-contact intent passed");
    }

    private static void require(boolean value, String description) {
        if (!value) throw new AssertionError(description);
    }
}
