package kronos;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

final class Json {
    static final ObjectMapper M = new ObjectMapper();

    static {
        M.registerModule(new JavaTimeModule());
        M.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        M.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        M.setSerializationInclusion(JsonInclude.Include.NON_NULL);
    }

    static String write(Object o) {
        try {
            return M.writeValueAsString(o);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static <T> T read(String s, Class<T> type) {
        try {
            if (s == null || s.isBlank()) return null;
            return M.readValue(s, type);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static <T> T read(String s, TypeReference<T> type) {
        try {
            if (s == null || s.isBlank()) return null;
            return M.readValue(s, type);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
