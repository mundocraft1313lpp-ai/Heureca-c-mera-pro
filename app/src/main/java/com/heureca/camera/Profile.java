package com.heureca.camera;
import android.content.Context;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.InputStream;

final class Profile {
    int width=4000, height=2992, quality=100, threshold=7;
    float saturation=1.0f, contrast=1.0f, shadow=0f, highlight=0f, sharpness=0f;
    static Profile load(Context ctx, String facing) throws Exception {
        try (InputStream in=ctx.getAssets().open("heureca_merlinnfc.xml")) {
            XmlPullParser p=Xml.newPullParser(); p.setInput(in,"UTF-8");
            for(int e=p.getEventType();e!=XmlPullParser.END_DOCUMENT;e=p.next()) {
                if(e==XmlPullParser.START_TAG && "profile".equals(p.getName()) && facing.equals(p.getAttributeValue(null,"facing"))) {
                    Profile x=new Profile();
                    x.width=Integer.parseInt(p.getAttributeValue(null,"width")); x.height=Integer.parseInt(p.getAttributeValue(null,"height"));
                    x.quality=Integer.parseInt(p.getAttributeValue(null,"jpegQuality")); x.threshold=Integer.parseInt(p.getAttributeValue(null,"noiseThreshold"));
                    x.saturation=Float.parseFloat(p.getAttributeValue(null,"saturation")); x.contrast=Float.parseFloat(p.getAttributeValue(null,"contrast"));
                    x.shadow=Float.parseFloat(p.getAttributeValue(null,"shadowLift")); x.highlight=Float.parseFloat(p.getAttributeValue(null,"highlightRollOff")); x.sharpness=Float.parseFloat(p.getAttributeValue(null,"sharpness"));
                    return x;
                }
            }
        }
        throw new IllegalArgumentException("Perfil XML ausente: "+facing);
    }
}
