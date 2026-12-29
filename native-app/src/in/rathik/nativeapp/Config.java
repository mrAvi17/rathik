package in.rathik.nativeapp;
final class Config {
    // The isolated native pilot endpoint is injected after backend validation.
    static final String API_ORIGIN = "https://rathik-native-matching-api.weedyjoy257.chatgpt.site";
    static final String UA = "RathikNativePilot/0.3 (https://mravi17.github.io/rathik/)";
    static final long LOCATION_TTL_MS = 45000;
    private Config() {}
}
