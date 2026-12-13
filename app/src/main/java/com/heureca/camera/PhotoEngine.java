package com.heureca.camera;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.OutputStream;

/** Single-frame processing, three original scanlines, one mutable full-resolution bitmap. */
final class PhotoEngine {
    private static int clip(float x) { return Math.max(0,Math.min(255,Math.round(x))); }
    private static int y(int c) { return (77*((c>>16)&255)+150*((c>>8)&255)+29*(c&255))>>8; }
    static boolean render(byte[] jpeg, Profile p, int iso, OutputStream out) throws Exception {
        BitmapFactory.Options o=new BitmapFactory.Options(); o.inMutable=true; o.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap b=BitmapFactory.decodeByteArray(jpeg,0,jpeg.length,o);
        if(b==null) throw new IllegalArgumentException("JPEG inválido");
        try {
            int w=b.getWidth(), h=b.getHeight(); int[] prev=new int[w], cur=new int[w], next=new int[w], dest=new int[w];
            int[] tone=new int[256];
            for(int i=0;i<256;i++) {
                float v=i/255f; float t=(v-.5f)*p.contrast+.5f;
                t+=p.shadow*4*v*(1-v)*(1-v); t-=p.highlight*4*v*v*(1-v);
                tone[i]=clip(t*255);
            }
            int threshold=p.threshold+Math.max(0,Math.min(12,(iso-200)/100));
            float sharpen=p.sharpness*(iso>800?.45f:iso>400?.7f:1f);
            b.getPixels(cur,0,w,0,0,w,1); System.arraycopy(cur,0,prev,0,w);
            if(h>1) b.getPixels(next,0,w,0,1,w,1); else System.arraycopy(cur,0,next,0,w);
            for(int j=0;j<h;j++) {
                for(int i=0;i<w;i++) {
                    int c=cur[i], l=cur[Math.max(0,i-1)], r=cur[Math.min(w-1,i+1)];
                    int lum=y(c), mean=(y(l)+y(r)+y(prev[i])+y(next[i]))/4;
                    int d=lum-mean;
                    // Suppress weak luminance fluctuations at elevated ISO; sharpen real edges conservatively.
                    float detail=Math.abs(d)>threshold?Math.max(-12f,Math.min(12f,d*sharpen)):(iso>400?-d*.18f:0f);
                    float target=tone[lum]+detail;
                    float rr=(c>>16)&255, gg=(c>>8)&255, bb=c&255;
                    // Reduce saturation boost for skin-like warm hues; no skin smoothing.
                    float sat=rr>gg && gg>bb && rr-bb>12 && rr-gg<65?1f+(p.saturation-1f)*.35f:p.saturation;
                    dest[i]=0xff000000|(clip(target+(rr-lum)*sat)<<16)|(clip(target+(gg-lum)*sat)<<8)|clip(target+(bb-lum)*sat);
                }
                b.setPixels(dest,0,w,0,j,w,1);
                int[] tmp=prev; prev=cur;cur=next;next=tmp;
                if(j+2<h) b.getPixels(next,0,w,0,j+2,w,1); else System.arraycopy(cur,0,next,0,w);
            }
            return b.compress(Bitmap.CompressFormat.JPEG,p.quality,out);
        } finally { b.recycle(); }
    }
}
