import java.net.InetSocketAddress;
import java.io.*;
import vn.hgh.TvHub;

class LabHarness {
    public static void main(String[] args) throws Exception {
        TvHub hub = new TvHub(new InetSocketAddress("127.0.0.1", 18765), System.out::println);
        hub.start();
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
        try {
            for (String s; (s = input.readLine()) != null;) {
                if ("send".equals(s)) hub.sample(false);
                else if ("clear".equals(s)) hub.sample(true);
                else if (s.startsWith("cue ")) hub.caption(s.substring(4), "en");
                else hub.approve(s);
            }
        } finally { hub.stop(1000); }
    }
}
