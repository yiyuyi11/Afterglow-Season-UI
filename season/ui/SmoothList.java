package dev.afterglow.ui;

import com.sighs.apricityui.init.Document;

/** One extra row below a clipped window. The physical cursor follows the wheel target in row units.
 *  size is the most rows the window shows (the page renders size + 1 slots); fit() narrows the window to the rows
 *  that actually fit its measured height, and scrolling, reveal and the bar all follow that window. */
final class SmoothList {
    private final int size,height;
    private final String id;
    private double pos,target;
    private int count,rows,bar=-1,barHeight=-1;
    private long last;
    private int pixels=Integer.MIN_VALUE;
    SmoothList(int size,int height,String id){this.size=size;this.height=height;this.id=id;rows=size;}
    int first(){return (int)pos;}
    void reset(){bar=barHeight=-1;pos=target=0;last=0;pixels=Integer.MIN_VALUE;}
    /** The clipped window's height in page pixels (0 until the page is laid out). Returns true when the visible row count changed. */
    boolean fit(double window){
        int next=Math.max(1,Math.min(size,(int)(window/height)));
        if(window<=0||next==rows)return false;
        rows=next;bar=barHeight=-1;limit(count);
        return true;
    }
    void limit(int count){
        this.count=count;
        int end=Math.max(0,count-rows);
        pos=Math.min(pos,end);target=Math.min(target,end);
    }
    int shift(double amount,int count){
        target=Math.clamp(target+amount,0,Math.max(0,count-rows));
        if(last==0)last=System.nanoTime();
        return (int)Math.round(target);
    }
    void reveal(int index,int count){
        if(index<target)shift(index-target,count);
        else if(index>=target+rows)shift(index-target-rows+1,count);
    }
    void frame(Document doc,Runnable paint){
        if(doc==null)return;
        int old=first();
        if(pos!=target){
            long now=System.nanoTime();
            double dt=Math.min(.05,(now-last)*1e-9);last=now;
            pos+=(target-pos)*(-Math.expm1(-18*dt));
            if(Math.abs(target-pos)<.006){pos=target;last=0;}
        }
        int offset=-(int)Math.round((pos-first())*height);
        if(pixels!=offset){
            pixels=offset;
            doc.getElementById(id).setInlineStyleProperty("top",offset+"px");
            doc.markDirty(7);
        }
        int extent=rows*height;
        int len=count<=rows?0:Math.max(34,extent*rows/count);
        int y=len==0?0:(int)Math.round((extent-len)*pos/(count-rows));
        if(bar!=y||barHeight!=len){
            var el=doc.getElementById(id+"Bar");
            el.setInlineStyleProperty("height",len+"px");
            el.setInlineStyleProperty("top",y+"px");
            bar=y;barHeight=len;doc.markDirty(7);
        }
        if(first()!=old)paint.run();
    }
}
