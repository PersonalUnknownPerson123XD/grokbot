import com.android.repository.impl.generated.v2.LicenseRefType;
import com.android.repository.impl.generated.v2.LicenseType;
import com.android.repository.impl.generated.v2.LocalPackage;
import com.android.repository.impl.generated.v2.ObjectFactory;
import com.android.repository.impl.generated.v2.RepositoryType;
import com.android.repository.impl.generated.v2.RevisionType;
import com.android.sdklib.repository.generated.repository.v2.PlatformDetailsType;

import javax.xml.bind.JAXBContext;
import javax.xml.bind.Marshaller;

/** Генерирует валидный package.xml для SDK-платформы классами из jar-ов AGP. */
public class GenPkgXml {
    public static void main(String[] args) throws Exception {
        ObjectFactory f = new ObjectFactory();
        RepositoryType repo = f.createRepositoryType();

        LicenseType lic = f.createLicenseType();
        lic.setId("android-sdk-license");
        lic.setType("text");
        repo.getLicenseInternal().add(lic);

        LocalPackage lp = f.createLocalPackage();
        lp.setPath("platforms;android-36");
        lp.setObsolete(false);

        PlatformDetailsType dt = new com.android.sdklib.repository.generated.repository.v2.ObjectFactory()
                .createPlatformDetailsType();
        dt.setApiLevel(36);
        dt.setCodename("16");
        lp.setTypeDetailsInternal(dt);

        RevisionType rev = f.createRevisionType();
        rev.setMajor(2);
        rev.setMinor(0);
        lp.setRevisionInternal(rev);

        lp.setDisplayName("Android SDK Platform 36");

        LicenseRefType lr = f.createLicenseRefType();
        lr.setRef(lic);
        lp.setUsesLicenseInternal(lr);

        repo.setLocalPackageInternal(lp);

        JAXBContext ctx = JAXBContext.newInstance(RepositoryType.class);
        Marshaller m = ctx.createMarshaller();
        m.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
        m.marshal(repo, System.out);
    }
}