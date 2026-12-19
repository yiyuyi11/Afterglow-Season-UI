package dev.afterglow.ui;

import com.sighs.apricityui.element.Canvas;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;

/** Optional Afterglow bridge. North up, logarithmic distance, ticks denote elevation. */
final class SpaceRadar {
    private static final Method CONTACTS=provider();
    private static Method provider(){
        try{return Class.forName("dev.afterglowbliss.PlanetNames").getMethod("radarContacts");}
        catch(ReflectiveOperationException | LinkageError ex){return null;}
    }
    static boolean paint(Canvas panel,BufferedImage image,double zoom){
        if(CONTACTS==null)return false;
        double[][] contacts;
        try{contacts=(double[][])CONTACTS.invoke(null);}
        catch(ReflectiveOperationException e){return false;}
        int w=image.getWidth(),h=image.getHeight();
        panel.clearSurfaceRect(0,0,w,h);
        Graphics2D g=image.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(w*.5,h*.5);
            double scale=Math.min(w,h)/200.;
            g.scale(scale,scale);
            g.setPaint(new RadialGradientPaint(0,0,98,new float[]{0,1},new Color[]{new Color(12,35,46,185),new Color(4,12,24,225)}));
            g.fillOval(-98,-98,196,196);
            g.setColor(new Color(122,218,230,90));
            for(int r:new int[]{38,64,90})g.drawOval(-r,-r,r*2,r*2);
            g.drawLine(-90,0,90,0);g.drawLine(0,-90,0,90);
            double nearest=Double.POSITIVE_INFINITY;
            for(double[] c:contacts)nearest=Math.min(nearest,range(c));
            for(int pass=0;pass<2;pass++)for(double[] c:contacts){
                double d=range(c),a=Math.atan2(c[2],c[0]);
                boolean target=d==nearest||c[6]>0;
                if(target!=(pass==1))continue;
                double r=Math.clamp(31+Math.log10(d/nearest)*14*zoom,27,85);
                double x=Math.cos(a)*r,y=Math.sin(a)*r;
                double size=target?5:c[4]>0?4:3;
                Color color=c[6]>0?new Color(245,237,54):c[4]>0?new Color(255,183,85):
                        c[5]>0?new Color(109,242,227):new Color(194,207,222);
                if(target){
                    g.setColor(new Color(color.getRed(),color.getGreen(),color.getBlue(),130));
                    g.draw(new Line2D.Double(0,0,x,y));
                    g.draw(new Ellipse2D.Double(x-8,y-8,16,16));
                }
                g.setColor(color);
                g.fill(new Ellipse2D.Double(x-size,y-size,2*size,2*size));
                if(Math.abs(c[1]/d)>.12){
                    double t=y-Math.copySign(size+3,c[1]);
                    g.draw(new Line2D.Double(x-2,t,x+2,t));
                }
            }
        }finally{g.dispose();}
        panel.markSurfaceDirty();
        return true;
    }
    private static double range(double[] c){return Math.hypot(Math.hypot(c[0],c[2]),c[1]);}
}
