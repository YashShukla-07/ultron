import java.security.cert.X509Certificate;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * tls - inspect the TLS certificate a host presents, and list macOS VPN configurations & their state.
 * Fills the "cannot manage TLS certificates / VPN" gap on the read/diagnostic side: it reports expiry,
 * issuer, SANs and a SHA-256 fingerprint so the agent can reason about cert problems, and shows VPN
 * status via `scutil --nc list`. SAFE: inspection only, no changes.
 */
public class TlsTool implements Tool {

    public String name() { return "tls"; }

    public String description() {
        return "Inspect TLS/VPN. Args: op = cert (host, optional port default 443) -> the server "
             + "certificate's subject, issuer, validity window, SANs and SHA-256 fingerprint; "
             + "or vpn -> list configured VPN connections and whether each is connected.";
    }

    public List<String> argNames() { return List.of("op", "host", "port"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (cert|vpn)");

        if (op.equalsIgnoreCase("vpn")) {
            return Proc.run(List.of("scutil", "--nc", "list"), 10);
        }
        if (!op.equalsIgnoreCase("cert")) return ToolResult.fail("unknown op: " + op);

        String host = Proc.str(args, "host");
        if (host == null) return ToolResult.fail("cert needs 'host'");
        int port = 443;
        String ps = Proc.str(args, "port");
        if (ps != null) try { port = Integer.parseInt(ps); } catch (NumberFormatException ignored) {}

        SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        try (SSLSocket sock = (SSLSocket) f.createSocket()) {
            sock.connect(new java.net.InetSocketAddress(host, port), 8000);
            sock.setSoTimeout(8000);
            sock.startHandshake();
            java.security.cert.Certificate[] chain = sock.getSession().getPeerCertificates();
            if (chain.length == 0 || !(chain[0] instanceof X509Certificate leaf))
                return ToolResult.fail("no X.509 certificate presented");

            StringBuilder sb = new StringBuilder();
            sb.append("host:    ").append(host).append(':').append(port).append('\n');
            sb.append("subject: ").append(leaf.getSubjectX500Principal().getName()).append('\n');
            sb.append("issuer:  ").append(leaf.getIssuerX500Principal().getName()).append('\n');
            sb.append("valid:   ").append(leaf.getNotBefore()).append("  ->  ").append(leaf.getNotAfter()).append('\n');
            long daysLeft = (leaf.getNotAfter().getTime() - System.currentTimeMillis()) / 86_400_000L;
            sb.append("expires: in ").append(daysLeft).append(" days").append(daysLeft < 0 ? "  (EXPIRED)" : "").append('\n');
            try { leaf.checkValidity(); sb.append("status:  currently valid\n"); }
            catch (Exception e) { sb.append("status:  INVALID - ").append(e.getMessage()).append('\n'); }

            var sans = leaf.getSubjectAlternativeNames();
            if (sans != null) {
                sb.append("SANs:    ");
                for (var s : sans) sb.append(s.get(1)).append(' ');
                sb.append('\n');
            }
            sb.append("chain:   ").append(chain.length).append(" cert(s)\n");
            sb.append("sha256:  ").append(fingerprint(leaf));
            return ToolResult.ok(sb.toString());
        } catch (Exception e) {
            return ToolResult.fail("TLS inspect failed: " + e.getMessage());
        }
    }

    private static String fingerprint(X509Certificate cert) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i++) {
            sb.append(String.format("%02X", d[i]));
            if (i < d.length - 1) sb.append(':');
        }
        return sb.toString();
    }
}
