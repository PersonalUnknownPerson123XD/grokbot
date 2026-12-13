import com.android.repository.impl.generated.v1.RepositoryType;

import javax.xml.bind.JAXBContext;
import javax.xml.bind.Unmarshaller;
import java.io.File;

/** Пробует распарсить package.xml так же, как это делает SDK-менеджер AGP. */
public class ParseTest {
    public static void main(String[] args) throws Exception {
        JAXBContext ctx = JAXBContext.newInstance(
                "com.android.repository.impl.generated.v1:com.android.sdklib.repository.generated.repository.v1:" +
                        "com.android.repository.impl.generated.generic.v1:com.android.sdklib.repository.generated.common.v1");
        Unmarshaller u = ctx.createUnmarshaller();
        Object o = u.unmarshal(new File(args[0]));
        RepositoryType repo = (RepositoryType) ((javax.xml.bind.JAXBElement<?>) o).getValue();
        System.out.println("OK: localPackage=" + repo.getLocalPackage().getPath()
                + " api=" + repo.getLocalPackage().getTypeDetails());
    }
}