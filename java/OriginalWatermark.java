package oplusfix;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.*;
import java.util.*;
import static oplusfix.FeatureCompat.*;

/** All visible watermark content is supplied by the donor OPlus renderer. */
public final class OriginalWatermark {
    private static void set(Object object,String name,Object value) throws Throwable {
        for(Class<?> type=object.getClass();type!=null;type=type.getSuperclass()) {
            try {Field f=type.getDeclaredField(name);f.setAccessible(true);f.set(object,value);return;}
            catch(NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    private static Object pref(ClassLoader loader,String key,Object fallback) throws Throwable {
        Object data=invoke(Class.forName("com.oplus.camera.data.DataManager",false,loader),"getInstance");
        Object dataKey=invoke(Class.forName("jb.a",false,loader),"b",key);
        return invoke(data,"b",dataKey,fallback);
    }
    public static byte[] apply(byte[] jpeg, ClassLoader loader) {
        Object bitmap=null;
        Object stamp=null;
        Object upright=null;
        try {
            if(jpeg==null || !"on".equals(pref(loader,"pref_watermark_function_key","off")))return null;
            if(!"on".equals(pref(loader,"pref_watermark_capture_switch_key","off")))return null;
            Class<?> exifType=Class.forName("com.oplus.exif.OplusExifInterface",true,loader);
            Object exif=exifType.getConstructor().newInstance();
            invoke(exif,"readExif",jpeg);
            Object tag=invoke(exif,"getTagIntValue",exifType.getField("TAG_ORIENTATION").getInt(null));
            int orientation=tag instanceof Number?((Number)tag).intValue():1;
            int rotation=orientation==6?90:orientation==3?180:orientation==8?270:0;
            Object options=Class.forName("android.graphics.BitmapFactory$Options").getConstructor().newInstance();
            options.getClass().getField("inMutable").setBoolean(options,true);
            bitmap=invoke(Class.forName("android.graphics.BitmapFactory"),"decodeByteArray",jpeg,0,jpeg.length,options);
            if(bitmap==null)throw new IllegalStateException("JPEG decode failed");
            int width=((Number)invoke(bitmap,"getWidth")).intValue();
            int height=((Number)invoke(bitmap,"getHeight")).intValue();
            upright=bitmap;
            if(rotation!=0) {
                Object matrix=Class.forName("android.graphics.Matrix").getConstructor().newInstance();
                invoke(matrix,"postRotate",(float)rotation);
                upright=invoke(Class.forName("android.graphics.Bitmap"),"createBitmap",bitmap,0,0,width,height,matrix,true);
            }
            width=((Number)invoke(upright,"getWidth")).intValue();
            height=((Number)invoke(upright,"getHeight")).intValue();
            Object size=Class.forName("android.util.Size").getConstructor(int.class,int.class).newInstance(width,height);
            Object context=PortRuntime.context;
            String prefix="com.oplus.ocs.camera.ipuapi.process.watermark.";
            Class<?> util=Class.forName(prefix+"util.WatermarkUtil",true,loader);
            Object initBuilder=Class.forName(prefix+"entity.WatermarkInitParameter$ParameterBuilder",true,loader).getConstructor().newInstance();
            invoke(initBuilder,"setExport",true);
            invoke(initBuilder,"setRealme",false);
            invoke(util,"processUnitInit",context,invoke(initBuilder,"build"));
            Class<?> userType=Class.forName(prefix+"entity.WatermarkProcessParameter$WatermarkUserConfigure",true,loader);
            Object user=userType.getConstructor().newInstance();
            Set<?> details=Collections.singleton("phone");
            try {
                Object data=invoke(Class.forName("com.oplus.camera.data.DataManager",false,loader),"getInstance");
                Object key=Class.forName("w9.d",false,loader).getField("b2").get(null);
                Object value=invoke(data,"b",key,invoke(Class.forName("com.oplus.camera.data.DataKey$StringSet",false,loader),"valueOf","phone"));
                if(value instanceof Set)details=(Set<?>)value;
            }catch(Throwable ignored) { }
            set(user,"isWatermarkDeviceOpened",details.contains("phone"));
            set(user,"isWatermarkTimeOpened",details.contains("dateTime"));
            set(user,"isWatermarkLocationOpened",false);
            set(user,"mWatermarkTime",new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm",Locale.getDefault()).format(new Date()));
            set(user,"mWatermarkAuthor",String.valueOf(pref(loader,"pref_watermark_author_key","")));
            set(user,"mTextSizeType",String.valueOf(pref(loader,"pref_watermark_size_key","Medium")));
            set(user,"displayPosition",String.valueOf(pref(loader,"pref_watermark_position_key","bottom_left")));
            Object builder=Class.forName(prefix+"entity.WatermarkProcessParameter$NormalWatermarkBuilder",true,loader)
                    .getConstructor(boolean.class,String.class).newInstance(false,"common");
            invoke(builder,"setNormalWatermarkParam",user);
            Object parameter=invoke(builder,"build");
            set(parameter,"mPictureSize",size);
            set(parameter,"mScreenSize",size);
            set(parameter,"mOrientation",0);
            set(parameter,"mbExport",true);
            String name=String.valueOf(invoke(Class.forName("eu.d",true,loader),"e"));
            set(parameter,"mMarketName",name);
            set(parameter,"mEnMarketName",name);
            Object yuv=invoke(parameter,"covertToWatermarkYuvInfo",context,false);
            Object hold=invoke(util,"buildHold",parameter,yuv,context,size,size,false);
            if(hold==null)throw new IllegalStateException("OPlus watermark returned no bitmap");
            stamp=field(hold,"o");
            if(stamp==null || ((Number)invoke(stamp,"getWidth")).intValue()<=1)throw new IllegalStateException("Empty OPlus watermark");
            int x=((Number)field(hold,"d")).intValue();
            int y=((Number)field(hold,"e")).intValue();
            Object canvas=Class.forName("android.graphics.Canvas").getConstructor(Class.forName("android.graphics.Bitmap")).newInstance(upright);
            invoke(canvas,"drawBitmap",stamp,(float)x,(float)y,null);
            Object encodedBitmap=upright;
            if(rotation!=0) {
                Object matrix=Class.forName("android.graphics.Matrix").getConstructor().newInstance();
                invoke(matrix,"postRotate",(float)-rotation);
                encodedBitmap=invoke(Class.forName("android.graphics.Bitmap"),"createBitmap",upright,0,0,width,height,matrix,true);
            }
            ByteArrayOutputStream output=new ByteArrayOutputStream(jpeg.length+4096);
            Object format=Class.forName("android.graphics.Bitmap$CompressFormat").getField("JPEG").get(null);
            if(!Boolean.TRUE.equals(invoke(encodedBitmap,"compress",format,98,output)))throw new IllegalStateException("JPEG encoding failed");
            if(encodedBitmap!=bitmap && encodedBitmap!=upright)invoke(encodedBitmap,"recycle");
            log("Original OPlus watermark composed: NormalWatermarkCreator bitmap="+invoke(stamp,"getWidth")+"x"+invoke(stamp,"getHeight")+" at="+x+","+y+" device="+name);
            return output.toByteArray();
        } catch(Throwable error) {
            error("Original OPlus watermark rendering failed",error);
            return null;
        } finally {
            for(Object value:new Object[]{stamp,upright!=bitmap?upright:null,bitmap})
                if(value!=null)try{invoke(value,"recycle");}catch(Throwable ignored){}
        }
    }
}
