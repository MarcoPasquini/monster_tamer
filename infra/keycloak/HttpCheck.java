import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

public class HttpCheck {
    public static void main(String[] args) throws Exception {
        HttpClient.Builder clientBuilder = HttpClient.newBuilder();
        if (args.length > 1 && !args[1].equals("body")) {
            var certificate = CertificateFactory.getInstance("X.509")
                .generateCertificate(Files.newInputStream(Path.of(args[1])));
            var store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null);
            store.setCertificateEntry("local-keycloak", certificate);
            var trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagerFactory.init(store);
            var sslContext = SSLContext.getInstance("TLSv1.3");
            sslContext.init(null, trustManagerFactory.getTrustManagers(), null);
            clientBuilder.sslContext(sslContext);
        }
        var response = clientBuilder.build().send(
            HttpRequest.newBuilder(URI.create(args[0])).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        );
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Unexpected HTTP status: " + response.statusCode());
        }
        if (args.length > 2 && args[2].equals("body")) {
            System.out.print(response.body());
        }
    }
}
