package dev.afterglow.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** Survey-map style of the HUD minimap and the radar page, free of Minecraft types so test/MapPreview.java draws with the same code.
 *  Land is a quiet neutral tint with a trace of the block's hue, relief comes from a north-west light and height steps,
 *  contours run every 4 blocks (stronger every 16), water is one flat tone behind a pale shoreline.
 *  Signal yellow, alert red and the waypoint colours stay the only saturated marks on the dial. */
final class MapPaint {
    /** Cells per side, one more on each edge than the dial shows, so a world-aligned lattice can slide under it. */
    static final int GRID=96, HALF=GRID/2, SPAN=GRID-2;
    static final int WATER=1<<24, CANOPY=1<<25;
    static final int PLAYER=2, HOSTILE=1, OTHER=0;
    static final boolean[] DISC=new boolean[GRID*GRID];
    static final int DISC_CELLS;
    static{
        int n=0;
        for(int j=0;j<GRID;j++)for(int i=0;i<GRID;i++){
            double dx=i-HALF+0.5, dz=j-HALF+0.5;
            if(DISC[j*GRID+i]=dx*dx+dz*dz<=(HALF+1.5)*(HALF+1.5))n++;
        }
        DISC_CELLS=n;
    }
    private static final Color EDGE=new Color(20,20,20,225), DOT_PLAYER=new Color(252,234,0), DOT_HOSTILE=new Color(246,42,42),
        DOT_OTHER=new Color(217,217,217,190);
    private static final BasicStroke OUTLINE=new BasicStroke(2.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_MITER);
    private static final Path2D.Double POINTER=new Path2D.Double(), NEEDLE=new Path2D.Double();
    static{
        POINTER.moveTo(7,0);POINTER.lineTo(-4,-5);POINTER.lineTo(-4,5);POINTER.closePath();
        NEEDLE.moveTo(0,-14);NEEDLE.lineTo(9,9);NEEDLE.lineTo(0,4);NEEDLE.lineTo(-9,9);NEEDLE.closePath();
    }

    private static float clamp(float v,float lo,float hi){return v<lo?lo:v>hi?hi:v;}
    private static int clamp(int v,int lo,int hi){return v<lo?lo:v>hi?hi:v;}

    /** Raster pixels per cell and per side; lines keep their width in pixels whatever the detail. */
    private final int up, res;
    private final float[] height=new float[GRID*GRID], shade=new float[GRID*GRID], slope=new float[GRID*GRID],
        water=new float[GRID*GRID], canopy=new float[GRID*GRID], swap=new float[GRID*GRID];
    private final float[] red=new float[GRID*GRID], green=new float[GRID*GRID], blue=new float[GRID*GRID];
    private final BufferedImage raster;
    private final int[] px;
    private final Ellipse2D.Double disc=new Ellipse2D.Double();
    private final Path2D.Double diamond=new Path2D.Double();
    private int reference=Integer.MIN_VALUE;
    MapPaint(int detail){
        up=detail;res=GRID*up;
        raster=new BufferedImage(res,res,BufferedImage.TYPE_INT_ARGB);
        px=((DataBufferInt)raster.getRaster().getDataBuffer()).getData();
    }

    /** Height steps are anchored to the player's height, which follows only after six blocks: a hop changes nothing. */
    boolean stale(int playerY){return Math.abs((long)playerY-reference)>=6;}
    /** Rebuilds the terrain picture. rgb: block colour with the WATER / CANOPY bits, 0 where nothing is loaded;
     *  y: ground height below any canopy. */
    void terrain(int[] rgb,int[] y,int playerY){
        if(stale(playerY))reference=playerY;
        for(int c=0;c<rgb.length;c++){
            int v=rgb[c];
            height[c]=y[c];water[c]=(v&WATER)!=0?1:0;canopy[c]=(v&CANOPY)!=0?1:0;
            int r=v>>16&255, g=v>>8&255, b=v&255;
            float lum=r*.30f+g*.59f+b*.11f, base=58+lum*.30f, hue=(v&CANOPY)!=0?.17f:.22f;
            red[c]=base+(r-lum)*hue;green[c]=base+(g-lum)*hue;blue[c]=base+(b-lum)*hue;
        }
        blur(rgb,height);blur(rgb,height);blur(rgb,water);blur(rgb,canopy);
        for(int j=0;j<GRID;j++)for(int i=0;i<GRID;i++){
            int c=j*GRID+i;
            float gx=i>0&&i+1<GRID&&rgb[c-1]!=0&&rgb[c+1]!=0?(height[c+1]-height[c-1])*.5f:0;
            float gz=j>0&&j+1<GRID&&rgb[c-GRID]!=0&&rgb[c+GRID]!=0?(height[c+GRID]-height[c-GRID])*.5f:0;
            slope[c]=(float)Math.sqrt(gx*gx+gz*gz);
            // Lit from the north-west: ground that rises towards the south-east faces the light.
            shade[c]=clamp((gx+gz)*13f,-26f,26f);
        }
        for(int v=0;v<res;v++)for(int u=0;u<res;u++)px[v*res+u]=pixel(rgb,u,v);
    }
    private int pixel(int[] rgb,int u,int v){
        int near=(v/up)*GRID+u/up;
        if(!DISC[near])return 0;
        if(rgb[near]==0)return (u+v)%10<1?0x30D9D9D9:0;
        // Bilinear weights over the four surrounding cell centres; cells without data carry no weight.
        float fu=(u+.5f)/up-.5f, fv=(v+.5f)/up-.5f;
        int i=clamp((int)Math.floor(fu),0,GRID-2), j=clamp((int)Math.floor(fv),0,GRID-2);
        float tu=clamp(fu-i,0f,1f), tv=clamp(fv-j,0f,1f);
        int a=j*GRID+i, b=a+1, c=a+GRID, d=c+1;
        float wa=rgb[a]==0?0:(1-tu)*(1-tv), wb=rgb[b]==0?0:tu*(1-tv), wc=rgb[c]==0?0:(1-tu)*tv, wd=rgb[d]==0?0:tu*tv;
        float n=1/(wa+wb+wc+wd);
        wa*=n;wb*=n;wc*=n;wd*=n;
        float wet=water[a]*wa+water[b]*wb+water[c]*wc+water[d]*wd-.44f;
        float r, g, l;
        if(wet>0){
            r=25;g=42;l=52;
        }else{
            float h=height[a]*wa+height[b]*wb+height[c]*wc+height[d]*wd;
            float s=slope[a]*wa+slope[b]*wb+slope[c]*wc+slope[d]*wd;
            float trees=clamp((canopy[a]*wa+canopy[b]*wb+canopy[c]*wc+canopy[d]*wd-.36f)*5,0f,1f);
            float light=shade[a]*wa+shade[b]*wb+shade[c]*wc+shade[d]*wd
                +clamp((float)Math.floor((h-reference)/8f)*6,-18f,24f)-trees*17;
            r=red[a]*wa+red[b]*wb+red[c]*wc+red[d]*wd+light;
            g=green[a]*wa+green[b]*wb+green[c]*wc+green[d]*wd+light;
            l=blue[a]*wa+blue[b]*wb+blue[c]*wc+blue[d]*wd+light;
            // Contour coverage: distance to the nearest line in cells. Flat ground has none, cliffs fade to one tone.
            if(s>.04f){
                float step=h/4f+.5f, line=Math.round(step), off=Math.abs(step-line)*4/s;
                float ink=clamp(1.15f-off*.85f*up,0f,1f)*clamp(2.2f-s,.25f,1f);
                if(ink>0){
                    boolean index=Math.floorMod((int)line,4)==0;
                    float k=ink*(index?.42f:.30f), tone=index?226:22;
                    r+=(tone-r)*k;g+=(tone-g)*k;l+=(tone-l)*k;
                }
            }
        }
        float shore=clamp(1-Math.abs(wet)*up/.34f,0f,1f)*.72f;
        r+=(202-r)*shore;g+=(212-g)*shore;l+=(216-l)*shore;
        // The last tenth of the dial sinks a little under the bezel.
        float dx=(u+.5f)/res-.5f, dz=(v+.5f)/res-.5f, rim=clamp(((float)Math.sqrt(dx*dx+dz*dz)*2-.84f)*4,0f,.55f);
        r+=(20-r)*rim;g+=(20-g)*rim;l+=(20-l)*rim;
        return 0xF4000000|clamp((int)r,16,236)<<16|clamp((int)g,16,236)<<8|clamp((int)l,16,236);
    }
    /** One binomial pass, rows then columns, over the cells that have data. */
    private void blur(int[] rgb,float[] field){
        line(rgb,field,swap,1);
        line(rgb,swap,field,GRID);
    }
    private static void line(int[] rgb,float[] from,float[] to,int step){
        for(int c=0;c<from.length;c++){
            if(rgb[c]==0)continue;
            int at=step==1?c%GRID:c/GRID, a=c-step, b=c+step;
            float sum=from[c]*2, weight=2;
            if(at>0&&rgb[a]!=0){sum+=from[a];weight++;}
            if(at+1<GRID&&rgb[b]!=0){sum+=from[b];weight++;}
            to[c]=sum/weight;
        }
    }
    /** Clips to the dial and lays the terrain so that lattice point (HALF+fx, HALF+fz) sits in the centre. */
    void ground(Graphics2D g,int w,int h,double fx,double fz){
        disc.setFrame(0,0,w,h);
        g.setClip(disc);
        double cw=w/(double)SPAN, ch=h/(double)SPAN;
        var at=new java.awt.geom.AffineTransform(cw/up,0,0,ch/up,w*.5-(HALF+fx)*cw,h*.5-(HALF+fz)*ch);
        g.drawImage(raster,at,null);
    }
    /** The player's own arrow, the same shape and colours as the HUD's needle. */
    static void heading(Graphics2D g,double x,double y,double angle){
        var old=g.getTransform();
        g.translate(x,y);g.rotate(angle);
        g.setColor(EDGE);g.setStroke(OUTLINE);g.draw(NEEDLE);
        g.setColor(DOT_PLAYER);g.fill(NEEDLE);
        g.setTransform(old);
    }
    static void creature(Graphics2D g,int x,int y,int kind){
        int r=kind==PLAYER?5:kind==HOSTILE?4:2;
        g.setColor(EDGE);g.fillOval(x-r-1,y-r-1,(r+1)*2,(r+1)*2);
        g.setColor(kind==PLAYER?DOT_PLAYER:kind==HOSTILE?DOT_HOSTILE:DOT_OTHER);g.fillOval(x-r,y-r,r*2,r*2);
    }
    void waypoint(Graphics2D g,double x,double y,Color color){
        diamond.reset();
        diamond.moveTo(x,y-7);diamond.lineTo(x+7,y);diamond.lineTo(x,y+7);diamond.lineTo(x-7,y);diamond.closePath();
        g.setColor(EDGE);g.setStroke(OUTLINE);g.draw(diamond);
        g.setColor(color);g.fill(diamond);
    }
    /** Waypoint beyond the dial: a solid pointer on the rim, turned towards it. */
    static void pointer(Graphics2D g,double x,double y,double angle,Color color){
        var old=g.getTransform();
        g.translate(x,y);g.rotate(angle);
        g.setColor(EDGE);g.setStroke(OUTLINE);g.draw(POINTER);
        g.setColor(color);g.fill(POINTER);
        g.setTransform(old);
    }
}
