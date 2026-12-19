package dev.afterglow.ui;

import com.sighs.apricityui.event.MouseEvent;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.init.Element;

/** One shared drag owner per document. Client coordinates and DOMRect use the same viewport. */
final class SettingsDrag {
    interface Update {void set(double ratio,boolean released);}
    private Element active;
    private Update update;
    private final Document doc;
    SettingsDrag(Document doc){
        this.doc=doc;
        doc.addEventListener("mousemove",e->{if(active!=null && e instanceof MouseEvent m)move(m,false);},true);
        doc.addEventListener("mouseup",e->{if(active!=null && e instanceof MouseEvent m&&m.button==0)move(m,true);},true);
    }
    void bind(String id,Update callback){
        var el=doc.getElementById(id);
        el.addEventListener("mousedown",e->{
            if(e instanceof MouseEvent m&&m.button==0){
                e.stopPropagation();
                active=el;update=callback;move(m,false);
            }
        });
        el.addEventListener("click",e->e.stopPropagation());
    }
    private void move(MouseEvent mouse,boolean release){
        var rect=active.getBoundingClientRect();
        var action=update;
        if(release){active=null;update=null;}
        if(rect.width<=0)return;
        action.set(Math.clamp((mouse.clientX-rect.left)/rect.width,0d,1d),release);
        doc.markDirty(7);
    }
}
