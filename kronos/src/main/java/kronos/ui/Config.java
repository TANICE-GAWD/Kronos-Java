package kronos.ui;

public final class Config {
    public static final String PROD_API_URL = "https://kronos-production-c81f.up.railway.app";

    private Config() {}

    public static String apiBase(String envUrl, boolean dev) {
        if (envUrl != null && !envUrl.isBlank()) {
            return envUrl.replaceAll("/+$", "");
        }
        return dev ? "http://localhost:8080" : PROD_API_URL;
    }

    public static String wsUrl(String apiBase) {
        return apiBase.replaceFirst("^http", "ws") + "/ws";
    }

    public static void main(String[] args) {
        String base = apiBase(System.getenv("VITE_API_URL"), true);
        System.out.println(base);
        System.out.println(wsUrl(base));
    }
}
