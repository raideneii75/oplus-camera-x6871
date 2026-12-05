package oplusfix;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.*;
import java.util.*;
import static oplusfix.FeatureCompat.*;

/** All visible watermark content is supplied by the donor OPlus renderer. */
public final class OriginalWatermark {
    public static void initializePreview(Object unit,Object init,Object bitmap,ClassLoader loader) throws Throwable {
        Class<?> util=Class.forName("com.oplus.ocs.camera.ipuapi.process.watermark.util.WatermarkUtil",true,loader);
        invoke(util,"processUnitInit",PortRuntime.context,init);
        set(unit,"mOriginBitmap",bitmap);
        set(unit,"mScreenSize",invoke(util,"getScreenHeightWidth",PortRuntime.context));
        if(bitmap!=null)set(unit,"mPictureSize",Class.forName("android.util.Size").getConstructor(int.class,int.class)
                .newInstance(((Number)invoke(bitmap,"getWidth")).intValue(),((Number)invoke(bitmap,"getHeight")).intValue()));
    }
    public static Object preview(Object unit,Object hold,Object parameter,ClassLoader loader) throws Throwable {
        Object original=field(unit,"mOriginBitmap");
        int type=((Number)invoke(parameter,"getWatermarkType")).intValue();
        // Capture calls need only the hold, exactly as the donor camera-package branch.
        Object resultBitmap=original==null?null:compose(original,hold,type,true);
        Object result=Class.forName("com.oplus.ocs.camera.ipuapi.process.watermark.result.WatermarkProcessResult",true,loader).getConstructor().newInstance();
        invoke(result,"setResultCode",0);
        invoke(result,"setResultBitmap",resultBitmap);
        invoke(result,"setWatermarkBitmapHold",hold);
        log(original==null?"Donor watermark capture hold returned without APS":"Donor watermark preview composed without APS");
        return result;
    }
    /** The donor supplies the stamp, coordinates and expanded frame dimensions. */
    private static Object compose(Object original,Object hold,int type,boolean gallery) throws Throwable {
        boolean border=type==4 || type==7;
        boolean dark=type==7 && Boolean.TRUE.equals(field(hold,"t"));
        Class<?> bitmapType=Class.forName("android.graphics.Bitmap");
        Object config=Class.forName("android.graphics.Bitmap$Config").getField("ARGB_8888").get(null);
        Object stamp=field(hold,"o");
        if(stamp==null)throw new IllegalStateException("Empty OPlus watermark");
        int width=((Number)invoke(original,"getWidth")).intValue();
        int height=((Number)invoke(original,"getHeight")).intValue();
        int outputWidth=border?((Number)field(hold,"h")).intValue():width;
        int outputHeight=border?((Number)field(hold,"i")).intValue():height;
        if(outputWidth<width || outputHeight<height)throw new IllegalStateException("Invalid donor frame dimensions");
        Object result=invoke(bitmapType,"createBitmap",outputWidth,outputHeight,config);
        if(border)invoke(result,"eraseColor",dark?0xff000000:0xffffffff);
        Object canvas=Class.forName("android.graphics.Canvas").getConstructor(bitmapType).newInstance(result);
        invoke(canvas,"drawBitmap",original,0f,0f,null);
        float x=((Number)field(hold,"d")).floatValue();
        float y=((Number)field(hold,"e")).floatValue();
        // General-watermark offsets use the native compositor's bottom-left origin.
        if(!border)y=height-((Number)invoke(stamp,"getHeight")).intValue()-y;
        // Saved frame coordinates are relative to the added footer; visual ones are absolute.
        if(border && !gallery)y+=height;
        invoke(canvas,"drawBitmap",stamp,x,y,null);
        log("Donor watermark composed: style="+(border?"border":"general")+" type="+type+" dark="+dark+" output="+outputWidth+"x"+outputHeight
                +" stamp="+invoke(stamp,"getWidth")+"x"+invoke(stamp,"getHeight")+" at="+x+","+y);
        return result;
    }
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
    private static void configureBorderPalette(Object parameter,Object picture,ClassLoader loader) throws Throwable {
        set(parameter,"mColorEnable",false);
        set(parameter,"mBorderWaterMarkColors",null);
        if(!"on".equals(pref(loader,"pref_watermark_color_extraction_function_key","off"))) {
            log("Donor border palette disabled by preference");
            return;
        }
        Object sample=null;
        try {
            int width=((Number)invoke(picture,"getWidth")).intValue();
            int height=((Number)invoke(picture,"getHeight")).intValue();
            float scale=Math.min(1f,512f/Math.max(width,height));
            sample=invoke(Class.forName("android.graphics.Bitmap"),"createScaledBitmap",picture,
                    Math.max(1,Math.round(width*scale)),Math.max(1,Math.round(height*scale)),true);
            // This is the donor's JNI extractor, using the photo before a footer
            // is added. The resource colours belong only to its settings sample.
            Object encoded=invoke(Class.forName("eu.f",true,loader),"i",sample,5);
            if(!(encoded instanceof String))throw new IllegalStateException("Missing donor palette");
            String[] values=((String)encoded).split(",",-1);
            if(values.length!=5)throw new IllegalStateException("Invalid donor palette size: "+values.length);
            List<Integer> colors=new ArrayList<>();
            Class<?> color=Class.forName("android.graphics.Color");
            for(String value:values)colors.add(((Number)invoke(color,"parseColor",value.trim())).intValue());
            set(parameter,"mBorderWaterMarkColors",colors);
            set(parameter,"mColorEnable",true);
            log("Donor border palette extracted from photo: "+colors);
        } catch(Throwable failure) {
            // A failed extractor must never substitute the settings' sample
            // colours or discard an otherwise valid photo and native footer.
            error("Donor border palette extraction failed; palette omitted",failure);
        } finally {
            if(sample!=null && sample!=picture)invoke(sample,"recycle");
        }
    }
    public static boolean photoEnabled(ClassLoader loader) throws Throwable {
        if("on".equals(pref(loader,"pref_hasselblad_watermark_function_key","off")))return true;
        if(!"on".equals(pref(loader,"pref_watermark_function_key","off")))return false;
        return !"Video".equalsIgnoreCase(String.valueOf(pref(loader,"pref_watermark_apply_scope_key","Photo")));
    }
    public static byte[] apply(byte[] jpeg, ClassLoader loader) {
        return apply(jpeg,loader,null,null);
    }
    public static byte[] apply(byte[] jpeg,ClassLoader loader,Object captureResult,Object requestTag) {
        Object bitmap=null;
        Object stamp=null;
        Object upright=null;
        Object composed=null;
        Object encodedBitmap=null;
        try {
            if(jpeg==null || !photoEnabled(loader))return null;
            boolean border="on".equals(pref(loader,"pref_hasselblad_watermark_function_key","off"));
            Class<?> exifType=Class.forName("com.oplus.exif.OplusExifInterface",true,loader);
            Object exif=exifType.getConstructor().newInstance();
            invoke(exif,"readExif",jpeg);
            WatermarkMetadata metadata=WatermarkMetadata.read(captureResult,requestTag,exif,exifType);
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
            Class<?> settings=Class.forName("ul.d",true,loader);
            set(user,"isWatermarkDeviceOpened",invoke(settings,"w",context));
            set(user,"isWatermarkTimeOpened",invoke(settings,"A",context));
            set(user,"mWatermarkTime",invoke(Class.forName("c1.e",true,loader),"d",context));
            Object address=null;
            if(Boolean.TRUE.equals(invoke(settings,"y",context)) && requestTag!=null && field(requestTag,"mLocation")!=null)
                address=invoke(invoke(Class.forName("sm.d",true,loader),"c"),"a");
            set(user,"isWatermarkLocationOpened",address!=null);
            set(user,"mCameraAddress",address);
            set(user,"mWatermarkAuthor",String.valueOf(pref(loader,"pref_watermark_author_key","")));
            set(user,"mTextSizeType",String.valueOf(pref(loader,"pref_watermark_size_key","Medium")));
            String position=String.valueOf(pref(loader,"pref_watermark_position_key","bottom_left_corner"));
            set(user,"displayPosition",invoke(Class.forName("ul.d",true,loader),"F",position));
            Object builder;
            boolean colorBorder=border && Boolean.TRUE.equals(invoke(Class.forName("com.oplus.camera.configure.CameraConfig",true,loader),
                    "getConfigBooleanValue","com.oplus.camera.support.custom.color.watermark"));
            if(colorBorder) {
                // Match the donor's border-colour preference and its own light/dark renderer.
                builder=Class.forName(prefix+"entity.WatermarkProcessParameter$BorderColorWatermarkBuilder",true,loader)
                        .getConstructor(String.class).newInstance("common");
                invoke(builder,"setBorderColorWatermarkParam",0,metadata.captureInfo(loader));
            } else if(border) {
                builder=Class.forName(prefix+"entity.WatermarkProcessParameter$FrameWatermarkBuilder",true,loader)
                        .getConstructor(String.class).newInstance("common");
                invoke(builder,"setFrameWatermarkParam",0,metadata.captureInfo(loader));
            } else {
                builder=Class.forName(prefix+"entity.WatermarkProcessParameter$NormalWatermarkBuilder",true,loader)
                        .getConstructor(boolean.class,String.class).newInstance(false,"common");
                invoke(builder,"setNormalWatermarkParam",user);
            }
            Object parameter=invoke(builder,"build");
            if(colorBorder) {
                set(parameter,"mIsUseBlackBackground",invoke(Class.forName("ul.b",true,loader),"b0"));
                configureBorderPalette(parameter,upright,loader);
            }
            set(parameter,"mPictureSize",size);
            set(parameter,"mScreenSize",size);
            set(parameter,"mOrientation",0);
            set(parameter,"mbExport",true);
            set(parameter,"mDeviceSeries",invoke(Class.forName("com.oplus.camera.configure.CameraConfig",true,loader),"n","com.oplus.device_series"));
            String name=String.valueOf(invoke(Class.forName("eu.d",true,loader),"e"));
            set(parameter,"mMarketName",name);
            set(parameter,"mEnMarketName",name);
            Object yuv=invoke(parameter,"covertToWatermarkYuvInfo",context,false);
            Object hold=invoke(util,"buildHold",parameter,yuv,context,size,size,false);
            if(hold==null)throw new IllegalStateException("OPlus watermark returned no bitmap");
            stamp=field(hold,"o");
            if(stamp==null || ((Number)invoke(stamp,"getWidth")).intValue()<=1)throw new IllegalStateException("Empty OPlus watermark");
            composed=compose(upright,hold,((Number)invoke(parameter,"getWatermarkType")).intValue(),false);
            encodedBitmap=composed;
            if(rotation!=0) {
                Object matrix=Class.forName("android.graphics.Matrix").getConstructor().newInstance();
                invoke(matrix,"postRotate",(float)-rotation);
                int outWidth=((Number)invoke(composed,"getWidth")).intValue();
                int outHeight=((Number)invoke(composed,"getHeight")).intValue();
                encodedBitmap=invoke(Class.forName("android.graphics.Bitmap"),"createBitmap",composed,0,0,outWidth,outHeight,matrix,true);
            }
            ByteArrayOutputStream output=new ByteArrayOutputStream(jpeg.length+4096);
            Object format=Class.forName("android.graphics.Bitmap$CompressFormat").getField("JPEG").get(null);
            if(!Boolean.TRUE.equals(invoke(encodedBitmap,"compress",format,98,output)))throw new IllegalStateException("JPEG encoding failed");
            for(String dimension:new String[]{"TAG_IMAGE_WIDTH","TAG_IMAGE_LENGTH","TAG_PIXEL_X_DIMENSION","TAG_PIXEL_Y_DIMENSION"}) {
                try {
                    int value=((Number)invoke(encodedBitmap,dimension.equals("TAG_IMAGE_WIDTH") || dimension.equals("TAG_PIXEL_X_DIMENSION")?"getWidth":"getHeight")).intValue();
                    Object dimensionTag=invoke(exif,"buildTag",exifType.getField(dimension).getInt(null),value);
                    if(dimensionTag!=null)invoke(exif,"setTag",dimensionTag);
                }catch(NoSuchFieldException ignored) { }
            }
            ByteArrayOutputStream withExif=new ByteArrayOutputStream(output.size()+512);
            metadata.writeExif(exif,exifType,loader);
            invoke(exif,"writeExif",output.toByteArray(),withExif);
            return withExif.toByteArray();
        } catch(Throwable error) {
            error("Original OPlus watermark rendering failed",error);
            return null;
        } finally {
            Set<Object> released=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());
            for(Object value:new Object[]{encodedBitmap,composed,stamp,upright,bitmap})
                if(value!=null && released.add(value))try{invoke(value,"recycle");}catch(Throwable ignored){}
        }
    }
}
