package local.footballroom.tv;

import android.content.Context;
import android.os.Build;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

final class TlsSupport {
    static void installForLegacyAndroid(Context context) throws Exception {
        if (Build.VERSION.SDK_INT >= 26) return;
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        X509TrustManager system = (X509TrustManager) factory.getTrustManagers()[0];
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        int id = 0;
        for (X509Certificate certificate : system.getAcceptedIssuers()) {
            store.setCertificateEntry("system-" + id++, certificate);
        }
        try (InputStream input = context.getResources().openRawResource(R.raw.isrg_root_x1)) {
            Certificate root = CertificateFactory.getInstance("X.509").generateCertificate(input);
            store.setCertificateEntry("ISRG Root X1", root);
        }
        factory.init(store);
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(null, factory.getTrustManagers(), null);
        HttpsURLConnection.setDefaultSSLSocketFactory(ssl.getSocketFactory());
    }
}
