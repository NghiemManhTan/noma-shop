package vn.noma.shop.http;

import static vn.noma.shop.controller.ControllerException.badRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bao một JSON object nhận từ GUI và đọc các trường với kiểm tra kiểu (sai kiểu => 400). */
final class Body {
    private final Map<String, Object> map;

    private Body(Map<String, Object> map) {
        this.map = map;
    }

    static Body empty() {
        return new Body(Map.of());
    }

    static Body parse(String raw) {
        if (raw == null || raw.isBlank()) throw badRequest("Request body is required.");
        Object v = Json.parse(raw);
        if (!(v instanceof Map<?, ?> m)) throw badRequest("Request body must be a JSON object.");
        @SuppressWarnings("unchecked")
        Map<String, Object> cast = (Map<String, Object>) m;
        return new Body(cast);
    }

    /** Chuỗi; vắng mặt hoặc null => "" (để lớp Controller trả thông báo thân thiện). Sai kiểu => 400. */
    String text(String key) {
        Object v = map.get(key);
        if (v == null) return "";
        if (v instanceof String s) return s;
        throw badRequest("Field '" + key + "' must be a string.");
    }

    /** Số nguyên bắt buộc. */
    int requireInt(String key) {
        long n = requireLong(key);
        if (n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) throw badRequest("Field '" + key + "' is out of range.");
        return (int) n;
    }

    long requireLong(String key) {
        Object v = map.get(key);
        if (v instanceof Long n) return n;
        throw badRequest("Field '" + key + "' must be an integer.");
    }

    Body object(String key) {
        Object v = map.get(key);
        if (v == null) return empty();
        if (v instanceof Map<?, ?> m) {
            @SuppressWarnings("unchecked")
            Map<String, Object> cast = (Map<String, Object>) m;
            return new Body(cast);
        }
        throw badRequest("Field '" + key + "' must be an object.");
    }

    List<Body> objects(String key) {
        Object v = map.get(key);
        if (v == null) return List.of();
        if (!(v instanceof List<?> list)) throw badRequest("Field '" + key + "' must be an array.");
        List<Body> out = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) throw badRequest("Field '" + key + "' must contain objects.");
            @SuppressWarnings("unchecked")
            Map<String, Object> cast = (Map<String, Object>) m;
            out.add(new Body(cast));
        }
        return out;
    }

    /** Object dạng { "S": 10, "M": 5 } -> Map<String,Integer>. Vắng mặt => map rỗng. */
    Map<String, Integer> intMap(String key) {
        Object v = map.get(key);
        if (v == null) return Map.of();
        if (!(v instanceof Map<?, ?> m)) throw badRequest("Field '" + key + "' must be an object.");
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            if (!(e.getValue() instanceof Long n) || n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) {
                throw badRequest("Quantities must be whole numbers.");
            }
            out.put(String.valueOf(e.getKey()), n.intValue());
        }
        return out;
    }
}
