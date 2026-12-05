import com.android.tools.smali.smali.Smali;
import com.android.tools.smali.smali.SmaliOptions;
public class SmaliBuild {
    public static void main(String[] args) throws Exception {
        SmaliOptions options = new SmaliOptions();
        options.apiLevel=34;
        options.outputDexFile=args[1];
        options.jobs=3;
        if(!Smali.assemble(options,args[0]))throw new IllegalStateException("Assembly failed");
    }
}
